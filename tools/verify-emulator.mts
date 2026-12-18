// 専用AVD限定。ビルド済みAPKを上書きインストールして、起動・ペアリング・復帰を検証する。
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { setTimeout as delay } from "node:timers/promises";
import assert from "node:assert/strict";

const [, , serial, ...only] = process.argv;
assert.ok(serial && /^emulator-\d+$/.test(serial), "専用AVDのシリアルを指定してください");
const adb = async (...args: string[]) => (await promisify(execFile)(process.env.ADB ?? "adb",
  ["-s", serial, ...args], { timeout: 90000, maxBuffer: 3000000 })).stdout;
const apps = [
  ["01-machine-link", "MachineLinkServer", 8701],
  ["02-gesture-studio", "GestureStudioServer", 8704],
  ["03-twin-operator", "TwinOperatorServer", 8706],
  ["04-agent-commander", "AgentCommanderServer", 8708],
  ["05-projection-director", "ProjectionServer", 8703],
  ["06-urban-explorer", "UrbanExplorerServer", 8709],
  ["07-hidden-world", "HiddenWorldServer", 8702],
  ["08-vj-conductor", "VjConductorServer", 8707],
  ["09-signal-vision", "SignalVisionServer", 8710],
  ["10-sensor-fusion-lab", "SensorFusionServer", 8705],
] as const;
for (const [dir, name, port] of apps) {
  const num = dir.slice(0,2);
  if (only.length && !only.includes(num)) continue;
  const base = new URL("../" + dir + "/", import.meta.url);
  const apk = new URL("android/app/build/outputs/apk/debug/", base);
  const pkg = JSON.parse(await readFile(new URL("output-metadata.json", apk), "utf8")).applicationId;
  assert.match(pkg, /^dev\.saberahmilab\.[a-z]+$/);
  const module = await import(new URL("desktop/server/app.ts", base).href);
  const server = new module[name]({ port: 0, log: () => {} });
  let mapped = false;
  async function screen() {
    const xml = await adb("exec-out", "uiautomator", "dump", "/dev/tty");
    return (xml.match(/<node [^>]+>/g) ?? []).filter(n => n.includes('package="' + pkg + '"'));
  }
  async function tap(match: RegExp, afterPort = false) {
    for (let n = 0; n < 3; n++) {
      const nodes = await screen();
      // ナビゲーションの「接続」と区別し、ポート欄に続くボタンだけを押す。
      const from = afterPort ? nodes.findLastIndex(node => node.includes('class="android.widget.EditText"')) + 1 : 0;
      const target = nodes.slice(from).find(node => match.test(node));
      const bounds = target?.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);
      if (bounds) {
        const center = (i: number) => String(Math.floor((Number(bounds[i]) + Number(bounds[i+2])) / 2));
        await adb("shell", "input", "tap", center(1), center(2));
        return;
      }
      await delay(500);
    }
    throw Error("画面要素なし " + match);
  }
  const launch = async () => {
    const out = await adb("shell", "am", "start", "-W", "-n", pkg + "/.MainActivity");
    assert.match(out, /Status: ok/);
    await delay(1200);
    assert.ok((await screen()).length > 0, "アプリ画面なし");
  };
  try {
    await server.start();
    await adb("reverse", "--no-rebind", "tcp:" + port, "tcp:" + server.bridge.boundPort);
    mapped = true;
    assert.match(await adb("install", "-r", fileURLToPath(new URL("app-debug.apk", apk))), /Success/);
    await launch();
    console.log(dir, "launch OK");
    await adb("shell", "input", "keyevent", "3");
    await delay(800);
    await launch();
    console.log(dir, "resume OK");
    if (["01","05","07"].includes(num)) continue;
    await tap(["06","09"].includes(num) ? /text="設定"/ : /text="接続"/);
    await tap(/class="android.widget.EditText"/);
    await adb("shell", "input", "text", server.bridge.pairingCode.code);
    if ((await adb("shell", "dumpsys", "input_method")).includes("mInputShown=true")) {
      await adb("shell", "input", "keyevent", "4");
    }
    await tap(["04","06","09"].includes(num) ? /text="PCブリッジ接続"/ : /text="接続"/, true);
    await delay(2000);
    assert.equal(server.bridge.clients().length, 1, "接続失敗");
    console.log(dir, "pair OK", server.bridge.clients()[0].role);
  } catch (err) {
    console.error(dir, err instanceof Error ? err.message.replace(/\d{6}/g, "***") : "failed");
    process.exitCode = 1;
  } finally {
    await adb("shell", "am", "force-stop", pkg);
    if (mapped) await adb("reverse", "--remove", "tcp:" + port);
    await server.stop();
  }
}

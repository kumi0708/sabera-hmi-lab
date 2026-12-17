// 専用エミュレーターにインストール済みのデバッグAPKを実際に操作する。
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { setTimeout as delay } from "node:timers/promises";
import { MachineLinkServer } from "../server/app.ts";

const serial = process.argv[2] ?? "";
if (!/^emulator-\d+$/.test(serial)) throw Error("専用エミュレーターのシリアルを指定してください");
const adb = async (...args: string[]) => (await promisify(execFile)(
  process.env.ADB ?? "adb", ["-s", serial, ...args], { timeout: 30000 }
)).stdout;
const server = new MachineLinkServer({ port: 0, log: () => {} });
const current = () => server.cell.snapshot(performance.now()).equipment[0]!;
async function check(mode: string, speed?: number) {
  for (let i = 0; i < 60; i++) {
    const q = current();
    if (q.mode === mode && (speed === undefined || q.speedPct === speed)) {
      console.log(mode, q.speedPct, q.count);
      return;
    }
    await delay(100);
  }
  throw Error(mode + " に遷移せず " + JSON.stringify(current()));
}
async function tap(label: string) {
  for (let i = 0; i < 5; i++) {
    const xml = await adb("exec-out", "uiautomator", "dump", "/dev/tty");
    const nodes = xml.match(/<node [^>]+>/g) ?? [];
    const node = nodes.find(n => n.includes(label) && n.includes('package="dev.saberahmilab.machinelink"'));
    const b = node?.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);
    if (b) {
      const center = (a: number) => String(Math.floor((Number(b[a]) + Number(b[a+2])) / 2));
      await adb("shell", "input", "tap", center(1), center(2));
      return;
    }
    await delay(400);
  }
  throw Error("操作対象がありません " + label);
}
await server.start();
let mapped = false;
try {
  await adb("reverse", "--no-rebind", "tcp:8701", "tcp:" + server.bridge.boundPort);
  mapped = true;
  await adb("shell", "am", "start", "-W", "-S", "-n", "dev.saberahmilab.machinelink/.MainActivity");
  await tap("android.widget.EditText");
  await adb("shell", "input", "text", server.bridge.pairingCode.code);
  await adb("shell", "input", "keyevent", "KEYCODE_BACK");
  await tap("空欄で再接続");
  await tap('text="75"');
  await check("IDLE", 75);
  await tap('text="アーム"');
  await check("ARMED");
  await tap("開始を確認");
  await check("RUNNING");
  server.cell.injectFault("conveyor", "JAM", performance.now());
  await check("FAULT");
  await delay(800);
  server.cell.clearFaultCause("conveyor", performance.now());
  await tap("原因解消後にリセット");
  await check("STOPPED");
  await tap('text="アーム"');
  await check("ARMED");
  await tap("開始を確認");
  await check("RUNNING");
  await tap("STOP");
  await check("STOPPED");
} finally {
  await server.stop();
  if (mapped) await adb("reverse", "--remove", "tcp:8701");
}

// ルートで npm run build 後に実行。実機の代わりに2本のWebSocketで認証・配信を確認する。
import assert from "node:assert/strict";
import { setTimeout as delay } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import WebSocket from "ws";

const cases = [
  ["02-gesture-studio", "GestureStudioServer", "trainer", "monitor", "gesture.event"],
  ["03-twin-operator", "TwinOperatorServer", "viewer", "monitor", "twin.snapshot"],
  ["04-agent-commander", "AgentCommanderServer", "observer", "monitor", "agent.event"],
  ["06-urban-explorer", "UrbanExplorerServer", "explorer", "console", "poi.list"],
  ["08-vj-conductor", "VjConductorServer", "controller", "operator", "vj.command"],
  ["09-signal-vision", "SignalVisionServer", "researcher", "monitor", "signal.frame"],
  ["10-sensor-fusion-lab", "SensorFusionServer", "viewer", "monitor", "sensor.frame"],
] as const;

const extra = [
  ["01-machine-link", "MachineLinkServer", "operator", "console", "machine.state"],
  ["05-projection-director", "ProjectionServer", "director", "console", "projection.state"],
  ["07-hidden-world", "HiddenWorldServer", "decoder", "operator", "game.public"],
] as const;
const soak = process.argv.includes("--soak");
const duration = soak ? 30 * 60_000 : 0;
async function verify([dir, name, phoneRole, browserRole, expected]: typeof cases[number] | typeof extra[number]) {
  const base = new URL("../" + dir + "/desktop/", import.meta.url);
  const module = await import(new URL("server/app.ts", base).href);
  const server = new module[name]({ port: 0, staticDir: fileURLToPath(new URL("dist", base)), log: () => {} });
  const sockets: WebSocket[] = [];
  const bridge = server.bridge;
  async function connect(role: string, auth: object) {
    const ws = new WebSocket("ws://127.0.0.1:" + bridge.boundPort + "/bridge");
    sockets.push(ws);
    let sessionId = "", seq = 0;
    const inbox = new Map();
    let messages = 0;
    const send = (type: string, payload: object) => ws.send(JSON.stringify({
      v: 1, type, payload, source: "verification", seq: ++seq, sessionId, id: crypto.randomUUID(), sentAtMs: 0,
    }));
    ws.on("message", raw => {
      const msg = JSON.parse(raw.toString());
      messages++;
      inbox.set(msg.type, msg.payload);
    });
    await new Promise<void>((resolve, reject) => {
      ws.once("open", resolve);
      ws.once("error", reject);
    });
    const receive = async (type: string) => {
      for (let i = 0; i < 200; i++) {
        if (inbox.has(type)) return inbox.get(type);
        if (ws.readyState !== WebSocket.OPEN) break;
        await delay(25);
      }
      throw Error(dir + " " + role + " 受信失敗 " + type);
    };
    send("hello", { protocol: 1, appId: dir.slice(3).replaceAll("-", ""), role, clientName: "verification", ...auth });
    const hello = await receive("hello");
    assert.equal(hello.accepted, true);
    sessionId = hello.sessionId;
    const timer = setInterval(() => { if (ws.readyState === WebSocket.OPEN) send("heartbeat", {}); }, hello.heartbeatMs);
    ws.once("close", () => clearInterval(timer));
    return { send, receive, messages: () => messages };
  }

  try {
    await server.start();
    const page = await fetch(bridge.address + "/");
    assert.equal(page.status, 200);
    const html = await page.text();
    const script = html.match(/src="([^"]+\.js)"/)?.[1];
    assert.ok(script);
    const js = await fetch(new URL(script, bridge.address));
    assert.equal(js.status, 200);
    await js.arrayBuffer();
    const browser = await connect(browserRole, { token: bridge.consoleToken });
    const phone = await connect(phoneRole, { pairingCode: bridge.pairingCode.code });
    if (expected === "gesture.event") phone.send("gesture.detected", { gestureId: "TAP", score: 0.9 });
    if (expected === "vj.command") phone.send("vj.control", { scene: "ripple", intensity: 0.5, bpm: 120 });
    const payload = await browser.receive(expected);
    assert.ok(Object.keys(payload).length);
    if (expected === "gesture.event") assert.equal(payload.kind, "TAP");
    if (expected === "vj.command") assert.equal(payload.effect, "wave");
    if (expected === "agent.event") {
      const event = await phone.receive(expected);
      assert.ok(event.eventId && event.timestampMs && event.name);
      assert.ok(["PLAN", "IMPLEMENT"].includes(event.phase));
    }
    if (expected === "twin.snapshot") {
      phone.send("twin.entity", { entityId: "test-agv" });
      assert.equal((await browser.receive("twin.entity")).entityId, "test-agv");
    }
    if (expected === "poi.list") {
      phone.send("urban.selection", { poiId: "demo" });
      assert.equal((await browser.receive("urban.selection")).poiId, "demo");
    }
    if (expected === "sensor.frame") {
      phone.send("sfl.status", { sourceKind: "test" });
      assert.equal((await browser.receive("sfl.status")).sourceKind, "test");
    }
    if (expected === "signal.frame") {
      browser.send("signal.inject", { faultKind: "DROP" });
      await delay(200);
      assert.equal((await phone.receive("signal.mode")).activeFault, "DROP");
      browser.send("signal.inject", { faultKind: "NONE" });
    }
    if (expected === "machine.state") {
      for (const eq of payload.equipment) {
        const { equipmentId, revision } = eq;
        phone.send("machine.arm", { equipmentId, commandId: crypto.randomUUID(), expectedRevision: revision });
        phone.send("machine.command", { equipmentId, commandId: crypto.randomUUID(), expectedRevision: revision + 1, action: "start" });
      }
      await delay(300);
      assert.ok(server.cell.snapshot(performance.now()).equipment.every((e: {mode: string}) => e.mode === "RUNNING"));
    }
    const start = performance.now();
    let last = 0;
    while (performance.now() - start < duration) {
      await delay(1000);
      assert.equal(bridge.clients().length, 2, dir + " 切断");
      if (expected === "gesture.event") phone.send("gesture.detected", { gestureId: "TAP", score: 0.9 });
      if (expected === "vj.command") phone.send("vj.control", { scene: "ripple", intensity: 0.5, bpm: 120 });
      if (expected === "poi.list") phone.send("urban.selection", { poiId: "demo" });
      if (expected === "machine.state") {
        const equipment = server.cell.snapshot(performance.now()).equipment;
        assert.ok(equipment.every((e: {mode: string}) => e.mode === "RUNNING"));
        const minute = Math.floor((performance.now() - start) / 60000);
        if (minute > last) {
          last = minute;
          console.log("minute", minute, "counts", equipment.map((e: {count: number}) => e.count), "RSS MiB", Math.round(process.memoryUsage().rss / 1048576));
        }
      }
    }
    console.log(dir, "OK", expected, Math.floor((performance.now()-start)/1000), "s", browser.messages(), phone.messages());
  } finally {
    for (const ws of sockets) ws.terminate();
    await server.stop();
  }
}

await Promise.all([...cases, ...extra].map(verify));

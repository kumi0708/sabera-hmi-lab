// 開発用: Android 操作端末の代わりに、ペアリング→心拍→全設備アーム・開始を行う。
// 使い方: npx tsx tools/fake-operator.ts <ペアリングコード> [ポート]
// 監視画面の確認とデモ準備用。実機・Android の検証の代わりにはならない。
import WebSocket from "ws";
import { decodeEnvelope, encodeEnvelope, type Envelope } from "@sabera-hmi/communication";
import { APP_ID, EQUIPMENT_IDS } from "../server/protocol.ts";

const code = process.argv[2];
const port = Number(process.argv[3] ?? 8701);
if (!code) throw new Error("ペアリングコードを指定してください");

const ws = new WebSocket(`ws://127.0.0.1:${port}/bridge`);
let seq = 0;
let sessionId = "";
const send = (type: string, payload: object) =>
  ws.send(encodeEnvelope({ v: 1, sessionId, seq: ++seq, id: crypto.randomUUID(), type, source: "fake-operator", sentAtMs: 0, payload }));
const revisions = new Map<string, number>();

ws.on("open", () => send("hello", { protocol: 1, appId: APP_ID, role: "operator", clientName: "fake-operator", pairingCode: code }));
ws.on("message", (d) => {
  const r = decodeEnvelope(d.toString());
  if (!r.ok) return;
  const e: Envelope = r.envelope;
  if (e.type === "hello") {
    sessionId = String(e.payload.sessionId);
    setInterval(() => send("heartbeat", {}), 100);
    setTimeout(startAll, 300);
  } else if (e.type === "error") {
    console.error("拒否:", e.payload);
    process.exit(1);
  } else if (e.type === "machine.state") {
    for (const q of e.payload.equipment as { equipmentId: string; revision: number }[]) revisions.set(q.equipmentId, q.revision);
  } else if (e.type === "machine.result") {
    const p = e.payload;
    console.log(p.accepted ? "受理" : `拒否 ${p.reason}`, p.action, p.equipmentId);
    if (p.accepted && p.action === "arm") {
      send("machine.command", { commandId: crypto.randomUUID(), equipmentId: p.equipmentId as string, action: "start", expectedRevision: p.appliedRevision as number });
    }
  }
});
ws.on("close", () => process.exit(0));

function startAll(): void {
  for (const id of EQUIPMENT_IDS) {
    send("machine.arm", { commandId: crypto.randomUUID(), equipmentId: id, expectedRevision: revisions.get(id) ?? 1 });
  }
}

import { afterEach, describe, expect, it } from "vitest";
import WebSocket from "ws";
import { decodeEnvelope, encodeEnvelope, type Envelope } from "@sabera-hmi/communication";
import { MachineLinkServer } from "../server/app.ts";
import { APP_ID } from "../server/protocol.ts";

/** 実ソケットで話す最小クライアント（心拍は任意に止められる）。 */
class Client {
  readonly inbox: Envelope[] = [];
  seq = 0;
  sessionId = "";
  closed = false;
  private hb?: NodeJS.Timeout;
  private constructor(readonly ws: WebSocket) {
    ws.on("message", (d) => {
      const r = decodeEnvelope(d.toString());
      if (r.ok) this.inbox.push(r.envelope);
    });
    ws.on("close", () => {
      this.closed = true;
      this.stopHeartbeat();
    });
  }
  static async open(port: number): Promise<Client> {
    const ws = new WebSocket(`ws://127.0.0.1:${port}/bridge`);
    await new Promise((ok, ng) => { ws.once("open", ok); ws.once("error", ng); });
    return new Client(ws);
  }
  send(type: string, payload: object, id: string = crypto.randomUUID()): string {
    this.ws.send(encodeEnvelope({ v: 1, sessionId: this.sessionId, seq: ++this.seq, id, type, source: "test", sentAtMs: 0, payload }));
    return id;
  }
  async waitFor(pred: (e: Envelope) => boolean, ms = 2000): Promise<Envelope> {
    const t0 = Date.now();
    for (;;) {
      const hit = this.inbox.find(pred);
      if (hit) return hit;
      if (Date.now() - t0 > ms) throw new Error("timeout");
      await new Promise((r) => setTimeout(r, 5));
    }
  }
  async hello(payload: object): Promise<Envelope> {
    this.send("hello", { protocol: 1, appId: APP_ID, clientName: "t", ...payload });
    const r = await this.waitFor((e) => e.type === "hello" || e.type === "error");
    if (r.type === "hello") this.sessionId = String(r.payload.sessionId);
    return r;
  }
  startHeartbeat(ms = 100): void {
    this.hb = setInterval(() => this.send("heartbeat", {}), ms);
  }
  stopHeartbeat(): void {
    if (this.hb) clearInterval(this.hb);
  }
  latestState(): Envelope | undefined {
    return [...this.inbox].reverse().find((e) => e.type === "machine.state");
  }
  equipment(id: string): Record<string, unknown> {
    const s = this.latestState();
    const list = (s?.payload.equipment ?? []) as Record<string, unknown>[];
    return list.find((e) => e.equipmentId === id) ?? {};
  }
}

let server: MachineLinkServer | undefined;
const clients: Client[] = [];
afterEach(async () => {
  for (const c of clients.splice(0)) {
    c.stopHeartbeat();
    c.ws.close();
  }
  await server?.stop();
  server = undefined;
});

async function setup() {
  server = new MachineLinkServer({ port: 0, log: () => {} });
  await server.start();
  const port = server.bridge.boundPort;
  const op = await Client.open(port);
  clients.push(op);
  expect((await op.hello({ role: "operator", pairingCode: server.bridge.pairingCode.code })).payload.accepted).toBe(true);
  op.startHeartbeat();
  const con = await Client.open(port);
  clients.push(con);
  expect((await con.hello({ role: "console", token: server.bridge.consoleToken })).payload.accepted).toBe(true);
  await op.waitFor((e) => e.type === "machine.state");
  return { server, op, con };
}

async function armAndStart(op: Client, id: string) {
  const rev = Number(op.equipment(id).revision);
  const armId = crypto.randomUUID();
  op.send("machine.arm", { commandId: armId, equipmentId: id, expectedRevision: rev });
  const armed = await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === armId);
  expect(armed.payload).toMatchObject({ accepted: true });
  const startId = crypto.randomUUID();
  op.send("machine.command", { commandId: startId, equipmentId: id, action: "start", expectedRevision: Number(armed.payload.appliedRevision) });
  const started = await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === startId);
  expect(started.payload).toMatchObject({ accepted: true });
  await op.waitFor((e) => e.type === "machine.state" && (e.payload.equipment as { equipmentId: string; mode: string }[]).some((q) => q.equipmentId === id && q.mode === "RUNNING"));
}

describe("MachineLinkServer（実ソケット結合）", () => {
  it("操作端末が離脱したら古い運転表示を閉じる", async () => {
    const { op, con } = await setup();
    op.send("hud.mirror", { open: true, mode: "SIM", texts: [] });
    await con.waitFor(e => e.type === "hud.mirror" && e.payload.open === true);
    op.ws.close();
    await con.waitFor(e => e.type === "hud.mirror" && e.payload.open === false);
  });

  it("アーム→開始→停止の往復と、監視画面へのタイムライン配信", async () => {
    const { op, con } = await setup();
    await armAndStart(op, "conveyor");
    const stopId = op.send("machine.command", { commandId: "stop-1", equipmentId: "conveyor", action: "stop" });
    expect(stopId).toBeTruthy();
    const r = await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === "stop-1");
    expect(r.payload.accepted).toBe(true);
    await con.waitFor((e) => e.type === "machine.timeline" && (e.payload.events as { commandId?: string }[]).some((x) => x.commandId === "stop-1"));
    // 監視画面のスナップショットには品物が含まれ、操作端末のものには含まれない
    const conState = await con.waitFor((e) => e.type === "machine.state");
    expect(Array.isArray(conState.payload.items)).toBe(true);
    expect(op.latestState()!.payload.items).toBeUndefined();
    // ペアリングコードは監視画面にだけ届く
    const pairing = await con.waitFor((e) => e.type === "machine.pairing");
    expect(String(pairing.payload.code)).toMatch(/^\d{6}$/);
    expect(op.inbox.some((e) => e.type === "machine.pairing")).toBe(false);
  });

  it("同じ commandId の再送は再実行せず前回の結果を返す", async () => {
    const { op, server } = await setup();
    const rev = Number(op.equipment("gate").revision);
    op.send("machine.command", { commandId: "dup", equipmentId: "gate", action: "setSpeed", speedPct: 75, expectedRevision: rev });
    op.send("machine.command", { commandId: "dup", equipmentId: "gate", action: "setSpeed", speedPct: 75, expectedRevision: rev });
    await new Promise((r) => setTimeout(r, 200));
    const results = op.inbox.filter((e) => e.type === "machine.result" && e.payload.commandId === "dup");
    expect(results).toHaveLength(2);
    expect(results[0]!.payload).toEqual(results[1]!.payload);
    expect(server.cell.timelineSince(0).filter((e) => e.commandId === "dup" && e.kind === "REQUEST")).toHaveLength(1);
  });

  it("形式不正の命令は SCHEMA で拒否する", async () => {
    const { op } = await setup();
    op.send("machine.command", { commandId: "bad", equipmentId: "reactor", action: "start" });
    const r = await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === "bad");
    expect(r.payload.accepted).toBe(false);
    expect(r.payload.reason).toBe("SCHEMA");
  });

  it("心拍が止まると 500ms 程度で運転中の設備を止める", async () => {
    const { op, server } = await setup();
    await armAndStart(op, "turntable");
    op.stopHeartbeat();
    const t0 = performance.now();
    while (server.cell.equipment.get("turntable")!.mode === "RUNNING") {
      if (performance.now() - t0 > 2000) throw new Error("止まらない");
      await new Promise((r) => setTimeout(r, 5));
    }
    // ウォッチドッグ 500ms + 刻み/タイマー分の余裕
    expect(performance.now() - t0).toBeLessThan(800);
  });

  it("監視画面からの通信断注入で操作端末の受信を無視し、設備を止める", async () => {
    const { op, con, server } = await setup();
    await armAndStart(op, "conveyor");
    con.send("machine.inject", { kind: "commBlackout", durationMs: 1500 });
    const t0 = performance.now();
    while (server.cell.equipment.get("conveyor")!.mode === "RUNNING") {
      if (performance.now() - t0 > 2000) throw new Error("止まらない");
      await new Promise((r) => setTimeout(r, 5));
    }
    expect(performance.now() - t0).toBeLessThan(900);
  });

  it("監視画面からのジャム注入は FAULT にし、操作端末の開始を拒否する", async () => {
    const { op, con, server } = await setup();
    con.send("machine.fault", { equipmentId: "gate", faultCode: "JAM", action: "inject" });
    await op.waitFor((e) => e.type === "machine.state" && (e.payload.equipment as { equipmentId: string; mode: string }[]).some((q) => q.equipmentId === "gate" && q.mode === "FAULT"));
    const rev = server.cell.equipment.get("gate")!.revision;
    op.send("machine.arm", { commandId: "arm-f", equipmentId: "gate", expectedRevision: rev });
    const r = await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === "arm-f");
    expect(r.payload.reason).toBe("FAULT_ACTIVE");
  });

  it("遅延中に離脱した端末の速度変更を破棄する", async () => {
    const { op, server, con } = await setup();
    server.cell.setProcessDelay(350, performance.now());
    op.send("machine.command", { commandId: "old", equipmentId: "gate", action: "setSpeed", speedPct: 25, expectedRevision: 1 });
    op.send("hud.mirror", { open: true, mode: "SIM", texts: [] });
    await con.waitFor(e => e.type === "hud.mirror" && e.payload.open === true);
    op.ws.close();
    await new Promise(r => setTimeout(r, 450));
    expect(server.cell.snapshot(performance.now()).equipment.find(q => q.equipmentId === "gate")?.speedPct).toBe(50);
  });

  it("停止は遅延待ちのアームを追い越して無効にする", async () => {
    const { op, server } = await setup();
    server.cell.setProcessDelay(700, performance.now());
    op.send("machine.arm", { commandId: "slow-arm", equipmentId: "gate", expectedRevision: 1 });
    op.send("machine.command", { commandId: "stop-now", equipmentId: "gate", action: "stop" });
    await op.waitFor(e => e.type === "machine.result" && e.payload.commandId === "stop-now", 500);
    const result = await op.waitFor(e => e.type === "machine.result" && e.payload.commandId === "slow-arm");
    expect(result.payload.accepted).toBe(false);
    expect(op.equipment("gate").mode).toBe("IDLE");
  });

  it("PC全停止で遅延中の操作を取り消し、新しい操作は受け付ける", async () => {
    const { op, con, server } = await setup();
    server.cell.setProcessDelay(500, performance.now());
    const arm = { equipmentId: "gate", expectedRevision: Number(op.equipment("gate").revision) };
    op.send("machine.arm", { ...arm, commandId: "before-stop" });
    op.send("hud.mirror", { open: true, mode: "SIM", texts: [] });
    await con.waitFor(e => e.type === "hud.mirror" && e.payload.open === true);
    con.send("machine.consoleStop", {});
    const old = await op.waitFor(e => e.type === "machine.result" && e.payload.commandId === "before-stop");
    expect(old.payload).toMatchObject({ accepted: false, reason: "INVALID_STATE" });
    server.cell.setProcessDelay(0, performance.now());
    op.send("machine.arm", { ...arm, commandId: "after-stop" });
    const next = await op.waitFor(e => e.type === "machine.result" && e.payload.commandId === "after-stop");
    expect(next.payload.accepted).toBe(true);
  });

  it("処理遅延の注入中は結果の返送が遅れる", async () => {
    const { op, con } = await setup();
    con.send("machine.inject", { kind: "processDelay", ms: 300 });
    await new Promise((r) => setTimeout(r, 50));
    const rev = Number(op.equipment("gate").revision);
    const t0 = performance.now();
    op.send("machine.command", { commandId: "slow", equipmentId: "gate", action: "setSpeed", speedPct: 50, expectedRevision: rev });
    await op.waitFor((e) => e.type === "machine.result" && e.payload.commandId === "slow");
    expect(performance.now() - t0).toBeGreaterThanOrEqual(280);
  });

  it("操作端末は 1 台だけ（後から来た端末が前の端末を置き換え、前の端末は止める）", async () => {
    const { op, server } = await setup();
    await armAndStart(op, "conveyor");
    const op2 = await Client.open(server.bridge.boundPort);
    clients.push(op2);
    expect((await op2.hello({ role: "operator", pairingCode: server.bridge.pairingCode.code })).payload.accepted).toBe(true);
    op2.startHeartbeat();
    await new Promise((r) => setTimeout(r, 100));
    expect(op.closed).toBe(true);
    expect(server.bridge.clients("operator")).toHaveLength(1);
    // 操作権が移っても運転は引き継がない（新しい端末はアームからやり直す）。
    expect(server.cell.equipment.get("conveyor")!.mode).toBe("STOPPED");
  });

  it("監視画面は操作端末より緩い途絶判定で、心拍が 1 秒間隔でも切られない", async () => {
    const { con, op } = await setup();
    const hello = con.inbox.find((e) => e.type === "hello")!;
    expect(hello.payload.staleMs).toBe(5000);
    expect(op.inbox.find((e) => e.type === "hello")!.payload.staleMs).toBe(500);
    await new Promise((r) => setTimeout(r, 900));
    expect(con.closed).toBe(false);
  });
});

import { afterEach, describe, expect, it } from "vitest";
import WebSocket from "ws";
import { BridgeServer, CommandLedger, type BridgeClient } from "../src/server.ts";
import { decodeEnvelope, encodeEnvelope, type Envelope } from "../src/envelope.ts";

/** テスト用の最小クライアント（受信をためておき、条件を待てる）。 */
class TestClient {
  readonly inbox: Envelope[] = [];
  seq = 0;
  sessionId = "";
  closed = false;
  private constructor(readonly ws: WebSocket) {
    ws.on("message", (d) => {
      const r = decodeEnvelope(d.toString());
      if (r.ok) this.inbox.push(r.envelope);
    });
    ws.on("close", () => (this.closed = true));
  }
  static async open(port: number): Promise<TestClient> {
    const ws = new WebSocket(`ws://127.0.0.1:${port}/bridge`);
    await new Promise((ok, ng) => { ws.once("open", ok); ws.once("error", ng); });
    return new TestClient(ws);
  }
  send(type: string, payload: object, opts: { id?: string; seq?: number; sessionId?: string } = {}): string {
    const id = opts.id ?? crypto.randomUUID();
    this.ws.send(encodeEnvelope({ v: 1, sessionId: opts.sessionId ?? this.sessionId, seq: opts.seq ?? ++this.seq, id, type, source: "test", sentAtMs: 0, payload }));
    return id;
  }
  async waitFor(pred: (e: Envelope) => boolean, ms = 1500): Promise<Envelope> {
    const t0 = Date.now();
    for (;;) {
      const hit = this.inbox.find(pred);
      if (hit) return hit;
      if (Date.now() - t0 > ms) throw new Error("timeout: " + JSON.stringify(this.inbox.map((e) => [e.type, e.payload])));
      await new Promise((r) => setTimeout(r, 10));
    }
  }
  async hello(payload: object): Promise<Envelope> {
    this.send("hello", { protocol: 1, appId: "test", role: "operator", clientName: "t", ...payload });
    const r = await this.waitFor((e) => e.type === "hello" || e.type === "error");
    if (r.type === "hello") this.sessionId = String(r.payload.sessionId);
    return r;
  }
  async waitClosed(ms = 1500): Promise<void> {
    const t0 = Date.now();
    while (!this.closed) {
      if (Date.now() - t0 > ms) throw new Error("not closed");
      await new Promise((r) => setTimeout(r, 10));
    }
  }
}

let server: BridgeServer | undefined;
const silent = () => {};
async function newServer(extra: Partial<ConstructorParameters<typeof BridgeServer>[0]> = {}) {
  server = new BridgeServer({ appId: "test", serverName: "Test", port: 0, pairingRoles: ["operator"], consoleRoles: ["console"], log: silent, ...extra });
  await server.start();
  return server;
}
afterEach(async () => { await server?.stop(); server = undefined; });

describe("BridgeServer", () => {
  it("ループバック以外へのバインドを拒否する", () => {
    expect(() => new BridgeServer({ appId: "x", serverName: "x", port: 0, host: "0.0.0.0", pairingRoles: [], consoleRoles: [] })).toThrow();
  });

  it("正しいコードでペアリングし、コードは一回限り、トークンで再接続できる", async () => {
    const s = await newServer();
    const code = s.pairingCode.code;
    const a = await TestClient.open(s.boundPort);
    const ok = await a.hello({ pairingCode: code });
    expect(ok.payload.accepted).toBe(true);
    const token = String(ok.payload.token);
    expect(token).toMatch(/^[0-9a-f]{64}$/);

    const b = await TestClient.open(s.boundPort);
    const reused = await b.hello({ pairingCode: code });
    expect(reused.type).toBe("error");
    expect(reused.payload.code).toBe("PAIRING_INVALID");

    const c = await TestClient.open(s.boundPort);
    const resumed = await c.hello({ token });
    expect(resumed.payload.accepted).toBe(true);
    expect(resumed.payload.sessionId).not.toBe(ok.payload.sessionId);
  });

  it("誤ったコードが 5 回続くとロックする", async () => {
    const s = await newServer();
    for (let i = 0; i < 5; i++) {
      const c = await TestClient.open(s.boundPort);
      await c.hello({ pairingCode: "000000x" });
    }
    const c = await TestClient.open(s.boundPort);
    const r = await c.hello({ pairingCode: s.pairingCode.code });
    expect(r.payload.code).toBe("RATE_LIMITED");
  });

  it("アプリ ID 違い、ペアリング不可の役割、不正なトークンを拒否する", async () => {
    const s = await newServer();
    const a = await TestClient.open(s.boundPort);
    a.send("hello", { protocol: 1, appId: "other", role: "operator", clientName: "x", pairingCode: s.pairingCode.code });
    expect((await a.waitFor((e) => e.type === "error")).payload.code).toBe("APP_MISMATCH");
    const b = await TestClient.open(s.boundPort);
    expect((await b.hello({ role: "console", pairingCode: s.pairingCode.code })).payload.code).toBe("ROLE_DENIED");
    const c = await TestClient.open(s.boundPort);
    expect((await c.hello({ token: "f".repeat(64) })).payload.code).toBe("TOKEN_INVALID");
  });

  it("コンソールトークンでブラウザ役割を認証する", async () => {
    const s = await newServer();
    const a = await TestClient.open(s.boundPort);
    const r = await a.hello({ role: "console", token: s.consoleToken });
    expect(r.payload.accepted).toBe(true);
    expect(s.consoleUrl()).toContain(`#token=${s.consoleToken}`);
  });

  it("hello 前のメッセージと不正 JSON を拒否して切断する", async () => {
    const s = await newServer();
    const a = await TestClient.open(s.boundPort);
    a.ws.send("{broken");
    expect((await a.waitFor((e) => e.type === "error")).payload.code).toBe("SCHEMA");
    await a.waitClosed();
  });

  it("重複 ID・seq 逆転・古いセッションのメッセージをアプリに渡さない", async () => {
    const s = await newServer();
    const got: string[] = [];
    s.setHandlers({ onMessage: (_c, e) => got.push(e.id) });
    const a = await TestClient.open(s.boundPort);
    await a.hello({ pairingCode: s.pairingCode.code });
    a.send("x.cmd", {}, { id: "m1" });
    a.send("x.cmd", {}, { id: "m1" });
    a.send("x.cmd", {}, { id: "m2", seq: 1 });
    a.send("x.cmd", {}, { id: "m3", sessionId: "s-old" });
    a.send("x.cmd", {}, { id: "m4" });
    await new Promise((r) => setTimeout(r, 150));
    expect(got).toEqual(["m1", "m4"]);
  });

  it("心拍に ackId で応答し、無通信なら stale で切断して onGone を呼ぶ", async () => {
    const s = await newServer({ heartbeatMs: 50, staleMs: 200 });
    const gone: string[] = [];
    s.setHandlers({ onGone: (_c, reason) => gone.push(reason) });
    const a = await TestClient.open(s.boundPort);
    await a.hello({ pairingCode: s.pairingCode.code });
    const id = a.send("heartbeat", {});
    expect((await a.waitFor((e) => e.type === "heartbeat")).payload.ackId).toBe(id);
    await a.waitClosed(1500);
    expect(gone).toEqual(["stale"]);
  });

  it("排他役割は新しい接続が古い接続を置き換える", async () => {
    const s = await newServer({ exclusiveRoles: ["operator"] });
    const gone: string[] = [];
    s.setHandlers({ onGone: (_c, reason) => gone.push(reason) });
    const a = await TestClient.open(s.boundPort);
    const r = await a.hello({ pairingCode: s.pairingCode.code });
    const b = await TestClient.open(s.boundPort);
    await b.hello({ token: String(r.payload.token) });
    await a.waitClosed();
    expect(gone).toEqual(["superseded"]);
    expect(s.clients("operator")).toHaveLength(1);
  });

  it("broadcast は役割ごとに内容を変えられる（秘密を送らない役割を作れる）", async () => {
    const s = await newServer();
    const a = await TestClient.open(s.boundPort);
    await a.hello({ pairingCode: s.pairingCode.code });
    const b = await TestClient.open(s.boundPort);
    await b.hello({ role: "console", token: s.consoleToken });
    const n = s.broadcast("state.snapshot", (c: BridgeClient) => (c.role === "operator" ? { secret: 1 } : null));
    expect(n).toBe(1);
    await a.waitFor((e) => e.type === "state.snapshot");
    await new Promise((r) => setTimeout(r, 50));
    expect(b.inbox.some((e) => e.type === "state.snapshot")).toBe(false);
  });
});

describe("CommandLedger", () => {
  it("同じ commandId には前回の結果を返す", () => {
    const l = new CommandLedger<{ accepted: boolean }>(2);
    expect(l.previous("a")).toBeUndefined();
    l.record("a", { accepted: true });
    expect(l.previous("a")).toEqual({ accepted: true });
    l.record("b", { accepted: false });
    l.record("c", { accepted: false });
    expect(l.previous("a")).toBeUndefined();
  });

  it("roleTiming で役割ごとに途絶判定を変えられる", async () => {
    const s = await newServer({ staleMs: 3000, roleTiming: { operator: { heartbeatMs: 50, staleMs: 200 } } });
    const op = await TestClient.open(s.boundPort);
    const hello = await op.hello({ pairingCode: s.pairingCode.code });
    expect(hello.payload.heartbeatMs).toBe(50);
    expect(hello.payload.staleMs).toBe(200);
    const con = await TestClient.open(s.boundPort);
    const ch = await con.hello({ role: "console", token: s.consoleToken });
    expect(ch.payload.staleMs).toBe(3000);
    await op.waitClosed(1000); // 心拍を送らない operator は 200ms 程度で切られる
    await new Promise((r) => setTimeout(r, 300));
    expect(con.closed).toBe(false);
  });
});

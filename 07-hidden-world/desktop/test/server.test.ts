import { afterEach, describe, expect, it } from "vitest";
import WebSocket from "ws";
import { decodeEnvelope, encodeEnvelope, type Envelope } from "@sabera-hmi/communication";
import { HiddenWorldServer } from "../server/app.ts";
import { APP_ID, MSG, STAGE_CLEAR_MS } from "../server/protocol.ts";

/** 実ソケットで話す最小クライアント。受信した生の文字列も保存する（情報漏れの検査用）。 */
class Client {
  readonly inbox: Envelope[] = [];
  readonly raw: string[] = [];
  seq = 0;
  sessionId = "";
  closed = false;
  private hb?: NodeJS.Timeout;
  private constructor(readonly ws: WebSocket) {
    ws.on("message", (d) => {
      const text = d.toString();
      this.raw.push(text);
      const r = decodeEnvelope(text);
      if (r.ok) this.inbox.push(r.envelope);
    });
    ws.on("close", () => {
      this.closed = true;
      if (this.hb) clearInterval(this.hb);
    });
  }
  static async open(port: number): Promise<Client> {
    const ws = new WebSocket(`ws://127.0.0.1:${port}/bridge`);
    await new Promise((ok, ng) => { ws.once("open", ok); ws.once("error", ng); });
    const c = new Client(ws);
    clients.push(c);
    return c;
  }
  send(type: string, payload: object): void {
    this.ws.send(encodeEnvelope({ v: 1, sessionId: this.sessionId, seq: ++this.seq, id: crypto.randomUUID(), type, source: "test", sentAtMs: 0, payload }));
  }
  async waitFor(pred: (e: Envelope) => boolean, ms = 3000): Promise<Envelope> {
    const t0 = Date.now();
    for (;;) {
      const hit = [...this.inbox].reverse().find(pred);
      if (hit) return hit;
      if (Date.now() - t0 > ms) throw new Error("timeout");
      await new Promise((r) => setTimeout(r, 5));
    }
  }
  async hello(payload: object): Promise<Envelope> {
    this.send("hello", { protocol: 1, appId: APP_ID, clientName: "t", ...payload });
    const r = await this.waitFor((e) => e.type === "hello" || e.type === "error");
    if (r.type === "hello") {
      this.sessionId = String(r.payload.sessionId);
      this.hb = setInterval(() => this.send("heartbeat", {}), 200);
    }
    return r;
  }
  latest(type: string): Record<string, unknown> {
    return ([...this.inbox].reverse().find((e) => e.type === type)?.payload ?? {}) as Record<string, unknown>;
  }
  /** 状態が条件を満たすまで待つ（受信のたびに最新だけを見る）。 */
  async until(type: string, pred: (p: Record<string, unknown>) => boolean, ms = 3000): Promise<Record<string, unknown>> {
    const t0 = Date.now();
    for (;;) {
      const p = this.latest(type);
      if (pred(p)) return p;
      if (Date.now() - t0 > ms) throw new Error(`timeout: ${JSON.stringify(p).slice(0, 300)}`);
      await new Promise((r) => setTimeout(r, 5));
    }
  }
}

let server: HiddenWorldServer | undefined;
const clients: Client[] = [];
afterEach(async () => {
  for (const c of clients.splice(0)) c.ws.close();
  await server?.stop();
  server = undefined;
});

async function boot(opts: { solo?: boolean } = {}) {
  server = new HiddenWorldServer({ port: 0, solo: opts.solo ?? false, log: () => {}, game: { randomSeed: () => 20261216 } });
  await server.start();
  const port = server.bridge.boundPort;
  const operator = await Client.open(port);
  expect((await operator.hello({ role: "operator", token: server.bridge.consoleToken })).type).toBe("hello");
  const decoder = await Client.open(port);
  expect((await decoder.hello({ role: "decoder", pairingCode: server.bridge.pairingCode.code })).type).toBe("hello");
  return { port, operator, decoder };
}

let cmd = 0;
function act(c: Client, action: string, target?: string | number, extra: object = {}) {
  const pub = c.latest(MSG.PUBLIC);
  const commandId = `t${++cmd}`;
  c.send(MSG.ACTION, { commandId, puzzleId: pub.puzzleId, action, ...(target !== undefined ? { target } : {}), ...extra });
  return c.waitFor((e) => e.type === MSG.RESULT && e.payload.commandId === commandId).then((e) => e.payload);
}

describe("Hidden World サーバー", () => {
  it("2 人で全ステージを通し、Operator への通信に秘密が一切含まれない", async () => {
    const { operator, decoder } = await boot();
    operator.send(MSG.CONTROL, { action: "setTutorial", tutorial: false });
    await operator.until(MSG.PUBLIC, (p) => p.tutorial === false);
    operator.send(MSG.CONTROL, { action: "start" });
    const secrets: string[] = [];
    for (const stage of [1, 2, 3]) {
      const pub = await operator.until(MSG.PUBLIC, (p) => p.phase === "STAGE" && p.stage === stage);
      const secret = await decoder.until(MSG.SECRET, (s) => s.puzzleId === pub.puzzleId);
      secrets.push(JSON.stringify(secret.privatePayload));
      // Decoder の公開状態には操作盤の詳細が無い
      expect(decoder.latest(MSG.PUBLIC).publicObjects).toBeNull();
      // サーバー内部の正解で解く（通信だけを検査するため）
      for (const step of server!.game.currentPuzzle!.solution()) {
        expect(await act(operator, step.action, step.target)).toMatchObject({ accepted: true });
      }
      await operator.until(MSG.PUBLIC, (p) => p.phase === "STAGE_CLEAR" || p.phase === "RESULT");
      await new Promise((r) => setTimeout(r, STAGE_CLEAR_MS + 100));
    }
    const result = await operator.until(MSG.PUBLIC, (p) => p.phase === "RESULT");
    expect(result.result).toMatchObject({ outcome: "escaped", stagesCleared: 3, seed: 20261216 });

    // ---- 情報漏れの検査（Operator が受け取った生の文字列すべて） ----
    const all = operator.raw.join("\n");
    for (const key of ['"privatePayload"', '"entries"', '"hazards"', '"order"', '"low"', '"high"', '"hints"', MSG.SECRET]) {
      expect(all, key).not.toContain(key);
    }
    for (const s of secrets) {
      const payload = JSON.parse(s) as Record<string, unknown>;
      if (payload.kind === "wiring") {
        for (const e of payload.entries as { order: string[] }[]) expect(all).not.toContain(JSON.stringify(e.order));
      }
    }
    // seed は結果画面より前には送られていない
    const firstResult = operator.raw.findIndex((t) => t.includes('"seed"'));
    const firstResultPhase = operator.raw.findIndex((t) => t.includes('"phase":"RESULT"'));
    expect(firstResult).toBeGreaterThanOrEqual(firstResultPhase);
    // Decoder だけが秘密を受け取っている
    expect(decoder.inbox.some((e) => e.type === MSG.SECRET)).toBe(true);
  }, 30_000);

  it("Decoder はロビー操作できず、Operator はヒントを使えない。古い問題の入力は拒否", async () => {
    const { operator, decoder } = await boot();
    decoder.send(MSG.CONTROL, { action: "start" });
    await new Promise((r) => setTimeout(r, 100));
    expect(operator.latest(MSG.PUBLIC).phase).toBe("LOBBY");
    operator.send(MSG.CONTROL, { action: "setTutorial", tutorial: false });
    operator.send(MSG.CONTROL, { action: "start" });
    await operator.until(MSG.PUBLIC, (p) => p.phase === "STAGE");
    expect(await act(operator, "hint")).toMatchObject({ accepted: false, reason: "ROLE_DENIED" });
    expect(await act(operator, "connect", 0, { puzzleId: "old-puzzle" })).toMatchObject({ accepted: false, reason: "STALE_PUZZLE" });
    expect(await act(operator, "connect", "x".repeat(40))).toMatchObject({ accepted: false, reason: "SCHEMA" });
  });

  it("同じ commandId は二度実行しない", async () => {
    const { operator } = await boot();
    operator.send(MSG.CONTROL, { action: "setTutorial", tutorial: false });
    operator.send(MSG.CONTROL, { action: "start" });
    const pub = await operator.until(MSG.PUBLIC, (p) => p.phase === "STAGE");
    const wiring = pub.publicObjects as { terminals: { index: number; glyph: string }[] };
    const first = server!.game.currentPuzzle!.solution()[0]!;
    const wrong = wiring.terminals.find((t) => t.index !== first.target)!;
    const payload = { commandId: "dup-1", puzzleId: pub.puzzleId, action: "connect", target: wrong.index };
    operator.send(MSG.ACTION, payload);
    operator.send(MSG.ACTION, payload);
    await new Promise((r) => setTimeout(r, 200));
    expect(operator.inbox.filter((e) => e.type === MSG.RESULT && e.payload.commandId === "dup-1")).toHaveLength(2);
    expect((await operator.until(MSG.PUBLIC, (p) => p.mistakes === 1)).mistakes).toBe(1);
  });

  it("Decoder の切断で一時停止し、再接続で役割別の最新状態と秘密を受け取る", async () => {
    const { port, operator, decoder } = await boot();
    operator.send(MSG.CONTROL, { action: "setTutorial", tutorial: false });
    operator.send(MSG.CONTROL, { action: "start" });
    const pub = await operator.until(MSG.PUBLIC, (p) => p.phase === "STAGE");
    const hello = decoder.inbox.find((e) => e.type === "hello")!;
    decoder.ws.close();
    await operator.until(MSG.PUBLIC, (p) => p.paused === true && p.roles !== undefined && (p.roles as { decoder: boolean }).decoder === false);
    const again = await Client.open(port);
    expect((await again.hello({ role: "decoder", token: hello.payload.token })).type).toBe("hello");
    const secret = await again.until(MSG.SECRET, (s) => s.puzzleId === pub.puzzleId);
    expect(secret.privatePayload).toBeTruthy();
    await operator.until(MSG.PUBLIC, (p) => p.paused === true && typeof p.resumeInMs === "number");
    await operator.until(MSG.PUBLIC, (p) => p.paused === false, 5000);
  }, 10_000);

  it("本編モードではブラウザの Decoder（コンソールトークン）を拒否し、開発モードでだけ許す", async () => {
    const { port } = await boot();
    const browserDecoder = await Client.open(port);
    expect((await browserDecoder.hello({ role: "decoder", token: server!.bridge.consoleToken })).type).toBe("error");
    await server!.stop();
    server = new HiddenWorldServer({ port: 0, solo: true, log: () => {} });
    await server.start();
    const solo = await Client.open(server.bridge.boundPort);
    expect((await solo.hello({ role: "decoder", token: server.bridge.consoleToken })).type).toBe("hello");
  });

  it("ペアリングコードは Operator にだけ配信する", async () => {
    const { operator, decoder } = await boot();
    await operator.waitFor((e) => e.type === MSG.PAIRING);
    await new Promise((r) => setTimeout(r, 1200));
    expect(decoder.inbox.some((e) => e.type === MSG.PAIRING)).toBe(false);
  });
});

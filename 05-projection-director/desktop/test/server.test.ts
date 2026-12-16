import { afterEach, describe, expect, it } from "vitest";
import WebSocket from "ws";
import { mkdtempSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { decodeEnvelope, encodeEnvelope, type Envelope } from "@sabera-hmi/communication";
import { ProjectionServer, loadPresets } from "../server/app.ts";
import { APP_ID, MSG } from "../server/protocol.ts";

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

let server: ProjectionServer | undefined;
const clients: Client[] = [];
afterEach(async () => {
  for (const c of clients.splice(0)) c.ws.close();
  await server?.stop();
  server = undefined;
});

async function boot(presetFile?: string) {
  server = new ProjectionServer({ port: 0, log: () => {}, ...(presetFile ? { presetFile } : {}) });
  await server.start();
  const port = server.bridge.boundPort;
  const console_ = await Client.open(port);
  expect((await console_.hello({ role: "console", token: server.bridge.consoleToken })).type).toBe("hello");
  const projector = await Client.open(port);
  expect((await projector.hello({ role: "projector", token: server.bridge.consoleToken })).type).toBe("hello");
  const director = await Client.open(port);
  expect((await director.hello({ role: "director", pairingCode: server.bridge.pairingCode.code })).type).toBe("hello");
  return { port, console_, projector, director };
}

let cmd = 0;
function adjust(c: Client, cornerIndex: number, dxPx: number, dyPx: number, extra: object = {}): string {
  const commandId = `t-${++cmd}`;
  c.send(MSG.ADJUST, { commandId, cornerIndex, dxPx, dyPx, ...extra });
  return commandId;
}
function action(c: Client, a: string, extra: object = {}): string {
  const commandId = `t-${++cmd}`;
  c.send(MSG.ACTION, { commandId, action: a, ...extra });
  return commandId;
}
const resultOf = (c: Client, id: string) => c.waitFor((e) => e.type === MSG.RESULT && e.payload.commandId === id).then((e) => e.payload);

describe("Projection Director サーバー", () => {
  it("スマホの調整が全員に配信され、投影ウィンドウは表示専用", async () => {
    const { console_, projector, director } = await boot();
    const s0 = await director.until(MSG.STATE, (p) => p.directorConnected === true);
    const id = adjust(director, 1, -8, 8, { expectedRevision: s0.revision });
    expect((await resultOf(director, id)).accepted).toBe(true);
    for (const c of [console_, projector, director]) {
      const s = await c.until(MSG.STATE, (p) => (p.corners as { x: number }[])[1]?.x === 1912);
      expect(s.selectedCorner).toBe(1);
      expect((s.matrix as number[]).length).toBe(9);
    }
    // 投影ウィンドウは調整できない（大きさの報告と暗転だけ）
    expect((await resultOf(projector, adjust(projector, 0, 8, 0))).reason).toBe("ROLE_DENIED");
    expect((await resultOf(projector, action(projector, "viewport", { width: 1920, height: 1080 }))).accepted).toBe(true);
    expect((await resultOf(projector, action(projector, "blackout", { on: true }))).accepted).toBe(true);
    await console_.until(MSG.STATE, (p) => p.blackout === true && (p.projectorViewport as { width: number } | null)?.width === 1920);
    // ペアリングコードは操作パネルにだけ届く
    expect(console_.inbox.some((e) => e.type === MSG.PAIRING)).toBe(true);
    expect(director.inbox.some((e) => e.type === MSG.PAIRING)).toBe(false);
    expect(projector.inbox.some((e) => e.type === MSG.PAIRING)).toBe(false);
  });

  it("同じ commandId は 1 回だけ実行し、形式不正は拒否する", async () => {
    const { director } = await boot();
    director.send(MSG.ADJUST, { commandId: "dup", cornerIndex: 0, dxPx: 8, dyPx: 0 });
    director.send(MSG.ADJUST, { commandId: "dup", cornerIndex: 0, dxPx: 8, dyPx: 0 });
    await director.until(MSG.STATE, (p) => (p.corners as { x: number }[])[0]?.x === 8);
    await new Promise((r) => setTimeout(r, 100));
    expect((director.latest(MSG.STATE).corners as { x: number }[])[0]!.x).toBe(8);
    expect(director.inbox.filter((e) => e.type === MSG.RESULT && e.payload.commandId === "dup")).toHaveLength(2);
    expect((await resultOf(director, adjust(director, 0, 1.5, 0))).reason).toBe("SCHEMA");
    expect((await resultOf(director, action(director, "fly"))).reason).toBe("SCHEMA");
  });

  it("スマホが切断すると接続表示が消え、再接続で最新の状態を受け取る", async () => {
    const { console_, director } = await boot();
    adjust(director, 0, 16, 0);
    await console_.until(MSG.STATE, (p) => p.directorConnected === true && (p.corners as { x: number }[])[0]?.x === 16);
    director.ws.close();
    await console_.until(MSG.STATE, (p) => p.directorConnected === false, 5000);
    const again = await Client.open(server!.bridge.boundPort);
    const token = String(director.inbox.find((e) => e.type === "hello")!.payload.token);
    expect((await again.hello({ role: "director", token })).type).toBe("hello");
    const s = await again.until(MSG.STATE, (p) => p.directorConnected === true);
    expect((s.corners as { x: number }[])[0]!.x).toBe(16);
  });

  it("プリセットをファイルに保存し、書き出しは操作パネルにだけ返す", async () => {
    const file = join(mkdtempSync(join(tmpdir(), "pd-")), "presets.json");
    const { console_, director } = await boot(file);
    adjust(director, 0, 24, 8);
    expect((await resultOf(director, action(director, "save", { name: "会場" }))).accepted).toBe(true);
    const saved = JSON.parse(readFileSync(file, "utf8")) as { name: string }[];
    expect(saved.map((p) => p.name)).toEqual(["会場"]);
    expect(loadPresets(file)).toHaveLength(1);
    expect((await resultOf(director, action(director, "export"))).reason).toBe("ROLE_DENIED");
    expect((await resultOf(console_, action(console_, "export"))).accepted).toBe(true);
    const doc = await console_.waitFor((e) => e.type === MSG.EXPORT);
    expect(doc.payload.format).toBe("sabera-projection-director");
    expect(director.inbox.some((e) => e.type === MSG.EXPORT)).toBe(false);
  });
});

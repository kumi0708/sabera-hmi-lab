// PC 側ブリッジサーバー（Node）。docs/architecture/PROTOCOL.md の v1 を実装する。
// 既定で 127.0.0.1 のみにバインドする。LAN 公開（WSS + 証明書ピン留め）は未実装のため提供しない。
import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import { randomBytes, randomInt, randomUUID, timingSafeEqual } from "node:crypto";
import { readFile, stat } from "node:fs/promises";
import { extname, join, normalize, resolve, sep } from "node:path";
import { WebSocketServer, type WebSocket } from "ws";
import {
  DedupWindow,
  ErrorCodes,
  MessageTypes,
  PROTOCOL_VERSION,
  decodeEnvelope,
  encodeEnvelope,
  type Envelope,
  type ErrorCode,
  type JsonObject,
} from "./envelope.ts";

export interface BridgeServerOptions {
  appId: string;
  serverName: string;
  port: number;
  /** 127.0.0.1 以外は拒否する（LAN 公開は未実装）。 */
  host?: string;
  /** ペアリングコードで認証できる役割（例: Android の operator / decoder）。 */
  pairingRoles: string[];
  /** コンソールトークン（URL フラグメント）で認証できる役割（例: ブラウザの console / operator）。 */
  consoleRoles: string[];
  /** 同時に1接続だけ許す役割。新しい接続が Ready になると古い接続を閉じる。 */
  exclusiveRoles?: string[];
  heartbeatMs?: number;
  staleMs?: number;
  /**
   * 役割ごとの心拍・途絶判定（例: 操作端末だけ 100ms/500ms のウォッチドッグにし、
   * 背景タブでタイマーが間引かれるブラウザの監視画面は緩くする）。未指定の役割は heartbeatMs / staleMs。
   */
  roleTiming?: Record<string, { heartbeatMs: number; staleMs: number }>;
  pairingTtlMs?: number;
  /** ビルド済みブラウザ UI の配信元（任意）。 */
  staticDir?: string;
  /** 単調時刻 ms。 */
  clock?: () => number;
  log?: (line: string) => void;
}

export interface BridgeClient {
  readonly connectionId: string;
  readonly sessionId: string;
  readonly role: string;
  readonly clientName: string;
  readonly readyAtMs: number;
  lastRecvAtMs: number;
}

export type ClientGoneReason = "closed" | "stale" | "superseded" | "shutdown";

export interface BridgeHandlers {
  onReady?: (c: BridgeClient) => void;
  onGone?: (c: BridgeClient, reason: ClientGoneReason) => void;
  /** hello / heartbeat 以外のメッセージ。 */
  onMessage?: (c: BridgeClient, e: Envelope) => void;
  /**
   * 確立済み接続の全受信（心拍を含む）の直前に呼ぶ。false を返すと受信しなかったことにする
   * （通信断の注入用。心拍に応答せず、stale 判定も進む）。
   */
  onInbound?: (c: BridgeClient, e: Envelope) => boolean;
}

interface Conn extends BridgeClient {
  ws: WebSocket;
  sendSeq: number;
  lastSeq: number;
  dedup: DedupWindow;
  ready: boolean;
}

interface TokenInfo {
  role: string;
  clientName: string;
}

const MIME: Record<string, string> = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".woff2": "font/woff2",
  ".wav": "audio/wav",
  ".ogg": "audio/ogg",
};

export class BridgeServer {
  readonly consoleToken = randomBytes(32).toString("hex");
  private readonly opts: Required<Omit<BridgeServerOptions, "staticDir" | "exclusiveRoles" | "roleTiming">> & Pick<BridgeServerOptions, "staticDir" | "exclusiveRoles" | "roleTiming">;
  private http?: Server;
  private wss?: WebSocketServer;
  private readonly conns = new Map<string, Conn>();
  private readonly tokens = new Map<string, TokenInfo>();
  private pairing = { code: "", expiresAt: 0 };
  private failures: number[] = [];
  private lockedUntil = 0;
  private timer?: NodeJS.Timeout;
  private handlers: BridgeHandlers = {};

  constructor(options: BridgeServerOptions) {
    const host = options.host ?? "127.0.0.1";
    if (host !== "127.0.0.1" && host !== "::1" && host !== "localhost") {
      throw new Error(`ループバック以外へのバインドは未対応です（LAN 公開は未実装）: ${host}`);
    }
    this.opts = {
      host,
      heartbeatMs: 1000,
      staleMs: 3000,
      pairingTtlMs: 120_000,
      clock: () => performance.now(),
      log: (l) => console.log(l),
      ...options,
    } as typeof this.opts;
    this.rotatePairingCode();
  }

  setHandlers(h: BridgeHandlers): void {
    this.handlers = h;
  }

  get pairingCode(): { code: string; expiresInMs: number } {
    if (this.opts.clock() > this.pairing.expiresAt) this.rotatePairingCode();
    return { code: this.pairing.code, expiresInMs: Math.max(0, this.pairing.expiresAt - this.opts.clock()) };
  }

  get address(): string {
    return `http://${this.opts.host}:${this.boundPort}`;
  }

  /** ブラウザ UI 用 URL（トークンはフラグメントに入れ、サーバーへは送られない）。 */
  consoleUrl(path = "/"): string {
    return `${this.address}${path}#token=${this.consoleToken}`;
  }

  get boundPort(): number {
    const a = this.http?.address();
    return typeof a === "object" && a ? a.port : this.opts.port;
  }

  clients(role?: string): BridgeClient[] {
    return [...this.conns.values()].filter((c) => c.ready && (role === undefined || c.role === role));
  }

  async start(): Promise<void> {
    this.http = createServer((req, res) => void this.serveStatic(req, res));
    this.wss = new WebSocketServer({ server: this.http, path: "/bridge", maxPayload: 256 * 1024 });
    this.wss.on("connection", (ws, req) => this.onConnection(ws, req));
    await new Promise<void>((ok, ng) => {
      this.http!.once("error", ng);
      this.http!.listen(this.opts.port, this.opts.host, () => ok());
    });
    const minStale = Math.min(this.opts.staleMs, ...Object.values(this.opts.roleTiming ?? {}).map((t) => t.staleMs));
    this.timer = setInterval(() => this.sweep(), Math.max(20, Math.min(this.opts.heartbeatMs, minStale / 4)));
  }

  async stop(): Promise<void> {
    if (this.timer) clearInterval(this.timer);
    for (const c of [...this.conns.values()]) this.drop(c, "shutdown");
    await new Promise<void>((ok) => this.wss?.close(() => ok()) ?? ok());
    await new Promise<void>((ok) => this.http?.close(() => ok()) ?? ok());
  }

  send(client: BridgeClient, type: string, payload: object = {}): boolean {
    const c = this.conns.get(client.connectionId);
    if (!c || !c.ready || c.ws.readyState !== c.ws.OPEN) return false;
    this.rawSend(c, type, payload);
    return true;
  }

  broadcast(type: string, payloadFor: (c: BridgeClient) => object | null): number {
    let n = 0;
    for (const c of this.conns.values()) {
      if (!c.ready) continue;
      const p = payloadFor(c);
      if (p !== null && this.send(c, type, p)) n++;
    }
    return n;
  }

  // ---- 内部処理 ----

  private rotatePairingCode(): void {
    this.pairing = { code: String(randomInt(0, 1_000_000)).padStart(6, "0"), expiresAt: this.opts.clock() + this.opts.pairingTtlMs };
    this.opts.log(`[bridge] ペアリングコード: ${this.pairing.code}（${Math.round(this.opts.pairingTtlMs / 1000)}秒有効・一回限り）`);
  }

  private onConnection(ws: WebSocket, req: IncomingMessage): void {
    const conn: Conn = {
      ws,
      connectionId: randomUUID(),
      sessionId: "",
      role: "",
      clientName: "",
      readyAtMs: 0,
      lastRecvAtMs: this.opts.clock(),
      sendSeq: 0,
      lastSeq: 0,
      dedup: new DedupWindow(),
      ready: false,
    };
    this.conns.set(conn.connectionId, conn);
    this.opts.log(`[bridge] 接続 ${req.socket.remoteAddress ?? "?"}`);
    ws.on("message", (data, isBinary) => {
      if (isBinary) return this.reject(conn, ErrorCodes.SCHEMA, "バイナリは受け付けません");
      this.onText(conn, data.toString());
    });
    ws.on("close", () => this.drop(conn, "closed"));
    ws.on("error", () => this.drop(conn, "closed"));
  }

  private onText(conn: Conn, text: string): void {
    const r = decodeEnvelope(text);
    if (!r.ok) {
      if (!conn.ready) return this.reject(conn, ErrorCodes.SCHEMA, r.reason);
      this.rawSend(conn, MessageTypes.ERROR, { code: ErrorCodes.SCHEMA, message: r.reason });
      return;
    }
    const e = r.envelope;
    if (!conn.dedup.firstTime(e.id)) return;
    if (e.seq <= conn.lastSeq) return;
    conn.lastSeq = e.seq;
    if (conn.ready && this.handlers.onInbound && !this.handlers.onInbound(conn, e)) return;
    conn.lastRecvAtMs = this.opts.clock();

    if (!conn.ready) {
      if (e.type !== MessageTypes.HELLO) return this.reject(conn, ErrorCodes.PAIRING_REQUIRED, "hello が必要です");
      return this.onHello(conn, e);
    }
    // 古いセッション（別接続）の命令は破棄する。
    if (e.sessionId !== conn.sessionId) return;
    if (e.type === MessageTypes.HEARTBEAT) {
      this.rawSend(conn, MessageTypes.HEARTBEAT, { ackId: e.id });
      return;
    }
    this.handlers.onMessage?.(conn, e);
  }

  private onHello(conn: Conn, e: Envelope): void {
    const p = e.payload;
    if (p.protocol !== PROTOCOL_VERSION) return this.reject(conn, ErrorCodes.SCHEMA, "プロトコル版が違います");
    if (p.appId !== this.opts.appId) return this.reject(conn, ErrorCodes.APP_MISMATCH, `このサーバーは ${this.opts.appId} 用です`);
    const role = typeof p.role === "string" ? p.role : "";
    const clientName = (typeof p.clientName === "string" ? p.clientName : "").slice(0, 64);
    const now = this.opts.clock();

    let info: TokenInfo | undefined;
    if (typeof p.token === "string" && p.token.length > 0) {
      if (this.opts.consoleRoles.includes(role) && safeEqual(p.token, this.consoleToken)) {
        info = { role, clientName };
      } else {
        const t = this.tokens.get(p.token);
        if (!t || t.role !== role) return this.reject(conn, ErrorCodes.TOKEN_INVALID, "トークンが無効です。ペアリングし直してください");
        info = t;
      }
    } else if (typeof p.pairingCode === "string") {
      if (!this.opts.pairingRoles.includes(role)) return this.reject(conn, ErrorCodes.ROLE_DENIED, `役割 ${role} はペアリングできません`);
      if (now < this.lockedUntil) return this.reject(conn, ErrorCodes.RATE_LIMITED, "失敗が続いたため 60 秒ロックしています");
      if (now > this.pairing.expiresAt) {
        this.rotatePairingCode();
        return this.reject(conn, ErrorCodes.PAIRING_EXPIRED, "コードの期限が切れました。新しいコードを入力してください");
      }
      if (!safeEqual(p.pairingCode, this.pairing.code)) {
        this.failures = [...this.failures.filter((t) => now - t < 60_000), now];
        if (this.failures.length >= 5) {
          this.lockedUntil = now + 60_000;
          this.failures = [];
        }
        return this.reject(conn, ErrorCodes.PAIRING_INVALID, "コードが違います");
      }
      info = { role, clientName };
      this.rotatePairingCode(); // 一回限り
    } else {
      return this.reject(conn, ErrorCodes.PAIRING_REQUIRED, "ペアリングコードが必要です");
    }

    const token = typeof p.token === "string" && p.token.length > 0 ? p.token : randomBytes(32).toString("hex");
    if (!this.tokens.has(token) && token !== this.consoleToken) this.tokens.set(token, info);
    Object.assign(conn, { sessionId: "s-" + randomUUID(), role: info.role, clientName: info.clientName || clientName, readyAtMs: now, ready: true });
    if (this.opts.exclusiveRoles?.includes(conn.role)) {
      for (const other of this.conns.values()) {
        if (other !== conn && other.ready && other.role === conn.role) this.drop(other, "superseded");
      }
    }
    this.rawSend(conn, MessageTypes.HELLO, {
      accepted: true,
      sessionId: conn.sessionId,
      token,
      role: conn.role,
      serverName: this.opts.serverName,
      heartbeatMs: this.timingOf(conn.role).heartbeatMs,
      staleMs: this.timingOf(conn.role).staleMs,
    });
    this.opts.log(`[bridge] Ready ${conn.role} "${conn.clientName}" ${conn.sessionId}`);
    this.handlers.onReady?.(conn);
  }

  private reject(conn: Conn, code: ErrorCode, message: string): void {
    this.rawSend(conn, MessageTypes.ERROR, { code, message });
    this.opts.log(`[bridge] 拒否 ${code}: ${message}`);
    conn.ws.close(1008, code);
    this.conns.delete(conn.connectionId);
  }

  private rawSend(conn: Conn, type: string, payload: object): void {
    if (conn.ws.readyState !== conn.ws.OPEN) return;
    const env: Envelope<object> = {
      v: 1,
      sessionId: conn.sessionId,
      seq: ++conn.sendSeq,
      id: randomUUID(),
      type,
      source: "desktop",
      sentAtMs: Math.round(this.opts.clock()),
      payload,
    };
    conn.ws.send(encodeEnvelope(env));
  }

  private timingOf(role: string): { heartbeatMs: number; staleMs: number } {
    return this.opts.roleTiming?.[role] ?? { heartbeatMs: this.opts.heartbeatMs, staleMs: this.opts.staleMs };
  }

  private sweep(): void {
    const now = this.opts.clock();
    for (const c of [...this.conns.values()]) {
      // hello 前の接続は既定の staleMs で打ち切る。
      const limit = c.ready ? this.timingOf(c.role).staleMs : this.opts.staleMs;
      if (now - c.lastRecvAtMs > limit) this.drop(c, c.ready ? "stale" : "closed");
    }
  }

  private drop(c: Conn, reason: ClientGoneReason): void {
    if (!this.conns.delete(c.connectionId)) return;
    try {
      c.ws.close(1000, reason);
    } catch {
      /* すでに閉じている */
    }
    if (c.ready) {
      this.opts.log(`[bridge] 離脱 ${c.role} ${c.sessionId}（${reason}）`);
      this.handlers.onGone?.(c, reason);
    }
  }

  private async serveStatic(req: IncomingMessage, res: ServerResponse): Promise<void> {
    const dir = this.opts.staticDir;
    if (!dir || req.method !== "GET") {
      res.writeHead(404).end();
      return;
    }
    const root = resolve(dir);
    const urlPath = decodeURIComponent((req.url ?? "/").split("?")[0] ?? "/");
    let file = normalize(join(root, urlPath));
    if (!file.startsWith(root + sep) && file !== root) {
      res.writeHead(403).end();
      return;
    }
    try {
      if ((await stat(file)).isDirectory()) file = join(file, "index.html");
      const body = await readFile(file);
      res.writeHead(200, {
        "content-type": MIME[extname(file)] ?? "application/octet-stream",
        "cache-control": "no-store",
        "x-content-type-options": "nosniff",
      });
      res.end(body);
    } catch {
      res.writeHead(404).end();
    }
  }
}

function safeEqual(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/**
 * 命令の重複実行を防ぐ台帳。同じ commandId には前回の結果を返す。
 */
export class CommandLedger<R extends JsonObject | object> {
  private readonly results = new Map<string, R>();
  constructor(private readonly capacity = 2048) {}

  /** 既に処理済みなら前回の結果、未処理なら undefined。 */
  previous(commandId: string): R | undefined {
    return this.results.get(commandId);
  }

  record(commandId: string, result: R): R {
    this.results.set(commandId, result);
    while (this.results.size > this.capacity) this.results.delete(this.results.keys().next().value as string);
    return result;
  }
}

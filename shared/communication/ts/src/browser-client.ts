// ブラウザ用クライアント。トークンは URL フラグメント #token= から受け取る（サーバーには送られない）。
// Kotlin の BridgeClient と同じ規則: 接続ごとに seq を振り直し、重複と seq 逆転を捨て、命令は再送しない。
import { DedupWindow, MessageTypes, decodeEnvelope, encodeEnvelope, type Envelope, type JsonObject } from "./envelope.ts";

export type BrowserBridgeState =
  | { kind: "idle" }
  | { kind: "connecting"; attempt: number }
  | { kind: "ready"; sessionId: string; serverName: string }
  | { kind: "unauthorized"; reason: string }
  | { kind: "reconnecting"; attempt: number; inMs: number; reason: string };

export interface BrowserBridgeOptions {
  url: string;
  appId: string;
  role: string;
  clientName: string;
  token: string;
  /** WebSocket 実装（テスト差し替え用）。 */
  WebSocketImpl?: typeof WebSocket;
  now?: () => number;
}

export function tokenFromLocation(hash: string = globalThis.location?.hash ?? ""): string | null {
  const m = /(?:^#|&)token=([0-9a-f]{64})/.exec(hash);
  return m ? m[1]! : null;
}

export function bridgeUrlFromLocation(loc: Location = globalThis.location): string {
  const proto = loc.protocol === "https:" ? "wss:" : "ws:";
  return `${proto}//${loc.host}/bridge`;
}

export class BrowserBridge {
  state: BrowserBridgeState = { kind: "idle" };
  heartbeatRttMs: number | null = null;
  private ws: WebSocket | null = null;
  private sessionId = "";
  private seq = 0;
  private lastRecvSeq = 0;
  private lastRecvAt = 0;
  private readonly dedup = new DedupWindow();
  private attempt = 0;
  private hbTimer: ReturnType<typeof setInterval> | null = null;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly hbSent = new Map<string, number>();
  private running = false;
  private readonly listeners = new Set<(e: Envelope) => void>();
  private readonly stateListeners = new Set<(s: BrowserBridgeState) => void>();
  private readonly WS: typeof WebSocket;
  private readonly now: () => number;

  constructor(private readonly opts: BrowserBridgeOptions) {
    this.WS = opts.WebSocketImpl ?? WebSocket;
    this.now = opts.now ?? (() => performance.now());
  }

  onMessage(fn: (e: Envelope) => void): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  onState(fn: (s: BrowserBridgeState) => void): () => void {
    this.stateListeners.add(fn);
    fn(this.state);
    return () => this.stateListeners.delete(fn);
  }

  start(): void {
    this.running = true;
    this.open();
  }

  stop(): void {
    this.running = false;
    if (this.retryTimer) clearTimeout(this.retryTimer);
    this.teardown();
    this.setState({ kind: "idle" });
  }

  /** Ready のときだけ送る。送れなければ false（再送しない）。 */
  send(type: string, payload: object = {}): Envelope<object> | null {
    if (this.state.kind !== "ready" || !this.ws || this.ws.readyState !== 1) return null;
    const env: Envelope<object> = {
      v: 1, sessionId: this.sessionId, seq: ++this.seq, id: crypto.randomUUID(),
      type, source: "browser", sentAtMs: Math.round(this.now()), payload,
    };
    this.ws.send(encodeEnvelope(env));
    return env;
  }

  private setState(s: BrowserBridgeState): void {
    this.state = s;
    this.stateListeners.forEach((f) => f(s));
  }

  private open(): void {
    this.teardown();
    this.setState({ kind: "connecting", attempt: this.attempt });
    const ws = new this.WS(this.opts.url);
    this.ws = ws;
    this.seq = 0;
    this.lastRecvSeq = 0;
    this.dedup.clear();
    ws.onopen = () => {
      const hello: Envelope<object> = {
        v: 1, sessionId: "", seq: ++this.seq, id: crypto.randomUUID(), type: MessageTypes.HELLO, source: "browser",
        sentAtMs: Math.round(this.now()),
        payload: { protocol: 1, appId: this.opts.appId, role: this.opts.role, clientName: this.opts.clientName, token: this.opts.token },
      };
      ws.send(encodeEnvelope(hello));
    };
    ws.onmessage = (ev) => this.onText(String(ev.data));
    ws.onclose = () => {
      if (this.ws !== ws) return;
      this.teardown();
      if (this.state.kind !== "unauthorized") this.scheduleRetry("切断されました");
    };
  }

  private onText(text: string): void {
    const r = decodeEnvelope(text);
    if (!r.ok) return;
    const e = r.envelope;
    if (!this.dedup.firstTime(e.id) || e.seq <= this.lastRecvSeq) return;
    this.lastRecvSeq = e.seq;
    this.lastRecvAt = this.now();
    if (e.type === MessageTypes.HELLO && e.payload.accepted === true) {
      this.sessionId = String(e.payload.sessionId);
      this.attempt = 0;
      this.setState({ kind: "ready", sessionId: this.sessionId, serverName: String(e.payload.serverName ?? "") });
      this.startHeartbeat(Number(e.payload.heartbeatMs ?? 1000), Number(e.payload.staleMs ?? 3000));
      return;
    }
    if (e.type === MessageTypes.ERROR && this.state.kind !== "ready") {
      this.setState({ kind: "unauthorized", reason: String((e.payload as JsonObject).message ?? e.payload.code) });
      this.teardown();
      return;
    }
    if (e.type === MessageTypes.HEARTBEAT) {
      const sent = this.hbSent.get(String(e.payload.ackId));
      if (sent !== undefined) {
        this.heartbeatRttMs = this.now() - sent;
        this.hbSent.delete(String(e.payload.ackId));
      }
      return;
    }
    if (this.state.kind === "ready" && e.sessionId === this.sessionId) this.listeners.forEach((f) => f(e));
  }

  private startHeartbeat(hbMs: number, staleMs: number): void {
    if (this.hbTimer) clearInterval(this.hbTimer);
    this.hbTimer = setInterval(() => {
      if (this.now() - this.lastRecvAt > staleMs) {
        this.teardown();
        this.scheduleRetry(`無通信 ${staleMs}ms`);
        return;
      }
      const env = this.send(MessageTypes.HEARTBEAT);
      if (env) {
        this.hbSent.set(env.id, env.sentAtMs);
        if (this.hbSent.size > 32) this.hbSent.delete(this.hbSent.keys().next().value as string);
      }
    }, hbMs);
  }

  private teardown(): void {
    if (this.hbTimer) clearInterval(this.hbTimer);
    this.hbTimer = null;
    this.hbSent.clear();
    const ws = this.ws;
    this.ws = null;
    this.sessionId = "";
    if (ws && ws.readyState <= 1) ws.close();
  }

  private scheduleRetry(reason: string): void {
    if (!this.running) return;
    const delays = [250, 500, 1000, 2000, 4000];
    const wait = delays[Math.min(this.attempt, delays.length - 1)]!;
    this.attempt++;
    this.setState({ kind: "reconnecting", attempt: this.attempt, inMs: wait, reason });
    this.retryTimer = setTimeout(() => this.running && this.open(), wait);
  }
}

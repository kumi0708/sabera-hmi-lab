// プロトコル v1 のエンベロープ（docs/architecture/PROTOCOL.md）。Kotlin 実装と同じ判定をする。

export const PROTOCOL_VERSION = 1;

export type JsonValue = string | number | boolean | null | JsonValue[] | { [k: string]: JsonValue };
export type JsonObject = { [k: string]: JsonValue };

export interface Envelope<P extends object = JsonObject> {
  v: 1;
  sessionId: string;
  seq: number;
  id: string;
  type: string;
  source: string;
  sentAtMs: number;
  payload: P;
}

export const MessageTypes = {
  HELLO: "hello",
  HEARTBEAT: "heartbeat",
  SNAPSHOT: "state.snapshot",
  COMMAND_REQUEST: "command.request",
  COMMAND_RESULT: "command.result",
  ERROR: "error",
} as const;

export const ErrorCodes = {
  PAIRING_REQUIRED: "PAIRING_REQUIRED",
  PAIRING_INVALID: "PAIRING_INVALID",
  PAIRING_EXPIRED: "PAIRING_EXPIRED",
  TOKEN_INVALID: "TOKEN_INVALID",
  APP_MISMATCH: "APP_MISMATCH",
  ROLE_DENIED: "ROLE_DENIED",
  SCHEMA: "SCHEMA",
  RATE_LIMITED: "RATE_LIMITED",
} as const;
export type ErrorCode = (typeof ErrorCodes)[keyof typeof ErrorCodes];

export type DecodeResult = { ok: true; envelope: Envelope } | { ok: false; reason: string };

const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);
const isObj = (v: unknown): v is JsonObject => typeof v === "object" && v !== null && !Array.isArray(v);

export function decodeEnvelope(text: string): DecodeResult {
  let raw: unknown;
  try {
    raw = JSON.parse(text);
  } catch (e) {
    return { ok: false, reason: "JSON として解釈できません" };
  }
  if (!isObj(raw)) return { ok: false, reason: "オブジェクトではありません" };
  for (const k of ["v", "seq", "sentAtMs"] as const) {
    if (!isInt(raw[k])) return { ok: false, reason: `${k} は整数が必要です` };
  }
  for (const k of ["sessionId", "id", "type", "source"] as const) {
    if (typeof raw[k] !== "string") return { ok: false, reason: `${k} は文字列が必要です` };
  }
  if (raw.payload !== undefined && !isObj(raw.payload)) return { ok: false, reason: "payload はオブジェクトが必要です" };
  if (raw.v !== PROTOCOL_VERSION) return { ok: false, reason: `未対応のプロトコル版 ${String(raw.v)}` };
  if ((raw.id as string).trim() === "" || (raw.type as string).trim() === "") return { ok: false, reason: "id または type が空です" };
  if ((raw.seq as number) < 1) return { ok: false, reason: "seq は 1 以上が必要です" };
  return {
    ok: true,
    envelope: {
      v: 1,
      sessionId: raw.sessionId as string,
      seq: raw.seq as number,
      id: raw.id as string,
      type: raw.type as string,
      source: raw.source as string,
      sentAtMs: raw.sentAtMs as number,
      payload: (raw.payload as JsonObject | undefined) ?? {},
    },
  };
}

export function encodeEnvelope(e: Envelope<object>): string {
  return JSON.stringify(e);
}

/** 直近 N 件の ID を覚えて重複を判定する。 */
export class DedupWindow {
  private readonly order: string[] = [];
  private readonly seen = new Set<string>();
  constructor(private readonly capacity = 1024) {}

  firstTime(id: string): boolean {
    if (this.seen.has(id)) return false;
    this.seen.add(id);
    this.order.push(id);
    while (this.order.length > this.capacity) this.seen.delete(this.order.shift()!);
    return true;
  }

  clear(): void {
    this.order.length = 0;
    this.seen.clear();
  }
}

/** 直近 N 件から p50 / p95 を出す（最近傍順位法。Kotlin の LatencyWindow と同じ定義）。 */
export class LatencyWindow {
  private readonly values: number[] = [];
  constructor(private readonly capacity = 512) {}
  add(v: number): void {
    this.values.push(v);
    if (this.values.length > this.capacity) this.values.shift();
  }
  snapshot(): { count: number; p50: number; p95: number; max: number } {
    if (this.values.length === 0) return { count: 0, p50: 0, p95: 0, max: 0 };
    const s = [...this.values].sort((a, b) => a - b);
    const pick = (q: number) => s[Math.min(s.length, Math.max(1, Math.ceil(q * s.length))) - 1]!;
    return { count: s.length, p50: pick(0.5), p95: pick(0.95), max: s[s.length - 1]! };
  }
}

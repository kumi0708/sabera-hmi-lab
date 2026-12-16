// Hidden World サーバー: BridgeServer と HiddenWorldGame を結び、役割別に配信する。
// Operator（ブラウザ）へは game.public だけ、Decoder（Android）へは game.public（操作盤の詳細なし）と game.secret。
import { BridgeServer, CommandLedger, type BridgeClient } from "@sabera-hmi/communication/server";
import type { Envelope, JsonObject } from "@sabera-hmi/communication";
import { HiddenWorldGame, type GameOptions } from "./game.ts";
import {
  APP_ID,
  CONTROL_ACTIONS,
  DECODER_ACTIONS,
  DIFFICULTIES,
  MSG,
  OPERATOR_ACTIONS,
  REJECT_REASONS,
  ROLE_DECODER,
  ROLE_OPERATOR,
  type ActionPayload,
  type ControlPayload,
  type ResultPayload,
} from "./protocol.ts";

export interface HiddenWorldServerOptions {
  port: number;
  staticDir?: string;
  /** 開発モード: ブラウザの Decoder 画面（コンソールトークン）を許す。秘密が PC ブラウザに出るため本編では使わない。 */
  solo?: boolean;
  clock?: () => number;
  log?: (line: string) => void;
  game?: GameOptions;
  /** テスト用: 実時間ループを回さない */
  manualTick?: boolean;
}

export const NOTICE = "game.notice";

const isStr = (v: unknown, max = 128): v is string => typeof v === "string" && v.length > 0 && v.length <= max;
const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);

export function parseAction(p: JsonObject): ActionPayload | null {
  if (!isStr(p.commandId) || !isStr(p.puzzleId) || typeof p.action !== "string") return null;
  if (![...OPERATOR_ACTIONS, ...DECODER_ACTIONS].includes(p.action as never)) return null;
  if (p.target !== undefined && typeof p.target !== "string" && !isInt(p.target)) return null;
  if (typeof p.target === "string" && p.target.length > 16) return null;
  if (p.expectedRevision !== undefined && !isInt(p.expectedRevision)) return null;
  return {
    commandId: p.commandId, puzzleId: p.puzzleId, action: p.action as ActionPayload["action"],
    ...(p.target !== undefined ? { target: p.target as string | number } : {}),
    ...(p.expectedRevision !== undefined ? { expectedRevision: p.expectedRevision as number } : {}),
  };
}

export function parseControl(p: JsonObject): ControlPayload | null {
  if (typeof p.action !== "string" || !(CONTROL_ACTIONS as readonly string[]).includes(p.action)) return null;
  if (p.difficulty !== undefined && !(DIFFICULTIES as readonly string[]).includes(p.difficulty as string)) return null;
  if (p.tutorial !== undefined && typeof p.tutorial !== "boolean") return null;
  if (p.seed !== undefined && !isInt(p.seed)) return null;
  return p as unknown as ControlPayload;
}

export class HiddenWorldServer {
  readonly game: HiddenWorldGame;
  readonly bridge: BridgeServer;
  private readonly ledger = new CommandLedger<ResultPayload>();
  private readonly clock: () => number;
  private loop?: NodeJS.Timeout;
  private lastVersion = -1;
  private lastTimeSent = 0;
  private lastPairingPush = -Infinity;
  private readonly lastSecretKey = new Map<string, string>();

  constructor(private readonly opts: HiddenWorldServerOptions) {
    this.clock = opts.clock ?? (() => performance.now());
    this.game = new HiddenWorldGame(opts.game);
    this.bridge = new BridgeServer({
      appId: APP_ID,
      serverName: "Hidden World",
      port: opts.port,
      pairingRoles: [ROLE_DECODER],
      // 開発モードだけ、ブラウザの Decoder 画面をコンソールトークンで許す。
      consoleRoles: opts.solo ? [ROLE_OPERATOR, ROLE_DECODER] : [ROLE_OPERATOR],
      exclusiveRoles: [ROLE_OPERATOR, ROLE_DECODER],
      heartbeatMs: 1000,
      staleMs: 3000,
      // ブラウザは背景タブでタイマーが間引かれるため緩くする。
      roleTiming: { [ROLE_OPERATOR]: { heartbeatMs: 1000, staleMs: 6000 } },
      clock: this.clock,
      ...(opts.staticDir ? { staticDir: opts.staticDir } : {}),
      ...(opts.log ? { log: opts.log } : {}),
    });
    this.bridge.setHandlers({
      onReady: (c) => this.onReady(c),
      onGone: () => this.syncRoles(),
      onMessage: (c, e) => this.onMessage(c, e),
    });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    if (!this.opts.manualTick) this.loop = setInterval(() => this.pump(), 50);
  }

  async stop(): Promise<void> {
    if (this.loop) clearInterval(this.loop);
    await this.bridge.stop();
  }

  /** 時間を進め、変化があれば配信する。変化が無くても残り時間の表示用に 1 秒ごとに送る。 */
  pump(): void {
    const now = this.clock();
    this.game.advance(now);
    if (now - this.lastPairingPush >= 1000) {
      this.lastPairingPush = now;
      const pairing = this.bridge.pairingCode;
      this.bridge.broadcast(MSG.PAIRING, (c) => (c.role === ROLE_OPERATOR ? pairing : null));
    }
    if (this.game.version !== this.lastVersion || now - this.lastTimeSent >= 1000) this.broadcast(now);
  }

  private broadcast(now: number): void {
    this.lastVersion = this.game.version;
    this.lastTimeSent = now;
    this.bridge.broadcast(MSG.PUBLIC, (c) => this.game.publicFor(c.role, now));
    for (const c of this.bridge.clients(ROLE_DECODER)) this.sendSecret(c, false);
  }

  /** 秘密は内容が変わったときだけ送る（force は接続直後の再送）。 */
  private sendSecret(c: BridgeClient, force: boolean): void {
    if (c.role !== ROLE_DECODER) return; // 念のため: Decoder 以外には絶対に送らない
    const secret = this.game.secretFor();
    const key = JSON.stringify(secret);
    if (!force && this.lastSecretKey.get(c.connectionId) === key) return;
    this.lastSecretKey.set(c.connectionId, key);
    this.bridge.send(c, MSG.SECRET, secret ?? { role: "decoder", puzzleId: null });
  }

  private syncRoles(): void {
    const now = this.clock();
    this.game.setRoles(
      { operator: this.bridge.clients(ROLE_OPERATOR).length > 0, decoder: this.bridge.clients(ROLE_DECODER).length > 0 },
      now,
    );
    this.broadcast(now);
  }

  private onReady(c: BridgeClient): void {
    this.lastSecretKey.delete(c.connectionId);
    this.syncRoles();
    // 再接続時は役割別の最新 snapshot を送る（命令の再送はしない）。
    this.bridge.send(c, MSG.PUBLIC, this.game.publicFor(c.role, this.clock()));
    if (c.role === ROLE_DECODER) this.sendSecret(c, true);
    if (c.role === ROLE_OPERATOR) this.bridge.send(c, MSG.PAIRING, this.bridge.pairingCode);
  }

  private onMessage(c: BridgeClient, e: Envelope): void {
    const now = this.clock();
    if (e.type === MSG.ACTION) {
      const p = parseAction(e.payload);
      const commandId = isStr(e.payload.commandId) ? e.payload.commandId : "unknown";
      const prev = this.ledger.previous(`${c.role}:${commandId}`);
      let result: ResultPayload;
      if (prev) {
        result = prev; // 同じ commandId は二度実行しない
      } else if (!p) {
        result = { commandId, accepted: false, consequence: null, reason: "SCHEMA", reasonText: REJECT_REASONS.SCHEMA, revision: -1 };
      } else {
        result = this.ledger.record(`${c.role}:${commandId}`, this.game.action(c.role, p, now));
      }
      this.bridge.send(c, MSG.RESULT, result);
      this.broadcast(now);
      return;
    }
    if (e.type === MSG.CONTROL && c.role === ROLE_OPERATOR) {
      const p = parseControl(e.payload);
      const out = p ? this.game.control(p, now) : { ok: false, message: "形式が不正です" };
      this.bridge.send(c, NOTICE, out);
      this.broadcast(now);
    }
  }
}

// Projection Director サーバー: BridgeServer と ProjectionDirector を結ぶ。状態の変化を全員に配信する。
import { readFileSync, writeFileSync, mkdirSync, renameSync } from "node:fs";
import { dirname } from "node:path";
import { BridgeServer, CommandLedger, type BridgeClient } from "@sabera-hmi/communication/server";
import type { Envelope, JsonObject } from "@sabera-hmi/communication";
import { ProjectionDirector, isValidPreset, type DirectorOptions, type Preset } from "./director.ts";
import {
  ACTIONS,
  APP_ID,
  MSG,
  REJECT_REASONS,
  ROLE_CONSOLE,
  ROLE_DIRECTOR,
  ROLE_PROJECTOR,
  type ActionPayload,
  type AdjustPayload,
  type ResultPayload,
} from "./protocol.ts";

export interface ProjectionServerOptions {
  port: number;
  staticDir?: string;
  /** プリセットの保存先 JSON（省略時は保存しない）。 */
  presetFile?: string;
  director?: DirectorOptions;
  clock?: () => number;
  log?: (line: string) => void;
  /** テスト用: 実時間ループを回さない */
  manualTick?: boolean;
}

const isStr = (v: unknown): v is string => typeof v === "string" && v.length > 0 && v.length <= 128;
const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);

export function parseAdjust(p: JsonObject): AdjustPayload | null {
  if (!isStr(p.commandId) || !isInt(p.cornerIndex) || !isInt(p.dxPx) || !isInt(p.dyPx)) return null;
  if (p.expectedRevision !== undefined && !isInt(p.expectedRevision)) return null;
  return {
    commandId: p.commandId, cornerIndex: p.cornerIndex, dxPx: p.dxPx, dyPx: p.dyPx,
    ...(p.expectedRevision !== undefined ? { expectedRevision: p.expectedRevision as number } : {}),
  };
}

export function parseAction(p: JsonObject): ActionPayload | null {
  if (!isStr(p.commandId) || typeof p.action !== "string" || !(ACTIONS as readonly string[]).includes(p.action)) return null;
  if (p.expectedRevision !== undefined && !isInt(p.expectedRevision)) return null;
  for (const k of ["name", "presetId", "scene", "stepMode", "key"] as const) {
    if (p[k] !== undefined && (typeof p[k] !== "string" || (p[k] as string).length > 64)) return null;
  }
  for (const k of ["cornerIndex", "width", "height"] as const) if (p[k] !== undefined && !isInt(p[k])) return null;
  if (p.value !== undefined && typeof p.value !== "number") return null;
  if (p.on !== undefined && typeof p.on !== "boolean") return null;
  return p as unknown as ActionPayload;
}

export function loadPresets(file: string): Preset[] {
  try {
    const data = JSON.parse(readFileSync(file, "utf8")) as unknown;
    return Array.isArray(data) ? data.filter(isValidPreset) : [];
  } catch {
    return [];
  }
}

function savePresets(file: string, presets: Preset[]): void {
  mkdirSync(dirname(file), { recursive: true });
  // 途中で落ちても壊れたファイルを残さないよう、一時ファイルに書いてから置き換える
  const tmp = `${file}.tmp`;
  writeFileSync(tmp, JSON.stringify(presets, null, 2), "utf8");
  renameSync(tmp, file);
}

export class ProjectionServer {
  readonly director: ProjectionDirector;
  readonly bridge: BridgeServer;
  private readonly ledger = new CommandLedger<ResultPayload>();
  private readonly clock: () => number;
  private loop?: NodeJS.Timeout;
  private lastVersion = -1;
  private lastPairingPush = -Infinity;

  constructor(private readonly opts: ProjectionServerOptions) {
    this.clock = opts.clock ?? (() => performance.now());
    const file = opts.presetFile;
    this.director = new ProjectionDirector({
      ...opts.director,
      presets: opts.director?.presets ?? (file ? loadPresets(file) : []),
      onPresetsChanged: (p) => {
        if (file) {
          try {
            savePresets(file, p);
          } catch (e) {
            opts.log?.(`プリセットを保存できませんでした: ${String(e)}`);
          }
        }
        opts.director?.onPresetsChanged?.(p);
      },
    });
    this.bridge = new BridgeServer({
      appId: APP_ID,
      serverName: "Projection Director",
      port: opts.port,
      pairingRoles: [ROLE_DIRECTOR],
      consoleRoles: [ROLE_CONSOLE, ROLE_PROJECTOR],
      exclusiveRoles: [ROLE_DIRECTOR],
      heartbeatMs: 1000,
      staleMs: 3000,
      // ブラウザは背景タブでタイマーが間引かれるため緩くする
      roleTiming: {
        [ROLE_CONSOLE]: { heartbeatMs: 1000, staleMs: 8000 },
        [ROLE_PROJECTOR]: { heartbeatMs: 1000, staleMs: 8000 },
      },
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

  /** 変化があれば配信する。ペアリングコードは操作パネルにだけ 1 秒ごとに送る。 */
  pump(): void {
    const now = this.clock();
    if (now - this.lastPairingPush >= 1000) {
      this.lastPairingPush = now;
      const pairing = this.bridge.pairingCode;
      this.bridge.broadcast(MSG.PAIRING, (c) => (c.role === ROLE_CONSOLE ? pairing : null));
    }
    if (this.director.version !== this.lastVersion) this.broadcast();
  }

  private broadcast(): void {
    this.lastVersion = this.director.version;
    const s = this.director.state();
    this.bridge.broadcast(MSG.STATE, () => s as unknown as JsonObject);
  }

  private syncRoles(): void {
    this.director.setDirectorConnected(this.bridge.clients(ROLE_DIRECTOR).length > 0);
    this.broadcast();
  }

  private onReady(c: BridgeClient): void {
    this.syncRoles();
    // 再接続時は最新の状態を送る（命令の再送はしない）
    this.bridge.send(c, MSG.STATE, this.director.state() as unknown as JsonObject);
    if (c.role === ROLE_CONSOLE) this.bridge.send(c, MSG.PAIRING, this.bridge.pairingCode);
  }

  private onMessage(c: BridgeClient, e: Envelope): void {
    if (e.type !== MSG.ADJUST && e.type !== MSG.ACTION) return;
    const now = this.clock();
    const commandId = isStr(e.payload.commandId) ? e.payload.commandId : "unknown";
    const key = `${c.role}:${commandId}`;
    const prev = this.ledger.previous(key);
    let result: ResultPayload;
    if (prev) {
      result = prev; // 同じ commandId は二度実行しない
    } else if (c.role === ROLE_PROJECTOR && !(e.type === MSG.ACTION && (e.payload.action === "viewport" || e.payload.action === "blackout"))) {
      // 投影ウィンドウは表示専用（大きさの報告とその場の暗転だけ）
      result = { commandId, accepted: false, reason: "ROLE_DENIED", reasonText: REJECT_REASONS.ROLE_DENIED, revision: this.director.revision };
    } else if (e.type === MSG.ADJUST) {
      const p = parseAdjust(e.payload);
      result = this.ledger.record(key, p ? this.director.adjust(c.role, p, now) : this.schema(commandId));
    } else {
      const p = parseAction(e.payload);
      result = this.ledger.record(key, p ? this.director.action(c.role, p, now, { console: c.role === ROLE_CONSOLE }) : this.schema(commandId));
      if (p?.action === "export" && result.accepted) this.bridge.send(c, MSG.EXPORT, this.director.exportDocument() as JsonObject);
    }
    this.bridge.send(c, MSG.RESULT, result as unknown as JsonObject);
    if (this.director.version !== this.lastVersion) this.broadcast();
  }

  private schema(commandId: string): ResultPayload {
    return { commandId, accepted: false, reason: "SCHEMA", reasonText: REJECT_REASONS.SCHEMA, revision: this.director.revision };
  }
}

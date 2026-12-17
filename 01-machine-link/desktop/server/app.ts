// Machine Link サーバー: BridgeServer と ProductionCell を 60Hz 固定刻みで結ぶ。
import { BridgeServer, CommandLedger, type BridgeClient } from "@sabera-hmi/communication/server";
import type { Envelope, JsonObject } from "@sabera-hmi/communication";
import { ProductionCell, TICK_MS } from "./cell.ts";
import {
  APP_ID,
  EQUIPMENT_IDS,
  REJECT_REASONS,
  ROLE_CONSOLE,
  ROLE_OPERATOR,
  type ArmPayload,
  type CommandPayload,
  type EquipmentId,
  type ResultPayload,
  type TimelineEvent,
} from "./protocol.ts";

export interface MachineLinkServerOptions {
  port: number;
  staticDir?: string;
  watchdogMs?: number;
  /** 操作端末の心拍間隔 ms（SPEC: 100ms） */
  heartbeatMs?: number;
  clock?: () => number;
  log?: (line: string) => void;
  /** テスト用: 実時間ループを回さない */
  manualTick?: boolean;
}

const isEq = (v: unknown): v is EquipmentId => typeof v === "string" && (EQUIPMENT_IDS as readonly string[]).includes(v);
const isStr = (v: unknown): v is string => typeof v === "string" && v.length > 0 && v.length <= 128;
const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);

export function parseArm(p: JsonObject): ArmPayload | null {
  if (!isStr(p.commandId) || !isEq(p.equipmentId) || !isInt(p.expectedRevision)) return null;
  return { commandId: p.commandId, equipmentId: p.equipmentId, expectedRevision: p.expectedRevision };
}

export function parseCommand(p: JsonObject): CommandPayload | null {
  if (!isStr(p.commandId) || !isEq(p.equipmentId)) return null;
  if (p.action !== "start" && p.action !== "stop" && p.action !== "setSpeed" && p.action !== "reset") return null;
  if (p.speedPct !== undefined && !isInt(p.speedPct)) return null;
  if (p.expectedRevision !== undefined && !isInt(p.expectedRevision)) return null;
  return {
    commandId: p.commandId, equipmentId: p.equipmentId, action: p.action,
    ...(p.speedPct !== undefined ? { speedPct: p.speedPct as number } : {}),
    ...(p.expectedRevision !== undefined ? { expectedRevision: p.expectedRevision as number } : {}),
  };
}

export class MachineLinkServer {
  readonly cell: ProductionCell;
  readonly bridge: BridgeServer;
  private readonly ledger = new CommandLedger<ResultPayload>();
  private readonly clock: () => number;
  private loop?: NodeJS.Timeout;
  private lastTickAt = 0;
  private acc = 0;
  private lastConsoleSnap = 0;
  private lastOperatorSnap = 0;
  private lastOperatorRev = "";
  private lastPairingPush = -Infinity;
  private queue: Promise<void> = Promise.resolve();
  private stopEpoch = new Map<EquipmentId, number>();

  private invalidatePending(id: EquipmentId): void {
    this.stopEpoch.set(id, (this.stopEpoch.get(id) ?? 0) + 1);
  }
  private hudMirror: JsonObject | null = null;

  constructor(private readonly opts: MachineLinkServerOptions) {
    this.clock = opts.clock ?? (() => performance.now());
    this.cell = new ProductionCell(opts.watchdogMs ?? 500);
    this.bridge = new BridgeServer({
      appId: APP_ID,
      serverName: "Machine Link Cell",
      port: opts.port,
      pairingRoles: [ROLE_OPERATOR],
      consoleRoles: [ROLE_CONSOLE],
      exclusiveRoles: [ROLE_OPERATOR],
      // 監視画面（ブラウザ）は背景タブでタイマーが間引かれるため緩く、操作端末だけをウォッチドッグ周期で見る。
      heartbeatMs: 1000,
      staleMs: 5000,
      roleTiming: { [ROLE_OPERATOR]: { heartbeatMs: opts.heartbeatMs ?? 100, staleMs: opts.watchdogMs ?? 500 } },
      clock: this.clock,
      ...(opts.staticDir ? { staticDir: opts.staticDir } : {}),
      ...(opts.log ? { log: opts.log } : {}),
    });
    this.cell.onTimeline = (e) => this.pushTimeline(e);
    this.bridge.setHandlers({
      onReady: (c) => this.onReady(c),
      onGone: (c, reason) => {
        // 操作端末の離脱・置き換えでは必ず止める。新しい端末は改めてアームからやり直す。
        if (c.role === ROLE_OPERATOR && (reason === "superseded" || this.bridge.clients(ROLE_OPERATOR).length === 0)) {
          this.cell.operatorGone(this.clock(), reason);
          this.hudMirror = null;
          this.bridge.broadcast("hud.mirror", (x) => x.role === ROLE_CONSOLE ? { open: false, mode: "SIM", texts: [] } : null);
        }
      },
      onInbound: (c) => {
        if (c.role !== ROLE_OPERATOR) return true;
        const now = this.clock();
        if (this.cell.isBlackout(now)) return false; // 通信断の注入: 受け取らなかったことにする
        this.cell.operatorHeard(now);
        return true;
      },
      onMessage: (c, e) => this.onMessage(c, e),
    });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    this.lastTickAt = this.clock();
    if (!this.opts.manualTick) this.loop = setInterval(() => this.pump(), 4);
  }

  async stop(): Promise<void> {
    if (this.loop) clearInterval(this.loop);
    await this.bridge.stop();
  }

  /** 実時間に追いつくまで固定刻みで進め、配信する。 */
  pump(): void {
    const now = this.clock();
    this.acc += now - this.lastTickAt;
    this.lastTickAt = now;
    let steps = 0;
    while (this.acc >= TICK_MS && steps < 30) {
      this.acc -= TICK_MS;
      this.cell.tick(now - this.acc);
      steps++;
    }
    if (steps >= 30) this.acc = 0; // 長い停止の後は追いつきを諦める
    this.broadcastIfDue(now);
  }

  private broadcastIfDue(now: number): void {
    if (now - this.lastPairingPush >= 1000) {
      // ペアリングコードは認証済みの監視画面にだけ見せる。
      this.lastPairingPush = now;
      const pairing = this.bridge.pairingCode;
      this.bridge.broadcast("machine.pairing", (c) => (c.role === ROLE_CONSOLE ? pairing : null));
    }
    if (now - this.lastConsoleSnap >= 50) {
      this.lastConsoleSnap = now;
      const snap = this.cell.snapshot(now);
      this.bridge.broadcast("machine.state", (c) => (c.role === ROLE_CONSOLE ? snap : null));
    }
    const operatorSnap = this.cell.snapshot(now);
    const key = operatorSnap.equipment.map((e) => `${e.revision}:${e.count}`).join("|");
    // 操作端末へは変化時に即時、変化が無くても 250ms ごと（最新受信時刻の表示用）。
    if (key !== this.lastOperatorRev || now - this.lastOperatorSnap >= 250) {
      this.lastOperatorRev = key;
      this.lastOperatorSnap = now;
      const { items: _items, ...lite } = operatorSnap;
      this.bridge.broadcast("machine.state", (c) => (c.role === ROLE_OPERATOR ? lite : null));
    }
  }

  private onReady(c: BridgeClient): void {
    if (c.role === ROLE_CONSOLE) {
      this.bridge.send(c, "machine.timeline", { events: this.cell.timelineSince(0).slice(-300) });
      if (this.hudMirror) this.bridge.send(c, "hud.mirror", this.hudMirror);
      this.bridge.send(c, "machine.pairing", this.bridge.pairingCode);
    }
    this.bridge.send(c, "machine.state", this.cell.snapshot(this.clock()));
  }

  private pushTimeline(e: TimelineEvent): void {
    this.bridge.broadcast("machine.timeline", (c) => (c.role === ROLE_CONSOLE ? { events: [e] } : null));
  }

  private onMessage(c: BridgeClient, e: Envelope): void {
    const p = e.payload;
    if (c.role === ROLE_OPERATOR) {
      switch (e.type) {
        case "machine.arm":
          return this.enqueueCommand(c, e, p.commandId, () => {
            const a = parseArm(p);
            return a ? this.cell.arm(a, this.clock(), e.id) : this.schemaReject(p, "arm");
          });
        case "machine.command":
          return this.enqueueCommand(c, e, p.commandId, () => {
            const cmd = parseCommand(p);
            return cmd ? this.cell.command(cmd, this.clock(), e.id) : this.schemaReject(p, String(p.action ?? "?"));
          });
        case "hud.mirror":
          // グラス表示のミラー（秘密情報を含まないアプリのみ）。PC デモ画面に転送する。
          this.hudMirror = p;
          this.bridge.broadcast("hud.mirror", (x) => (x.role === ROLE_CONSOLE ? p : null));
          return;
      }
      return;
    }
    if (c.role === ROLE_CONSOLE) {
      const now = this.clock();
      switch (e.type) {
        case "machine.fault":
          if (!isEq(p.equipmentId)) return;
          if (p.action === "inject" && (p.faultCode === "JAM" || p.faultCode === "SENSOR_LOSS")) this.cell.injectFault(p.equipmentId, p.faultCode, now);
          if (p.action === "clear") this.cell.clearFaultCause(p.equipmentId, now);
          return;
        case "machine.inject":
          if (p.kind === "commBlackout" && isInt(p.durationMs)) this.cell.injectCommBlackout(Math.min(10_000, Math.max(100, p.durationMs)), now);
          if (p.kind === "processDelay" && isInt(p.ms)) this.cell.setProcessDelay(p.ms, now);
          return;
        case "machine.consoleStop":
          for (const id of EQUIPMENT_IDS) this.invalidatePending(id);
          // PC 側からの全停止（停止方向の操作だけを許す）。
          for (const id of EQUIPMENT_IDS) this.cell.command({ commandId: `console-${e.id}-${id}`, equipmentId: id, action: "stop" }, now, e.id);
          return;
      }
    }
  }

  /** 命令を順番に処理する。処理遅延の注入中は遅らせる。同じ commandId は二度実行しない。 */
  private enqueueCommand(c: BridgeClient, e: Envelope, commandId: unknown, run: () => ResultPayload): void {
    const id = e.payload.equipmentId;
    const epoch = isEq(id) ? this.stopEpoch.get(id) : undefined;
    const stopping = e.type === "machine.command" && e.payload.action === "stop";
    const execute = () => {
      if (!this.bridge.clients(ROLE_OPERATOR).includes(c)) return;
      let result: ResultPayload;
      const prev = isStr(commandId) ? this.ledger.previous(commandId) : undefined;
      if (prev) {
        result = prev; // 重複: 前回の結果を返し、再実行しない
      } else {
        if (isEq(id) && epoch !== this.stopEpoch.get(id)) {
          result = { ...this.schemaReject(e.payload, e.type === "machine.arm" ? "arm" : String(e.payload.action)),
            reason: "INVALID_STATE", reasonText: "停止要求により取り消しました" };
        } else {
          result = run();
          if (stopping && result.accepted && isEq(id)) this.invalidatePending(id);
        }
        if (isStr(commandId)) this.ledger.record(commandId, result);
      }
      this.bridge.send(c, "machine.result", result);
      this.broadcastIfDue(this.clock());
    };
    // 停止は遅延注入や先行命令を待たない。
    if (stopping) return execute();
    this.queue = this.queue.then(async () => {
      if (!this.bridge.clients(ROLE_OPERATOR).includes(c)) return;
      const delay = this.cell.processDelayMs;
      if (delay > 0) await new Promise((r) => setTimeout(r, delay));
      execute();
    });
  }

  private schemaReject(p: JsonObject, action: string): ResultPayload {
    return {
      commandId: isStr(p.commandId) ? p.commandId : "unknown", accepted: false, reason: "SCHEMA",
      reasonText: REJECT_REASONS.SCHEMA, appliedRevision: null, equipmentId: isEq(p.equipmentId) ? p.equipmentId : null, action,
    };
  }
}

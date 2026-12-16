// 仮想生産セル（PC 側の唯一の権威）。I/O を持たない純粋なドメインで、時刻は引数で受け取る。
// これは安全認証された非常停止ではない（SPEC 4章）。実機の機械・車両を操作対象にしない。
import {
  EQUIPMENT_IDS,
  REJECT_REASONS,
  SPEED_PRESETS,
  type ArmPayload,
  type CellItem,
  type CommandPayload,
  type EquipmentId,
  type EquipmentState,
  type FaultCode,
  type MachineSnapshot,
  type RejectReason,
  type ResultPayload,
  type TimelineEvent,
  type TimelineKind,
} from "./protocol.ts";

export const TICK_MS = 1000 / 60;
export const ARM_TTL_MS = 30_000;
export const DEFAULT_WATCHDOG_MS = 500;

const NAMES: Record<EquipmentId, string> = {
  conveyor: "CV-1 搬送コンベア",
  turntable: "RT-2 回転台",
  gate: "IG-3 検査ゲート",
};

/** 各区間を 100% 速度で通過する時間 ms（仮想値）。 */
const STAGE_MS_AT_FULL = [4200, 2600, 2200, 1400];
const MIN_GAP = 0.2;
const REJECT_RATE = 0.08;

function mulberry32(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

interface PendingExecution {
  equipmentId: EquipmentId;
  commandId: string;
  apply: () => string;
}

export class ProductionCell {
  readonly equipment = new Map<EquipmentId, EquipmentState>();
  private items: CellItem[] = [];
  private nextItemId = 1;
  private spawnAccMs = 0;
  private readonly rand: () => number;
  private readonly pending: PendingExecution[] = [];
  private timeline: TimelineEvent[] = [];
  private timelineSeq = 0;
  private operatorConnected = false;
  private lastOperatorHeardMs: number | null = null;
  private passed = 0;
  private rejected = 0;
  commBlackoutUntilMs: number | null = null;
  processDelayMs = 0;
  /** タイムラインに追記されたときに呼ばれる（配信用）。 */
  onTimeline: ((e: TimelineEvent) => void) | null = null;

  constructor(readonly watchdogMs = DEFAULT_WATCHDOG_MS, seed = 1) {
    this.rand = mulberry32(seed);
    for (const id of EQUIPMENT_IDS) {
      this.equipment.set(id, {
        equipmentId: id, name: NAMES[id], mode: "IDLE", speedPct: 50, count: 0,
        faultCode: null, faultActive: false, revision: 1, armExpiresAtServerMs: null, stopReason: null,
      });
    }
  }

  // ---- 命令 ----

  arm(p: ArmPayload, now: number, eventId: string | null = null): ResultPayload {
    this.log(now, "REQUEST", p.equipmentId ?? null, p.commandId, eventId, `arm expectedRevision=${p.expectedRevision}`);
    const eq = this.equipment.get(p.equipmentId);
    if (!eq) return this.reject(now, p, "arm", "UNKNOWN_EQUIPMENT");
    if (eq.faultCode) return this.reject(now, p, "arm", eq.faultActive ? "FAULT_ACTIVE" : "INVALID_STATE");
    if (p.expectedRevision !== eq.revision) return this.reject(now, p, "arm", "REVISION_MISMATCH");
    if (eq.mode !== "IDLE" && eq.mode !== "STOPPED") return this.reject(now, p, "arm", "INVALID_STATE");
    this.mutate(eq, now, () => {
      eq.mode = "ARMED";
      eq.armExpiresAtServerMs = now + ARM_TTL_MS;
      eq.stopReason = null;
    }, "ARMED（30秒以内に開始）");
    return this.accept(now, p, "arm", eq);
  }

  command(p: CommandPayload, now: number, eventId: string | null = null): ResultPayload {
    this.log(now, "REQUEST", p.equipmentId ?? null, p.commandId, eventId, `${p.action}${p.speedPct !== undefined ? ` ${p.speedPct}%` : ""} expectedRevision=${p.expectedRevision ?? "-"}`);
    const eq = this.equipment.get(p.equipmentId);
    if (!eq) return this.reject(now, p, p.action, "UNKNOWN_EQUIPMENT");
    switch (p.action) {
      case "stop": {
        // 停止は常時受け付ける（revision を問わない）。描画や他の処理を待たずに次 tick で適用。
        if (eq.mode === "ARMED" || eq.mode === "RUNNING") {
          this.mutate(eq, now, () => {
            eq.mode = "STOPPED";
            eq.armExpiresAtServerMs = null;
            eq.stopReason = "OPERATOR";
          }, "STOPPED（操作者）");
        }
        return this.accept(now, p, "stop", eq);
      }
      case "start": {
        if (eq.faultCode) return this.reject(now, p, "start", eq.faultActive ? "FAULT_ACTIVE" : "INVALID_STATE");
        if (p.expectedRevision !== eq.revision) return this.reject(now, p, "start", "REVISION_MISMATCH");
        if (eq.mode !== "ARMED") return this.reject(now, p, "start", "NOT_ARMED");
        if (eq.armExpiresAtServerMs === null || now > eq.armExpiresAtServerMs) return this.reject(now, p, "start", "ARM_EXPIRED");
        // 受理と実行を分ける: 次の tick で RUNNING にする（実行確認は state で返る）。
        this.pending.push({
          equipmentId: eq.equipmentId, commandId: p.commandId,
          apply: () => {
            if (eq.mode !== "ARMED" || eq.faultCode) return "実行取りやめ（状態が変化）";
            eq.mode = "RUNNING";
            eq.armExpiresAtServerMs = null;
            eq.revision++;
            return "RUNNING";
          },
        });
        return this.accept(now, p, "start", eq);
      }
      case "setSpeed": {
        const s = p.speedPct;
        if (s === undefined || !(SPEED_PRESETS as readonly number[]).includes(s)) return this.reject(now, p, "setSpeed", "OUT_OF_RANGE");
        if (p.expectedRevision !== undefined && p.expectedRevision !== eq.revision) return this.reject(now, p, "setSpeed", "REVISION_MISMATCH");
        if (eq.mode === "RUNNING") return this.reject(now, p, "setSpeed", "RUNNING_SPEED_LOCKED");
        if (eq.mode === "FAULT") return this.reject(now, p, "setSpeed", "INVALID_STATE");
        this.mutate(eq, now, () => { eq.speedPct = s; }, `速度 ${s}%`);
        return this.accept(now, p, "setSpeed", eq);
      }
      case "reset": {
        if (eq.mode !== "FAULT") return this.reject(now, p, "reset", "INVALID_STATE");
        if (eq.faultActive) return this.reject(now, p, "reset", "FAULT_ACTIVE");
        this.mutate(eq, now, () => {
          eq.mode = "STOPPED";
          eq.faultCode = null;
          eq.stopReason = "RESET";
        }, "リセット完了（再アームが必要）");
        return this.accept(now, p, "reset", eq);
      }
      default:
        return this.reject(now, p as CommandPayload, String((p as CommandPayload).action), "SCHEMA");
    }
  }

  // ---- 障害注入（PC から） ----

  injectFault(id: EquipmentId, code: Extract<FaultCode, "JAM" | "SENSOR_LOSS">, now: number): void {
    const eq = this.equipment.get(id);
    if (!eq) return;
    this.mutate(eq, now, () => {
      eq.mode = "FAULT";
      eq.faultCode = code;
      eq.faultActive = true;
      eq.armExpiresAtServerMs = null;
    }, `FAULT ${code}（シミュレーター注入）`, "FAULT");
  }

  /** 原因を取り除く。FAULT 状態はリセットされるまで残る（勝手に再始動しない）。 */
  clearFaultCause(id: EquipmentId, now: number): void {
    const eq = this.equipment.get(id);
    if (!eq || !eq.faultActive) return;
    this.mutate(eq, now, () => { eq.faultActive = false; }, `${eq.faultCode} の原因を解消（リセット待ち）`, "FAULT");
  }

  injectCommBlackout(durationMs: number, now: number): void {
    this.commBlackoutUntilMs = now + durationMs;
    this.log(now, "FAULT", null, null, null, `通信断を注入（${durationMs}ms）`);
  }

  setProcessDelay(ms: number, now: number): void {
    this.processDelayMs = Math.max(0, Math.min(5000, Math.round(ms)));
    this.log(now, "FAULT", null, null, null, `命令処理遅延 ${this.processDelayMs}ms を注入`);
  }

  isBlackout(now: number): boolean {
    return this.commBlackoutUntilMs !== null && now < this.commBlackoutUntilMs;
  }

  // ---- 操作者リンクとウォッチドッグ ----

  operatorHeard(now: number): void {
    if (this.isBlackout(now)) return;
    this.lastOperatorHeardMs = now;
    if (!this.operatorConnected) {
      this.operatorConnected = true;
      this.log(now, "LINK", null, null, null, "操作端末が接続");
    }
  }

  operatorGone(now: number, reason: string): void {
    this.operatorConnected = false;
    this.log(now, "LINK", null, null, null, `操作端末が離脱（${reason}）`);
    this.tripWatchdog(now, `操作端末の離脱（${reason}）`);
  }

  // ---- 時間発展 ----

  /** 固定刻み 1 tick 進める。 */
  tick(now: number): void {
    for (const p of this.pending.splice(0)) {
      const eq = this.equipment.get(p.equipmentId)!;
      const detail = p.apply();
      this.log(now, "EXECUTED", eq.equipmentId, p.commandId, null, detail);
      if (detail === "RUNNING") this.log(now, "STATE", eq.equipmentId, null, null, `RUNNING rev=${eq.revision}`);
    }
    for (const eq of this.equipment.values()) {
      if (eq.mode === "ARMED" && eq.armExpiresAtServerMs !== null && now > eq.armExpiresAtServerMs) {
        this.mutate(eq, now, () => {
          eq.mode = "STOPPED";
          eq.armExpiresAtServerMs = null;
          eq.stopReason = "ARM_EXPIRED";
        }, "アーム期限切れ");
      }
    }
    if (this.lastOperatorHeardMs !== null && now - this.lastOperatorHeardMs > this.watchdogMs) {
      this.tripWatchdog(now, `無通信 ${Math.round(now - this.lastOperatorHeardMs)}ms`);
    }
    this.advanceItems(TICK_MS);
  }

  snapshot(now: number): MachineSnapshot {
    return {
      serverTimeMs: Math.round(now),
      equipment: [...this.equipment.values()].map((e) => ({ ...e })),
      items: this.items.map((i) => ({ ...i })),
      operatorConnected: this.operatorConnected,
      operatorSilenceMs: this.lastOperatorHeardMs === null ? null : Math.round(now - this.lastOperatorHeardMs),
      watchdogMs: this.watchdogMs,
      injections: { commBlackoutUntilMs: this.isBlackout(now) ? Math.round(this.commBlackoutUntilMs!) : null, processDelayMs: this.processDelayMs },
      stats: { passed: this.passed, rejected: this.rejected },
    };
  }

  timelineSince(seq: number): TimelineEvent[] {
    return this.timeline.filter((e) => e.seq > seq);
  }

  // ---- 内部 ----

  private tripWatchdog(now: number, why: string): void {
    let tripped = false;
    for (const eq of this.equipment.values()) {
      if (eq.mode === "RUNNING" || eq.mode === "ARMED") {
        tripped = true;
        this.mutate(eq, now, () => {
          eq.mode = "STOPPED";
          eq.armExpiresAtServerMs = null;
          eq.stopReason = "WATCHDOG";
        }, `ウォッチドッグ停止: ${why}`, "WATCHDOG");
      }
    }
    if (tripped) this.lastOperatorHeardMs = null;
  }

  private mutate(eq: EquipmentState, now: number, fn: () => void, detail: string, kind: TimelineKind = "STATE"): void {
    fn();
    eq.revision++;
    this.log(now, kind, eq.equipmentId, null, null, `${detail} rev=${eq.revision}`);
  }

  private accept(now: number, p: { commandId: string }, action: string, eq: EquipmentState): ResultPayload {
    this.log(now, "ACCEPTED", eq.equipmentId, p.commandId, null, action);
    return { commandId: p.commandId, accepted: true, reason: null, reasonText: null, appliedRevision: eq.revision, equipmentId: eq.equipmentId, action };
  }

  private reject(now: number, p: { commandId: string; equipmentId?: EquipmentId }, action: string, reason: RejectReason): ResultPayload {
    const eqId = p.equipmentId && this.equipment.has(p.equipmentId) ? p.equipmentId : null;
    this.log(now, "REJECTED", eqId, p.commandId, null, `${action}: ${reason}`);
    return { commandId: p.commandId, accepted: false, reason, reasonText: REJECT_REASONS[reason], appliedRevision: eqId ? this.equipment.get(eqId)!.revision : null, equipmentId: eqId, action };
  }

  private log(now: number, kind: TimelineKind, equipmentId: EquipmentId | null, commandId: string | null, eventId: string | null, detail: string): void {
    const e: TimelineEvent = { seq: ++this.timelineSeq, atServerMs: Math.round(now), kind, equipmentId, commandId, eventId, detail };
    this.timeline.push(e);
    if (this.timeline.length > 2000) this.timeline = this.timeline.slice(-1500);
    this.onTimeline?.(e);
  }

  private running(stage: number): boolean {
    const id = EQUIPMENT_IDS[stage];
    if (id === undefined) return true; // 排出区間は常に流れる
    return this.equipment.get(id)!.mode === "RUNNING";
  }

  private stageSpeed(stage: number): number {
    const id = EQUIPMENT_IDS[stage];
    const pct = id === undefined ? 100 : this.equipment.get(id)!.speedPct;
    return pct / 100 / STAGE_MS_AT_FULL[stage]!;
  }

  private advanceItems(dtMs: number): void {
    const conveyor = this.equipment.get("conveyor")!;
    if (conveyor.mode === "RUNNING" && conveyor.speedPct > 0) {
      this.spawnAccMs += dtMs * (conveyor.speedPct / 100);
      const firstOnBelt = this.items.filter((i) => i.stage === 0).reduce((m, i) => Math.min(m, i.progress), 1);
      if (this.spawnAccMs >= 1500 && firstOnBelt > MIN_GAP && this.items.length < 24) {
        this.spawnAccMs = 0;
        this.items.push({ id: this.nextItemId++, stage: 0, progress: 0, verdict: null });
      }
    }
    // 先頭（下流）から処理して、詰まりと間隔を表現する。
    const ordered = [...this.items].sort((a, b) => b.stage - a.stage || b.progress - a.progress);
    const removed = new Set<number>();
    for (const it of ordered) {
      if (!this.running(it.stage)) continue;
      const ahead = ordered.find((o) => o !== it && o.stage === it.stage && o.progress > it.progress && !removed.has(o.id));
      let next = it.progress + this.stageSpeed(it.stage) * dtMs;
      if (ahead) next = Math.min(next, ahead.progress - MIN_GAP);
      if (next >= 1) {
        const nextStage = it.stage + 1;
        const occupiedEntry = this.items.some((o) => o.stage === nextStage && o.progress < MIN_GAP && !removed.has(o.id));
        if (it.stage < 3 && occupiedEntry) {
          it.progress = 1;
          continue;
        }
        const id = EQUIPMENT_IDS[it.stage];
        if (id) this.equipment.get(id)!.count++;
        if (it.stage === 2) {
          it.verdict = this.rand() < REJECT_RATE ? "reject" : "pass";
          if (it.verdict === "pass") this.passed++; else this.rejected++;
        }
        if (it.stage === 3) {
          removed.add(it.id);
          continue;
        }
        it.stage = nextStage;
        it.progress = 0;
      } else {
        it.progress = Math.max(it.progress, next);
      }
    }
    if (removed.size) this.items = this.items.filter((i) => !removed.has(i.id));
  }
}

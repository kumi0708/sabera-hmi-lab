// Machine Link のアプリ固有メッセージ（SPEC.md 5章）。Android 側は MachineProtocol.kt。
// 共通エンベロープは shared/communication（docs/architecture/PROTOCOL.md）。

export const APP_ID = "machinelink";
export const ROLE_OPERATOR = "operator"; // Android（グラス + スマホ）
export const ROLE_CONSOLE = "console"; // PC ブラウザ（監視・障害注入）

export const EQUIPMENT_IDS = ["conveyor", "turntable", "gate"] as const;
export type EquipmentId = (typeof EQUIPMENT_IDS)[number];

export const MODES = ["IDLE", "ARMED", "RUNNING", "STOPPED", "FAULT"] as const;
export type Mode = (typeof MODES)[number];

export const FAULT_CODES = ["JAM", "SENSOR_LOSS", "COMM_LOSS", "PROCESS_DELAY", "WATCHDOG"] as const;
export type FaultCode = (typeof FAULT_CODES)[number];

export const SPEED_PRESETS = [0, 25, 50, 75, 100] as const;

export const ACTIONS = ["start", "stop", "setSpeed", "reset"] as const;
export type Action = (typeof ACTIONS)[number];

/** 拒否理由（Android の HUD とスマホに日本語で出す）。 */
export const REJECT_REASONS = {
  REVISION_MISMATCH: "状態が更新されています。最新の状態で再操作してください",
  NOT_ARMED: "アームされていません",
  ARM_EXPIRED: "アームの期限（30秒）が切れました",
  INVALID_STATE: "この状態では実行できません",
  FAULT_ACTIVE: "異常が解消されていません",
  RUNNING_SPEED_LOCKED: "運転中は速度を変更できません。停止してから設定してください",
  OUT_OF_RANGE: "値が範囲外です",
  UNKNOWN_EQUIPMENT: "設備が見つかりません",
  SCHEMA: "形式が不正です",
  COMM_BLACKOUT: "通信断の注入中です",
} as const;
export type RejectReason = keyof typeof REJECT_REASONS;

export interface EquipmentState {
  equipmentId: EquipmentId;
  name: string;
  mode: Mode;
  speedPct: number;
  count: number;
  faultCode: FaultCode | null;
  /** 障害の原因が残っているか（解消されてもリセットするまで FAULT のまま）。 */
  faultActive: boolean;
  revision: number;
  /** アーム期限（サーバー単調時刻）。アーム中のみ。 */
  armExpiresAtServerMs: number | null;
  /** 停止した理由（WATCHDOG など）。 */
  stopReason: string | null;
}

export interface CellItem {
  id: number;
  /** 0: コンベア, 1: 回転台, 2: 検査ゲート, 3: 排出 */
  stage: number;
  /** 区間内の進み 0..1 */
  progress: number;
  /** 検査結果（ゲート通過後のみ） */
  verdict: "pass" | "reject" | null;
}

export interface MachineSnapshot {
  serverTimeMs: number;
  equipment: EquipmentState[];
  items: CellItem[];
  operatorConnected: boolean;
  /** 最後に operator から受信してからの経過 ms。 */
  operatorSilenceMs: number | null;
  watchdogMs: number;
  injections: { commBlackoutUntilMs: number | null; processDelayMs: number };
  stats: { passed: number; rejected: number };
}

export interface ArmPayload {
  commandId: string;
  equipmentId: EquipmentId;
  expectedRevision: number;
}

export interface CommandPayload {
  commandId: string;
  equipmentId: EquipmentId;
  action: Action;
  speedPct?: number;
  expectedRevision?: number;
}

export interface ResultPayload {
  commandId: string;
  accepted: boolean;
  reason: RejectReason | null;
  reasonText: string | null;
  appliedRevision: number | null;
  equipmentId: EquipmentId | null;
  action: string;
}

export type TimelineKind = "REQUEST" | "ACCEPTED" | "REJECTED" | "EXECUTED" | "STATE" | "FAULT" | "WATCHDOG" | "LINK";

export interface TimelineEvent {
  seq: number;
  atServerMs: number;
  kind: TimelineKind;
  equipmentId: EquipmentId | null;
  commandId: string | null;
  eventId: string | null;
  detail: string;
}

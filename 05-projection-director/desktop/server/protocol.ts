// Projection Director のアプリ固有メッセージ（SPEC.md 5章）。
// Android 側（ProjectionProtocol.kt）と値を合わせる。変えるときは両方を同時に変え、契約テストを更新する。
// 型と定数だけを置き、ブラウザ（操作パネル・投影ウィンドウ）からも読み込めるようにする。

export const APP_ID = "projectiondirector";
/** スマホ（Android）。ペアリングで接続する。同時に 1 台。 */
export const ROLE_DIRECTOR = "director";
/** PC の操作パネル（ブラウザ）。コンソールトークンで接続する。 */
export const ROLE_CONSOLE = "console";
/** 投影ウィンドウ（ブラウザ）。表示専用。コンソールトークンで接続する。 */
export const ROLE_PROJECTOR = "projector";

export const MSG = {
  STATE: "projection.state",
  ADJUST: "projection.adjust",
  ACTION: "projection.action",
  RESULT: "projection.result",
  /** 操作パネルにだけ送るペアリングコード。 */
  PAIRING: "projection.pairing",
  /** 操作パネルの JSON 書き出し要求への応答。 */
  EXPORT: "projection.export",
} as const;

export const DEFAULT_PORT = 8703;

/** 頂点の順番: 左上・右上・右下・左下（投影する映像の四隅に対応）。 */
export const CORNER_LABELS = ["左上", "右上", "右下", "左下"] as const;

export const SCENES = ["grid", "bars", "visual", "physics"] as const;
export type Scene = (typeof SCENES)[number];
export const SCENE_LABELS: Record<Scene, string> = { grid: "テスト格子", bars: "色バー", visual: "映像", physics: "物理演算" };

export type StepMode = "coarse" | "fine";

/** 出力解像度の候補（操作パネルで選ぶ）。 */
export const RESOLUTIONS = [
  { width: 1280, height: 720 },
  { width: 1280, height: 800 },
  { width: 1920, height: 1080 },
  { width: 1920, height: 1200 },
  { width: 3840, height: 2160 },
] as const;

/** 映像パラメータ。範囲は PC が検証する。 */
export interface Params {
  /** 物理演算シーンの粒子数。 */
  particles: number;
  /** 重力 m/s²（下向きが正）。 */
  gravity: number;
  /** 色相 0..359。 */
  hue: number;
  /** 明るさ 0..1。既定は低め（SPEC: 映像は既定で低輝度）。 */
  brightness: number;
}

export const PARAM_RANGES: Record<keyof Params, { min: number; max: number; step: number; label: string; unit: string }> = {
  particles: { min: 0, max: 2000, step: 50, label: "粒子量", unit: "個" },
  gravity: { min: -5, max: 20, step: 0.5, label: "重力", unit: "m/s²" },
  hue: { min: 0, max: 359, step: 1, label: "色相", unit: "°" },
  // 明るさの上限を設け、全面白の強い発光を避ける
  brightness: { min: 0, max: 0.8, step: 0.05, label: "明るさ", unit: "" },
};

export const DEFAULT_PARAMS: Params = { particles: 600, gravity: 9.8, hue: 190, brightness: 0.35 };

export interface PointPx {
  x: number;
  y: number;
}

export interface PresetSummary {
  id: string;
  name: string;
  width: number;
  height: number;
  scene: Scene;
  /** 保存時刻（PC の壁時計、表示用）。 */
  savedAt: string;
}

export interface HistoryEntry {
  label: string;
  source: string;
}

export interface ProjectionState {
  revision: number;
  outputWidth: number;
  outputHeight: number;
  /** 出力画素の座標（整数）。並びは左上・右上・右下・左下。 */
  corners: PointPx[];
  /** 正規化座標 0..1（outputWidth/Height で割った値）。 */
  cornersNorm: PointPx[];
  /** 単位正方形→正規化出力座標の射影変換（行優先 3×3）。投影ウィンドウはこの逆写像で描く。 */
  matrix: number[];
  selectedCorner: number;
  stepMode: StepMode;
  /** 現在の増分 px（粗/細と出力解像度で決まる）。 */
  stepPx: number;
  coarsePx: number;
  finePx: number;
  /** EDIT: 調整できる / LOCK: 編集ロック中。 */
  mode: "EDIT" | "LOCK";
  locked: boolean;
  blackout: boolean;
  scene: Scene;
  params: Params;
  canUndo: boolean;
  canRedo: boolean;
  /** 新しい順の直近の変更（最大 10 件）。 */
  history: HistoryEntry[];
  historySize: number;
  presets: PresetSummary[];
  directorConnected: boolean;
  /** 投影ウィンドウが報告した実際の表示サイズ（無ければ null）。 */
  projectorViewport: { width: number; height: number } | null;
  /** 直近の拒否（操作パネルの表示用）。 */
  lastReject: { reason: RejectReason; text: string; source: string } | null;
}

export interface AdjustPayload {
  commandId: string;
  cornerIndex: number;
  dxPx: number;
  dyPx: number;
  expectedRevision?: number;
}

export const ACTIONS = [
  "undo", "redo", "save", "load", "deletePreset", "blackout", "lock",
  "select", "step", "scene", "param", "resetCorners", "resolution", "viewport", "export", "import",
] as const;
export type ActionName = (typeof ACTIONS)[number];

export interface ActionPayload {
  commandId: string;
  action: ActionName;
  expectedRevision?: number;
  /** select: 頂点番号 */
  cornerIndex?: number;
  /** step: coarse/fine */
  stepMode?: StepMode;
  scene?: Scene;
  /** param: 対象と値 */
  key?: keyof Params;
  value?: number;
  /** blackout / lock: 指定しなければ切り替え */
  on?: boolean;
  /** save: 名前 / load・deletePreset: id */
  name?: string;
  presetId?: string;
  /** resolution / viewport */
  width?: number;
  height?: number;
  /** import: 書き出した JSON の中身 */
  data?: unknown;
}

export const REJECT_REASONS = {
  INVALID_SHAPE: "四角形が不正です（交差・凹み・小さすぎる・範囲外）。直前の形を保ちます",
  REVISION_MISMATCH: "状態が更新されています。最新の状態で操作してください",
  LOCKED: "編集ロック中です",
  NOTHING_TO_UNDO: "取り消せる変更がありません",
  NOTHING_TO_REDO: "やり直せる変更がありません",
  RESOLUTION_MISMATCH: "解像度が違うプリセットは適用できません",
  NOT_FOUND: "プリセットが見つかりません",
  OUT_OF_RANGE: "値が範囲外です",
  ROLE_DENIED: "この役割では実行できない操作です",
  SCHEMA: "形式が不正です",
} as const;
export type RejectReason = keyof typeof REJECT_REASONS;

export interface ResultPayload {
  commandId: string;
  accepted: boolean;
  reason: RejectReason | null;
  reasonText: string | null;
  revision: number;
  /** adjust の結果として実際に適用された移動量（範囲で丸めた後）。 */
  appliedDx?: number;
  appliedDy?: number;
}

/** 粗調整の増分（1920 幅で 8px を基準に解像度へ比例、最低 1）。細調整は常に 1px。 */
export function coarseStep(width: number): number {
  return Math.max(1, Math.round((8 * width) / 1920));
}

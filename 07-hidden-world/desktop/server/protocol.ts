// Hidden World のアプリ固有メッセージ（SPEC.md 5章）。Android 側は HiddenProtocol.kt。
// 共通エンベロープは shared/communication（docs/architecture/PROTOCOL.md）。
//
// 情報分離（HW-03）の約束:
// - Operator（PC ブラウザ）へは game.public だけを送る。解答・危険区画・帯域などの秘密は送らない。
// - Decoder（Android）へは game.public（操作盤の詳細 publicObjects を除いたもの）と game.secret を送る。
// - 問題の seed はプレイ中は誰にも送らない（seed と生成コードから解答を再現できるため）。結果画面でだけ公開する。
// このファイルは型と定数だけを持つ。ブラウザの Operator 画面が import しても秘密は含まれない。

export const APP_ID = "hiddenworld";
export const ROLE_OPERATOR = "operator"; // PC ブラウザ（探索担当）
export const ROLE_DECODER = "decoder"; // Android + グラス（解析担当）

export const MSG = {
  PUBLIC: "game.public",
  SECRET: "game.secret",
  ACTION: "game.action",
  RESULT: "game.result",
  /** Operator のロビー操作（開始・再挑戦・難易度など）。 */
  CONTROL: "game.control",
  /** PC 画面にだけ出すペアリングコード。 */
  PAIRING: "game.pairing",
} as const;

export const PHASES = ["LOBBY", "TUTORIAL", "STAGE", "STAGE_CLEAR", "RESULT"] as const;
export type Phase = (typeof PHASES)[number];

export const DIFFICULTIES = ["easy", "normal", "hard"] as const;
export type Difficulty = (typeof DIFFICULTIES)[number];

export const PUZZLE_KINDS = ["wiring", "route", "frequency"] as const;
export type PuzzleKind = (typeof PUZZLE_KINDS)[number];

/** 記号（全角）。口頭で伝えやすいよう読みを持たせる。グラスでの表示可否は実機で未確認。 */
export const SYMBOLS = [
  { glyph: "○", name: "まる" },
  { glyph: "△", name: "さんかく" },
  { glyph: "□", name: "しかく" },
  { glyph: "◇", name: "ひしがた" },
  { glyph: "☆", name: "ほし" },
  { glyph: "＋", name: "じゅうじ" },
  { glyph: "×", name: "ばつ" },
  { glyph: "＝", name: "にほんせん" },
] as const;
export type SymbolGlyph = (typeof SYMBOLS)[number]["glyph"];

export const LAMP_ON = "●";
export const LAMP_OFF = "○";

export interface DifficultyRule {
  /** 制限時間（秒）。 */
  timeLimitSec: number;
  /** 配線の端子数。 */
  wiringTerminals: number;
  /** 配線表の行数（正解 1 + 偽物）。 */
  wiringEntries: number;
  /** ルートの格子（列 × 行）。 */
  routeSize: number;
  /** 最短経路以外の区画が危険になる確率。 */
  hazardRate: number;
  /** 周波数表の行数（正解 1 + 偽物）。 */
  frequencyEntries: number;
  /** 帯域の幅（下限〜上限を含む値の数）。 */
  bandWidth: number;
  /** ゲーム全体で使えるヒントの数。 */
  hints: number;
}

export const DIFFICULTY_RULES: Record<Difficulty, DifficultyRule> = {
  easy: { timeLimitSec: 600, wiringTerminals: 4, wiringEntries: 4, routeSize: 4, hazardRate: 0.35, frequencyEntries: 6, bandWidth: 5, hints: 3 },
  normal: { timeLimitSec: 480, wiringTerminals: 4, wiringEntries: 6, routeSize: 5, hazardRate: 0.45, frequencyEntries: 9, bandWidth: 3, hints: 2 },
  hard: { timeLimitSec: 360, wiringTerminals: 5, wiringEntries: 8, routeSize: 6, hazardRate: 0.5, frequencyEntries: 12, bandWidth: 2, hints: 1 },
};

/** 1 ページに載せる行数（グラスの中央領域に収まる数）。 */
export const ENTRIES_PER_PAGE = { wiring: 2, frequency: 3 } as const;

/** 誤操作の減算秒（SPEC: 10 秒、調整可）。 */
export const DEFAULT_PENALTY_SEC = 10;
/** ステージ達成の演出時間。 */
export const STAGE_CLEAR_MS = 3500;
/** 両者がそろってから再開するまでの秒読み。 */
export const RESUME_COUNTDOWN_MS = 3000;

export const SCORE = { stage: 1000, perSecondLeft: 10, mistake: 100, hint: 200 } as const;

// ---------------- 公開情報（Operator の操作盤） ----------------

export interface WiringPublic {
  kind: "wiring";
  /** 盤の識別番号（例: B-3）。Decoder の表を引く鍵。 */
  panelId: string;
  terminals: { index: number; glyph: SymbolGlyph; name: string; connectedOrder: number | null }[];
  connected: number;
  total: number;
}

export interface RoutePublic {
  kind: "route";
  size: number;
  /** "A1" 形式（列 A.. 行 1..）。 */
  position: string;
  start: string;
  exit: string;
  /** 踏んで判明した危険区画。 */
  revealedHazards: string[];
  visited: string[];
}

export interface FrequencyPublic {
  kind: "frequency";
  /** 信号ランプ 4 つの点灯（true=点灯）。 */
  lamps: boolean[];
  value: number;
  min: number;
  max: number;
}

export type PuzzlePublic = WiringPublic | RoutePublic | FrequencyPublic;

/** Decoder にも見せてよい進み具合（操作盤の詳細は含めない）。 */
export interface PuzzleProgress {
  kind: PuzzleKind;
  /** 例: "2/4 接続"、"移動 5 回"、"未固定"。 */
  text: string;
}

export interface MarkEvent {
  /** Decoder が送った合図。target は "C4"・記号・空文字（合図のみ）など。 */
  target: string;
  label: string;
  serverMs: number;
  seq: number;
}

export interface LastEvent {
  kind: "correct" | "mistake" | "hint" | "stage_clear" | "escaped" | "timeout" | "paused" | "resumed" | "mark" | "info";
  text: string;
  serverMs: number;
  seq: number;
}

export interface PublicState {
  phase: Phase;
  /** 0: チュートリアル、1..3: 本編。 */
  stage: number;
  stageCount: number;
  kind: PuzzleKind | null;
  puzzleId: string | null;
  revision: number;
  remainingMs: number;
  timeLimitMs: number;
  paused: boolean;
  pauseReason: string | null;
  /** 再開までの残り（秒読み中のみ）。 */
  resumeInMs: number | null;
  difficulty: Difficulty;
  tutorial: boolean;
  score: number;
  mistakes: number;
  hintsUsed: number;
  hintsLeft: number;
  roles: { operator: boolean; decoder: boolean };
  /** Decoder が見ているページ（Operator に「何ページ目を見ているか」を伝える）。 */
  decoderPage: { page: number; pageCount: number } | null;
  /** Operator だけに入る。Decoder 宛てでは null。 */
  publicObjects: PuzzlePublic | null;
  progress: PuzzleProgress | null;
  mark: MarkEvent | null;
  lastEvent: LastEvent | null;
  result: GameResult | null;
  serverMs: number;
}

export interface GameResult {
  outcome: "escaped" | "timeout" | "aborted";
  stagesCleared: number;
  remainingMs: number;
  mistakes: number;
  hintsUsed: number;
  score: number;
  rank: "S" | "A" | "B" | "C" | "-";
  /** 結果画面でだけ公開する。同じ seed で再挑戦できる。 */
  seed: number;
  difficulty: Difficulty;
  durationMs: number;
}

// ---------------- 秘密情報（Decoder だけ） ----------------

export interface WiringEntry {
  panelId: string;
  order: SymbolGlyph[];
}
export interface WiringSecret {
  kind: "wiring";
  entries: WiringEntry[];
}

export interface RouteSecret {
  kind: "route";
  size: number;
  /** 危険区画 "B2" など。 */
  hazards: string[];
  start: string;
  exit: string;
  /** ヒントで開示された Operator の位置（未使用なら null）。 */
  revealedPosition: string | null;
}

export interface FrequencyEntry {
  /** "●○●●" 形式。 */
  lamps: string;
  low: number;
  high: number;
}
export interface FrequencySecret {
  kind: "frequency";
  entries: FrequencyEntry[];
}

export type PuzzleSecret = WiringSecret | RouteSecret | FrequencySecret;

export interface SecretState {
  role: "decoder";
  puzzleId: string;
  stage: number;
  kind: PuzzleKind;
  /** 0 始まり。 */
  hintPage: number;
  pageCount: number;
  privatePayload: PuzzleSecret;
  /** ヒントで開示された文（例: 「正しい盤は 2 ページ目」）。 */
  hints: string[];
}

// ---------------- 操作 ----------------

export const OPERATOR_ACTIONS = ["connect", "move", "setValue", "lock"] as const;
export const DECODER_ACTIONS = ["page", "mark", "hint"] as const;
export type OperatorAction = (typeof OPERATOR_ACTIONS)[number];
export type DecoderAction = (typeof DECODER_ACTIONS)[number];

export interface ActionPayload {
  commandId: string;
  puzzleId: string;
  action: OperatorAction | DecoderAction;
  /** connect: 端子番号 / move: "N"|"E"|"S"|"W" / setValue: 数値 / page: ページ番号 / mark: 目標。 */
  target?: string | number;
  expectedRevision?: number;
}

export const REJECT_REASONS = {
  STALE_PUZZLE: "古い問題への入力です",
  REVISION_MISMATCH: "状態が更新されています。最新の画面で操作してください",
  NOT_PLAYING: "いまは操作できません",
  PAUSED: "一時停止中です",
  ROLE_DENIED: "この役割では実行できない操作です",
  OUT_OF_RANGE: "値が範囲外です",
  NO_HINTS: "ヒントが残っていません",
  SCHEMA: "形式が不正です",
} as const;
export type RejectReason = keyof typeof REJECT_REASONS;

export interface ResultPayload {
  commandId: string;
  accepted: boolean;
  /** 受理時の結果（"correct" / "mistake" / "moved" / "solved" など）。 */
  consequence: string | null;
  reason: RejectReason | null;
  reasonText: string | null;
  revision: number;
}

export const CONTROL_ACTIONS = ["start", "retry", "newGame", "toLobby", "abort", "setDifficulty", "setTutorial", "skipTutorial"] as const;
export type ControlAction = (typeof CONTROL_ACTIONS)[number];

export interface ControlPayload {
  action: ControlAction;
  difficulty?: Difficulty;
  tutorial?: boolean;
  /** 指定すると同じ問題を再現する（ロビーでのみ）。 */
  seed?: number;
}

export const cellName = (col: number, row: number): string => `${String.fromCharCode(65 + col)}${row + 1}`;
export function parseCell(name: string, size: number): { col: number; row: number } | null {
  const m = /^([A-Z])([1-9])$/.exec(name);
  if (!m) return null;
  const col = m[1]!.charCodeAt(0) - 65;
  const row = Number(m[2]) - 1;
  return col < size && row < size ? { col, row } : null;
}

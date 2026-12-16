// 投影調整の状態（PC が唯一の権威）。頂点・シーン・パラメータ・履歴・プリセット・ロック・暗転を持つ。
// 時刻とプリセットの保存先は外から渡し、テストで決定的に動かせるようにする。
import { defaultLimits, fullFrame, quadMatrix, validateQuad, QUAD_ISSUE_TEXT, type QuadIssue } from "./homography.ts";
import {
  CORNER_LABELS,
  DEFAULT_PARAMS,
  PARAM_RANGES,
  REJECT_REASONS,
  RESOLUTIONS,
  SCENES,
  SCENE_LABELS,
  coarseStep,
  type ActionPayload,
  type AdjustPayload,
  type HistoryEntry,
  type Params,
  type PointPx,
  type PresetSummary,
  type ProjectionState,
  type RejectReason,
  type ResultPayload,
  type Scene,
  type StepMode,
} from "./protocol.ts";

/** 履歴に残す内容（頂点・シーン・パラメータ）。暗転・ロック・選択は履歴に入れない。 */
interface Snapshot {
  corners: PointPx[];
  scene: Scene;
  params: Params;
}

interface Transaction {
  label: string;
  source: string;
  before: Snapshot;
  after: Snapshot;
  /** 連続入力をまとめる鍵（同じ鍵・短い間隔なら 1 つのトランザクションに足す）。 */
  key: string;
  atMs: number;
}

export interface Preset extends PresetSummary {
  corners: PointPx[];
  params: Params;
}

export interface DirectorOptions {
  width?: number;
  height?: number;
  /** 連続入力を 1 つの履歴にまとめる間隔 ms。 */
  coalesceMs?: number;
  historyLimit?: number;
  presets?: Preset[];
  onPresetsChanged?: (presets: Preset[]) => void;
  /** 保存時刻の文字列（表示用の壁時計）。 */
  wallClock?: () => string;
  newId?: () => string;
}

export const EXPORT_FORMAT = "sabera-projection-director";
export const EXPORT_VERSION = 1;

const clone = (s: Snapshot): Snapshot => ({ corners: s.corners.map((p) => ({ ...p })), scene: s.scene, params: { ...s.params } });
const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);

type Outcome = { ok: true; appliedDx?: number; appliedDy?: number } | { ok: false; reason: RejectReason; detail?: string };

export class ProjectionDirector {
  width: number;
  height: number;
  private corners: PointPx[];
  private scene: Scene = "grid";
  private params: Params = { ...DEFAULT_PARAMS };
  private selected = 0;
  private stepMode: StepMode = "coarse";
  private locked = false;
  private blackout = false;
  private undoStack: Transaction[] = [];
  private redoStack: Transaction[] = [];
  private presets: Preset[];
  private lastReject: ProjectionState["lastReject"] = null;
  /** 利用者に見える状態の版。expectedRevision と照合する。 */
  revision = 1;
  /** 配信が必要な変化の版（接続状態・投影ウィンドウの大きさなど revision に入らないものも含む）。 */
  version = 1;
  directorConnected = false;
  projectorViewport: { width: number; height: number } | null = null;
  private readonly coalesceMs: number;
  private readonly historyLimit: number;

  constructor(private readonly opts: DirectorOptions = {}) {
    this.width = opts.width ?? 1920;
    this.height = opts.height ?? 1080;
    this.corners = fullFrame(this.width, this.height);
    this.coalesceMs = opts.coalesceMs ?? 800;
    this.historyLimit = opts.historyLimit ?? 100;
    this.presets = (opts.presets ?? []).filter((p) => isValidPreset(p));
  }

  get coarsePx(): number {
    return coarseStep(this.width);
  }

  setDirectorConnected(on: boolean): void {
    if (this.directorConnected === on) return;
    this.directorConnected = on;
    this.version++;
  }

  state(): ProjectionState {
    const m = quadMatrix(this.corners, this.width, this.height);
    return {
      revision: this.revision,
      outputWidth: this.width,
      outputHeight: this.height,
      corners: this.corners.map((p) => ({ ...p })),
      cornersNorm: this.corners.map((p) => ({ x: p.x / this.width, y: p.y / this.height })),
      matrix: [...m],
      selectedCorner: this.selected,
      stepMode: this.stepMode,
      stepPx: this.stepMode === "coarse" ? this.coarsePx : 1,
      coarsePx: this.coarsePx,
      finePx: 1,
      mode: this.locked ? "LOCK" : "EDIT",
      locked: this.locked,
      blackout: this.blackout,
      scene: this.scene,
      params: { ...this.params },
      canUndo: this.undoStack.length > 0,
      canRedo: this.redoStack.length > 0,
      history: this.undoStack.slice(-10).reverse().map((t): HistoryEntry => ({ label: t.label, source: t.source })),
      historySize: this.undoStack.length,
      presets: this.presets.map(({ corners: _c, params: _p, ...s }) => s),
      directorConnected: this.directorConnected,
      projectorViewport: this.projectorViewport,
      lastReject: this.lastReject,
    };
  }

  // ---------------- 頂点の調整 ----------------

  adjust(source: string, p: AdjustPayload, now: number): ResultPayload {
    return this.finish(p.commandId, source, this.doAdjust(source, p, now));
  }

  private doAdjust(source: string, p: AdjustPayload, now: number): Outcome {
    if (this.locked) return { ok: false, reason: "LOCKED" };
    if (p.expectedRevision !== undefined && p.expectedRevision !== this.revision) return { ok: false, reason: "REVISION_MISMATCH" };
    if (!isInt(p.cornerIndex) || p.cornerIndex < 0 || p.cornerIndex > 3) return { ok: false, reason: "OUT_OF_RANGE" };
    // 1 回の移動量の上限（出力幅・高さの 1/4）。連続入力をまとめても十分な大きさ
    if (!isInt(p.dxPx) || !isInt(p.dyPx) || Math.abs(p.dxPx) > this.width / 4 || Math.abs(p.dyPx) > this.height / 4) return { ok: false, reason: "OUT_OF_RANGE" };
    const next = this.corners.map((c) => ({ ...c }));
    next[p.cornerIndex] = { x: next[p.cornerIndex]!.x + p.dxPx, y: next[p.cornerIndex]!.y + p.dyPx };
    const issue = validateQuad(next, defaultLimits(this.width, this.height));
    if (issue) return { ok: false, reason: "INVALID_SHAPE", detail: QUAD_ISSUE_TEXT[issue] };
    const before = this.snapshot();
    this.corners = next;
    this.selected = p.cornerIndex;
    const c = this.corners[p.cornerIndex]!;
    this.record(source, `${CORNER_LABELS[p.cornerIndex]} → (${c.x}, ${c.y})`, `${source}:corner:${p.cornerIndex}`, before, now);
    return { ok: true, appliedDx: p.dxPx, appliedDy: p.dyPx };
  }

  /** 現在の頂点で問題が無いかの確認（操作パネルのドラッグなどの事前判定用）。 */
  checkQuad(q: PointPx[]): QuadIssue | null {
    return validateQuad(q, defaultLimits(this.width, this.height));
  }

  // ---------------- その他の操作 ----------------

  action(source: string, p: ActionPayload, now: number, role: { console: boolean }): ResultPayload {
    return this.finish(p.commandId, source, this.doAction(source, p, now, role));
  }

  private doAction(source: string, p: ActionPayload, now: number, role: { console: boolean }): Outcome {
    if (p.expectedRevision !== undefined && p.expectedRevision !== this.revision) return { ok: false, reason: "REVISION_MISMATCH" };
    // ロック中でも許すもの: 暗転・ロック切替・書き出し・投影ウィンドウの大きさ報告
    const editing = !["blackout", "lock", "export", "viewport"].includes(p.action);
    if (editing && this.locked) return { ok: false, reason: "LOCKED" };
    switch (p.action) {
      case "undo": {
        const t = this.undoStack.pop();
        if (!t) return { ok: false, reason: "NOTHING_TO_UNDO" };
        this.restore(t.before);
        this.redoStack.push(t);
        return this.bump();
      }
      case "redo": {
        const t = this.redoStack.pop();
        if (!t) return { ok: false, reason: "NOTHING_TO_REDO" };
        this.restore(t.after);
        this.undoStack.push(t);
        return this.bump();
      }
      case "select":
        if (!isInt(p.cornerIndex) || p.cornerIndex < 0 || p.cornerIndex > 3) return { ok: false, reason: "OUT_OF_RANGE" };
        this.selected = p.cornerIndex;
        return this.bump();
      case "step":
        if (p.stepMode !== "coarse" && p.stepMode !== "fine") return { ok: false, reason: "SCHEMA" };
        this.stepMode = p.stepMode;
        return this.bump();
      case "scene": {
        if (!p.scene || !(SCENES as readonly string[]).includes(p.scene)) return { ok: false, reason: "SCHEMA" };
        if (p.scene === this.scene) return this.bump();
        const before = this.snapshot();
        this.scene = p.scene;
        this.record(source, `シーン: ${SCENE_LABELS[p.scene]}`, `${source}:scene`, before, now, false);
        return { ok: true };
      }
      case "param": {
        const key = p.key;
        if (!key || !(key in PARAM_RANGES) || typeof p.value !== "number" || !Number.isFinite(p.value)) return { ok: false, reason: "SCHEMA" };
        const r = PARAM_RANGES[key];
        if (p.value < r.min || p.value > r.max) return { ok: false, reason: "OUT_OF_RANGE" };
        const value = Math.round(p.value / r.step) * r.step;
        const before = this.snapshot();
        this.params = { ...this.params, [key]: Number(value.toFixed(3)) };
        this.record(source, `${r.label}: ${this.params[key]}${r.unit}`, `${source}:param:${key}`, before, now);
        return { ok: true };
      }
      case "resetCorners": {
        const before = this.snapshot();
        this.corners = fullFrame(this.width, this.height);
        this.record(source, "頂点を初期位置へ", `${source}:reset:${now}`, before, now, false);
        return { ok: true };
      }
      case "blackout":
        this.blackout = typeof p.on === "boolean" ? p.on : !this.blackout;
        return this.bump();
      case "lock":
        this.locked = typeof p.on === "boolean" ? p.on : !this.locked;
        return this.bump();
      case "save": {
        const name = (p.name ?? "").trim().slice(0, 32) || `プリセット ${this.presetsFor(this.width, this.height).length + 1}`;
        const existing = this.presets.find((x) => x.name === name && x.width === this.width && x.height === this.height);
        const preset: Preset = {
          id: existing?.id ?? this.opts.newId?.() ?? `p-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`,
          name, width: this.width, height: this.height, scene: this.scene, savedAt: this.opts.wallClock?.() ?? new Date().toISOString(),
          corners: this.corners.map((c) => ({ ...c })), params: { ...this.params },
        };
        this.presets = existing ? this.presets.map((x) => (x.id === existing.id ? preset : x)) : [...this.presets, preset];
        this.opts.onPresetsChanged?.(this.presets);
        return this.bump();
      }
      case "load": {
        const preset = this.presets.find((x) => x.id === p.presetId);
        if (!preset) return { ok: false, reason: "NOT_FOUND" };
        // 解像度が違うプリセットは誤適用しない（座標の意味が変わるため）
        if (preset.width !== this.width || preset.height !== this.height) return { ok: false, reason: "RESOLUTION_MISMATCH" };
        if (this.checkQuad(preset.corners)) return { ok: false, reason: "INVALID_SHAPE" };
        const before = this.snapshot();
        this.restore({ corners: preset.corners, scene: preset.scene, params: preset.params });
        this.record(source, `プリセット「${preset.name}」を適用`, `${source}:load:${now}`, before, now, false);
        return { ok: true };
      }
      case "deletePreset": {
        if (!role.console) return { ok: false, reason: "ROLE_DENIED" };
        if (!this.presets.some((x) => x.id === p.presetId)) return { ok: false, reason: "NOT_FOUND" };
        this.presets = this.presets.filter((x) => x.id !== p.presetId);
        this.opts.onPresetsChanged?.(this.presets);
        return this.bump();
      }
      case "resolution": {
        if (!role.console) return { ok: false, reason: "ROLE_DENIED" };
        if (!RESOLUTIONS.some((r) => r.width === p.width && r.height === p.height)) return { ok: false, reason: "OUT_OF_RANGE" };
        const w = p.width!;
        const h = p.height!;
        if (w === this.width && h === this.height) return this.bump();
        // 正規化座標を保って新しい解像度の画素に直す。座標の意味が変わるので履歴は消す
        const scaled = this.corners.map((c) => ({ x: Math.round((c.x * w) / this.width), y: Math.round((c.y * h) / this.height) }));
        this.width = w;
        this.height = h;
        this.corners = this.checkQuad(scaled) ? fullFrame(w, h) : scaled;
        this.undoStack = [];
        this.redoStack = [];
        return this.bump();
      }
      case "viewport":
        if (!isInt(p.width) || !isInt(p.height) || p.width <= 0 || p.height <= 0 || p.width > 16384 || p.height > 16384) return { ok: false, reason: "OUT_OF_RANGE" };
        this.projectorViewport = { width: p.width, height: p.height };
        this.version++;
        return { ok: true };
      case "export":
        if (!role.console) return { ok: false, reason: "ROLE_DENIED" };
        return { ok: true };
      case "import": {
        if (!role.console) return { ok: false, reason: "ROLE_DENIED" };
        const imported = parseExport(p.data);
        if (!imported) return { ok: false, reason: "SCHEMA" };
        const ids = new Set(imported.map((x) => x.id));
        this.presets = [...this.presets.filter((x) => !ids.has(x.id)), ...imported];
        this.opts.onPresetsChanged?.(this.presets);
        return this.bump();
      }
    }
    return { ok: false, reason: "SCHEMA" };
  }

  /** 書き出し用の JSON（プリセットの全内容と現在の状態）。 */
  exportDocument(): object {
    return {
      format: EXPORT_FORMAT,
      version: EXPORT_VERSION,
      exportedAt: this.opts.wallClock?.() ?? new Date().toISOString(),
      current: { width: this.width, height: this.height, corners: this.corners, scene: this.scene, params: this.params },
      presets: this.presets,
    };
  }

  presetsFor(width: number, height: number): Preset[] {
    return this.presets.filter((p) => p.width === width && p.height === height);
  }

  // ---------------- 内部 ----------------

  private snapshot(): Snapshot {
    return clone({ corners: this.corners, scene: this.scene, params: this.params });
  }

  private restore(s: Snapshot): void {
    const c = clone(s);
    this.corners = c.corners;
    this.scene = c.scene;
    this.params = c.params;
  }

  /** 変更を履歴に記録する。直前と同じ鍵で短い間隔なら 1 つにまとめる（連続入力のトランザクション化）。 */
  private record(source: string, label: string, key: string, before: Snapshot, now: number, coalesce = true): void {
    const last = this.undoStack.at(-1);
    const after = this.snapshot();
    if (coalesce && last && last.key === key && now - last.atMs <= this.coalesceMs && this.redoStack.length === 0) {
      last.after = after;
      last.label = label;
      last.atMs = now;
    } else {
      this.undoStack.push({ label, source, before, after, key, atMs: now });
      if (this.undoStack.length > this.historyLimit) this.undoStack.shift();
    }
    this.redoStack = [];
    this.bump();
  }

  private bump(): Outcome {
    this.revision++;
    this.version++;
    return { ok: true };
  }

  private finish(commandId: string, source: string, o: Outcome): ResultPayload {
    if (o.ok) {
      this.lastReject = null;
      return {
        commandId, accepted: true, reason: null, reasonText: null, revision: this.revision,
        ...(o.appliedDx !== undefined ? { appliedDx: o.appliedDx, appliedDy: o.appliedDy } : {}),
      };
    }
    const text = o.detail ? `${REJECT_REASONS[o.reason]}（${o.detail}）` : REJECT_REASONS[o.reason];
    this.lastReject = { reason: o.reason, text, source };
    this.version++;
    return { commandId, accepted: false, reason: o.reason, reasonText: text, revision: this.revision };
  }
}

function isPoint(v: unknown): v is PointPx {
  return typeof v === "object" && v !== null && Number.isFinite((v as PointPx).x) && Number.isFinite((v as PointPx).y);
}

function isParams(v: unknown): v is Params {
  if (typeof v !== "object" || v === null) return false;
  return (Object.keys(PARAM_RANGES) as (keyof Params)[]).every((k) => {
    const x = (v as Params)[k];
    return typeof x === "number" && x >= PARAM_RANGES[k].min && x <= PARAM_RANGES[k].max;
  });
}

/** 保存済み・読み込んだプリセットが使える形か（不正な形状・範囲外の値は捨てる）。 */
export function isValidPreset(p: unknown): p is Preset {
  if (typeof p !== "object" || p === null) return false;
  const x = p as Preset;
  if (typeof x.id !== "string" || !x.id || x.id.length > 64 || typeof x.name !== "string" || x.name.length > 32) return false;
  if (!RESOLUTIONS.some((r) => r.width === x.width && r.height === x.height)) return false;
  if (!(SCENES as readonly string[]).includes(x.scene) || typeof x.savedAt !== "string") return false;
  if (!Array.isArray(x.corners) || x.corners.length !== 4 || !x.corners.every(isPoint) || !x.corners.every((c) => Number.isInteger(c.x) && Number.isInteger(c.y))) return false;
  if (!isParams(x.params)) return false;
  return validateQuad(x.corners, defaultLimits(x.width, x.height)) === null;
}

/** 書き出した JSON からプリセットを取り出す。形式が違えば null、個々の不正なプリセットは捨てる。 */
export function parseExport(data: unknown): Preset[] | null {
  if (typeof data !== "object" || data === null) return null;
  const d = data as { format?: unknown; version?: unknown; presets?: unknown };
  if (d.format !== EXPORT_FORMAT || d.version !== EXPORT_VERSION || !Array.isArray(d.presets)) return null;
  return d.presets.filter(isValidPreset).map((p) => ({
    id: p.id, name: p.name, width: p.width, height: p.height, scene: p.scene, savedAt: p.savedAt,
    corners: p.corners.map((c) => ({ x: c.x, y: c.y })), params: { ...p.params },
  }));
}

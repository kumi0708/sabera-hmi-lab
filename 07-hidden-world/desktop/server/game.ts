// ゲーム進行の権威（サーバー専用）。時間はサーバーの単調時刻だけを使う。
// 状態: LOBBY → (TUTORIAL) → STAGE 1..3（間に STAGE_CLEAR）→ RESULT。一時停止は段階と独立した旗。

import { randomUUID } from "node:crypto";
import { createPuzzle, STAGE_KINDS, type Puzzle } from "./puzzles.ts";
import {
  DECODER_ACTIONS,
  DEFAULT_PENALTY_SEC,
  DIFFICULTIES,
  DIFFICULTY_RULES,
  OPERATOR_ACTIONS,
  REJECT_REASONS,
  RESUME_COUNTDOWN_MS,
  ROLE_DECODER,
  ROLE_OPERATOR,
  SCORE,
  STAGE_CLEAR_MS,
  type ActionPayload,
  type ControlPayload,
  type Difficulty,
  type GameResult,
  type LastEvent,
  type MarkEvent,
  type Phase,
  type PublicState,
  type RejectReason,
  type ResultPayload,
  type SecretState,
} from "./protocol.ts";

export interface GameOptions {
  penaltySec?: number;
  /** seed 未指定時の乱数源（テストで固定する）。 */
  randomSeed?: () => number;
  newId?: () => string;
}

export interface ControlOutcome {
  ok: boolean;
  message: string;
}

const STAGE_COUNT = STAGE_KINDS.length;

export class HiddenWorldGame {
  private phase: Phase = "LOBBY";
  private difficulty: Difficulty = "normal";
  private tutorial = true;
  private seed = 0;
  private pendingSeed: number | null = null;
  private stage = 0;
  private puzzle: Puzzle | null = null;
  private puzzleId: string | null = null;
  private revision = 0;
  private remainingMs = 0;
  private timeLimitMs = 0;
  private lastTickMs: number | null = null;
  private mistakes = 0;
  private hintsUsed = 0;
  /** 今の問題で開示したヒント数。 */
  private puzzleHints: string[] = [];
  private stagesCleared = 0;
  private decoderPage = 0;
  private roles = { operator: false, decoder: false };
  private pauseReason: string | null = null;
  private resumeAtMs: number | null = null;
  private stageClearUntil = 0;
  private startedAtMs = 0;
  private result: GameResult | null = null;
  private mark: MarkEvent | null = null;
  private lastEvent: LastEvent | null = null;
  private eventSeq = 0;
  private readonly penaltyMs: number;
  private readonly randomSeed: () => number;
  private readonly newId: () => string;
  /** 状態が変わるたびに増える（配信の要否判定用）。 */
  version = 0;

  constructor(opts: GameOptions = {}) {
    this.penaltyMs = (opts.penaltySec ?? DEFAULT_PENALTY_SEC) * 1000;
    this.randomSeed = opts.randomSeed ?? (() => Math.floor(Math.random() * 2 ** 32));
    this.newId = opts.newId ?? (() => randomUUID());
  }

  get currentPhase(): Phase {
    return this.phase;
  }
  get currentPuzzle(): Puzzle | null {
    return this.puzzle;
  }
  get currentStage(): number {
    return this.stage;
  }
  /** プレイ中（時間が進みうる段階）か。 */
  get playing(): boolean {
    return this.phase === "TUTORIAL" || this.phase === "STAGE" || this.phase === "STAGE_CLEAR";
  }
  get paused(): boolean {
    return this.pauseReason !== null || this.resumeAtMs !== null;
  }

  // ---------------- 接続 ----------------

  /** 役割の在席を更新する。プレイ中に片方が抜けたら一時停止、両方そろったら秒読み後に再開。 */
  setRoles(roles: { operator: boolean; decoder: boolean }, now: number): void {
    this.advance(now);
    const before = this.roles;
    this.roles = { ...roles };
    if (before.operator === roles.operator && before.decoder === roles.decoder) return;
    this.touch();
    if (!this.playing) return;
    if (!roles.operator || !roles.decoder) {
      const who = !roles.decoder && !roles.operator ? "両者" : !roles.decoder ? "Decoder" : "Operator";
      this.pauseReason = `${who}の接続が切れました`;
      this.resumeAtMs = null;
      this.event("paused", `一時停止: ${this.pauseReason}`, now);
    } else if (this.pauseReason !== null) {
      this.pauseReason = null;
      this.resumeAtMs = now + RESUME_COUNTDOWN_MS;
      this.event("info", `${RESUME_COUNTDOWN_MS / 1000} 秒後に再開します`, now);
    }
  }

  // ---------------- ロビー操作（Operator） ----------------

  control(p: ControlPayload, now: number): ControlOutcome {
    this.advance(now);
    switch (p.action) {
      case "setDifficulty":
        if (this.phase !== "LOBBY") return this.no("ロビーでのみ変更できます");
        if (!p.difficulty || !DIFFICULTIES.includes(p.difficulty)) return this.no("難易度が不正です");
        this.difficulty = p.difficulty;
        this.touch();
        return { ok: true, message: `難易度: ${p.difficulty}` };
      case "setTutorial":
        if (this.phase !== "LOBBY") return this.no("ロビーでのみ変更できます");
        this.tutorial = p.tutorial === true;
        this.touch();
        return { ok: true, message: this.tutorial ? "チュートリアルあり" : "チュートリアルなし" };
      case "start":
        if (this.phase !== "LOBBY") return this.no("ロビーでのみ開始できます");
        if (!this.roles.decoder) return this.no("Decoder（スマホ + グラス）が接続していません");
        if (p.seed !== undefined && (!Number.isInteger(p.seed) || p.seed < 0 || p.seed >= 2 ** 32)) return this.no("seed は 0〜4294967295 の整数です");
        this.begin(p.seed ?? this.pendingSeed ?? this.randomSeed(), now);
        return { ok: true, message: "開始" };
      case "retry":
        if (this.phase !== "RESULT") return this.no("結果画面でのみ再挑戦できます");
        if (!this.roles.decoder) return this.no("Decoder が接続していません");
        this.begin(this.seed, now);
        return { ok: true, message: "同じ問題で再挑戦" };
      case "newGame":
        if (this.phase !== "RESULT") return this.no("結果画面でのみ選べます");
        if (!this.roles.decoder) return this.no("Decoder が接続していません");
        this.begin(this.randomSeed(), now);
        return { ok: true, message: "新しい問題" };
      case "skipTutorial":
        if (this.phase !== "TUTORIAL") return this.no("チュートリアル中ではありません");
        this.enterStage(1, now);
        return { ok: true, message: "チュートリアルを飛ばしました" };
      case "abort":
        if (!this.playing) return this.no("プレイ中ではありません");
        this.finish("aborted", now);
        return { ok: true, message: "中断しました" };
      case "toLobby":
        if (this.playing) return this.no("プレイ中はロビーに戻れません（先に中断）");
        this.reset();
        return { ok: true, message: "ロビーへ" };
    }
    return this.no("不明な操作です");
  }

  private no(message: string): ControlOutcome {
    return { ok: false, message };
  }

  private reset(): void {
    this.phase = "LOBBY";
    this.puzzle = null;
    this.puzzleId = null;
    this.result = null;
    this.mark = null;
    this.pauseReason = null;
    this.resumeAtMs = null;
    this.touch();
  }

  private begin(seed: number, now: number): void {
    this.seed = seed >>> 0;
    this.pendingSeed = null;
    this.mistakes = 0;
    this.hintsUsed = 0;
    this.stagesCleared = 0;
    this.result = null;
    this.mark = null;
    this.timeLimitMs = DIFFICULTY_RULES[this.difficulty].timeLimitSec * 1000;
    this.remainingMs = this.timeLimitMs;
    this.startedAtMs = now;
    this.lastTickMs = now;
    this.pauseReason = null;
    this.resumeAtMs = null;
    if (this.tutorial) {
      this.phase = "TUTORIAL";
      this.loadPuzzle(0);
      this.event("info", "チュートリアル: Decoder の表で盤番号を探し、記号の順を伝えてください", now);
    } else {
      this.enterStage(1, now);
    }
  }

  private enterStage(stage: number, now: number): void {
    this.phase = "STAGE";
    this.loadPuzzle(stage);
    this.lastTickMs = now;
    this.event("info", `STAGE ${stage}/${STAGE_COUNT} 開始`, now);
  }

  private loadPuzzle(stage: number): void {
    this.stage = stage;
    this.puzzle = createPuzzle(this.seed, stage, this.difficulty);
    this.puzzleId = this.newId();
    this.puzzleHints = [];
    this.decoderPage = 0;
    this.mark = null;
    this.revision++;
    this.touch();
  }

  // ---------------- 操作 ----------------

  action(role: string, p: ActionPayload, now: number): ResultPayload {
    this.advance(now);
    const reject = (reason: RejectReason): ResultPayload => ({
      commandId: p.commandId, accepted: false, consequence: null, reason, reasonText: REJECT_REASONS[reason], revision: this.revision,
    });
    const isOperatorAction = (OPERATOR_ACTIONS as readonly string[]).includes(p.action);
    const isDecoderAction = (DECODER_ACTIONS as readonly string[]).includes(p.action);
    if (!isOperatorAction && !isDecoderAction) return reject("SCHEMA");
    if ((role === ROLE_OPERATOR && !isOperatorAction) || (role === ROLE_DECODER && !isDecoderAction)) return reject("ROLE_DENIED");
    if (!(this.phase === "TUTORIAL" || this.phase === "STAGE") || !this.puzzle || !this.puzzleId) return reject("NOT_PLAYING");
    if (p.puzzleId !== this.puzzleId) return reject("STALE_PUZZLE");
    if (this.paused) return reject("PAUSED");

    if (role === ROLE_DECODER) return this.decoderAction(p, now, reject);

    if (p.expectedRevision !== undefined && p.expectedRevision !== this.revision) return reject("REVISION_MISMATCH");
    const out = this.puzzle.apply(p.action, p.target);
    if (!out.ok) return reject(out.reason);
    this.revision++;
    if (out.mistake) {
      this.mistakes++;
      // チュートリアルでは時間を減らさない（練習なので誤操作の数だけ数える）。
      if (this.phase === "STAGE") this.remainingMs = Math.max(0, this.remainingMs - this.penaltyMs);
      this.event("mistake", this.phase === "STAGE" ? `誤操作 −${this.penaltyMs / 1000}秒: ${out.detail}` : `誤操作: ${out.detail}`, now);
      if (this.phase === "STAGE" && this.remainingMs <= 0) this.finish("timeout", now);
    } else if (out.solved) {
      this.onSolved(now);
    } else if (out.consequence === "correct" || out.consequence === "moved") {
      this.event("correct", out.detail, now);
    } else {
      this.touch();
    }
    return { commandId: p.commandId, accepted: true, consequence: out.consequence, reason: null, reasonText: null, revision: this.revision };
  }

  private decoderAction(p: ActionPayload, now: number, reject: (r: RejectReason) => ResultPayload): ResultPayload {
    const puzzle = this.puzzle!;
    const ok = (consequence: string): ResultPayload => ({ commandId: p.commandId, accepted: true, consequence, reason: null, reasonText: null, revision: this.revision });
    switch (p.action) {
      case "page": {
        if (typeof p.target !== "number" || !Number.isInteger(p.target) || p.target < 0 || p.target >= puzzle.pageCount) return reject("OUT_OF_RANGE");
        this.decoderPage = p.target;
        this.touch();
        return ok("page");
      }
      case "mark": {
        const target = typeof p.target === "string" ? p.target.slice(0, 8) : "";
        this.mark = { target, label: target ? `Decoder の合図: ${target}` : "Decoder の合図", serverMs: now, seq: ++this.eventSeq };
        this.event("mark", this.mark.label, now);
        return ok("mark");
      }
      case "hint": {
        if (this.hintsUsed >= DIFFICULTY_RULES[this.difficulty].hints && this.phase === "STAGE") return reject("NO_HINTS");
        const text = puzzle.hintText(this.puzzleHints.length);
        if (text === null) return reject("NO_HINTS");
        this.puzzleHints.push(text);
        // チュートリアルのヒントは数えない。
        if (this.phase === "STAGE") this.hintsUsed++;
        this.event("hint", `ヒント使用: ${this.phase === "STAGE" ? `残り ${this.hintsLeft}` : "練習"}`, now);
        return ok("hint");
      }
    }
    return reject("SCHEMA");
  }

  private get hintsLeft(): number {
    return Math.max(0, DIFFICULTY_RULES[this.difficulty].hints - this.hintsUsed);
  }

  private onSolved(now: number): void {
    if (this.phase === "TUTORIAL") {
      this.event("stage_clear", "チュートリアル完了。本編を始めます", now);
    } else {
      this.stagesCleared++;
      this.event("stage_clear", `STAGE ${this.stage} 達成`, now);
    }
    this.phase = "STAGE_CLEAR";
    this.stageClearUntil = now + STAGE_CLEAR_MS;
  }

  private finish(outcome: GameResult["outcome"], now: number): void {
    const score = this.score(outcome === "escaped");
    const ratio = this.timeLimitMs > 0 ? this.remainingMs / this.timeLimitMs : 0;
    const rank: GameResult["rank"] =
      outcome === "aborted" ? "-" : outcome === "timeout" ? "C" : ratio >= 0.5 && this.mistakes <= 1 && this.hintsUsed === 0 ? "S" : ratio >= 0.25 ? "A" : "B";
    this.result = {
      outcome, stagesCleared: this.stagesCleared, remainingMs: Math.max(0, Math.round(this.remainingMs)), mistakes: this.mistakes,
      hintsUsed: this.hintsUsed, score, rank, seed: this.seed, difficulty: this.difficulty, durationMs: Math.round(now - this.startedAtMs),
    };
    this.phase = "RESULT";
    this.puzzle = null;
    this.puzzleId = null;
    this.pauseReason = null;
    this.resumeAtMs = null;
    this.revision++;
    this.event(outcome === "escaped" ? "escaped" : outcome === "timeout" ? "timeout" : "info",
      outcome === "escaped" ? "脱出成功" : outcome === "timeout" ? "時間切れ" : "中断しました", now);
  }

  private score(escaped: boolean): number {
    const base = this.stagesCleared * SCORE.stage - this.mistakes * SCORE.mistake - this.hintsUsed * SCORE.hint;
    const bonus = escaped ? Math.floor(this.remainingMs / 1000) * SCORE.perSecondLeft : 0;
    return Math.max(0, base + bonus);
  }

  // ---------------- 時間 ----------------

  /** サーバー時刻を進める。残り時間・秒読み・ステージ演出を処理する。 */
  advance(now: number): void {
    if (this.lastTickMs === null) {
      this.lastTickMs = now;
      return;
    }
    let dt = Math.max(0, now - this.lastTickMs);
    this.lastTickMs = now;
    if (!this.playing) return;
    if (this.resumeAtMs !== null && this.pauseReason === null && now >= this.resumeAtMs) {
      // 秒読みの間は数えず、再開時刻より後だけを進める。
      dt = now - this.resumeAtMs;
      this.resumeAtMs = null;
      this.event("resumed", "再開", now);
    }
    if (this.paused) return;
    // 本編中だけ時間が減る（STAGE_CLEAR の演出中も止めない: 制限時間は全体で 1 本）。
    if (this.phase === "STAGE" || (this.phase === "STAGE_CLEAR" && this.stage > 0)) {
      const before = Math.ceil(this.remainingMs / 1000);
      this.remainingMs = Math.max(0, this.remainingMs - dt);
      if (Math.ceil(this.remainingMs / 1000) !== before) this.touch();
      if (this.remainingMs <= 0 && this.phase === "STAGE") return this.finish("timeout", now);
    }
    if (this.phase === "STAGE_CLEAR" && now >= this.stageClearUntil) {
      if (this.stage >= STAGE_COUNT) this.finish("escaped", now);
      else this.enterStage(this.stage + 1, now);
    }
  }

  private event(kind: LastEvent["kind"], text: string, now: number): void {
    this.lastEvent = { kind, text, serverMs: now, seq: ++this.eventSeq };
    this.touch();
  }

  private touch(): void {
    this.version++;
  }

  // ---------------- 投影 ----------------

  /** 役割別の公開状態。Decoder 宛てには操作盤の詳細（publicObjects）を入れない。 */
  publicFor(role: string, now: number): PublicState {
    const forOperator = role === ROLE_OPERATOR;
    const puzzle = this.puzzle;
    return {
      phase: this.phase,
      stage: this.stage,
      stageCount: STAGE_COUNT,
      kind: puzzle?.kind ?? null,
      puzzleId: this.puzzleId,
      revision: this.revision,
      remainingMs: Math.round(this.phase === "LOBBY" ? DIFFICULTY_RULES[this.difficulty].timeLimitSec * 1000 : this.remainingMs),
      timeLimitMs: this.phase === "LOBBY" ? DIFFICULTY_RULES[this.difficulty].timeLimitSec * 1000 : this.timeLimitMs,
      paused: this.paused,
      pauseReason: this.pauseReason,
      resumeInMs: this.resumeAtMs !== null ? Math.max(0, Math.round(this.resumeAtMs - now)) : null,
      difficulty: this.difficulty,
      tutorial: this.tutorial,
      score: this.result?.score ?? this.score(false),
      mistakes: this.mistakes,
      hintsUsed: this.hintsUsed,
      hintsLeft: this.hintsLeft,
      roles: { ...this.roles },
      decoderPage: puzzle ? { page: this.decoderPage, pageCount: puzzle.pageCount } : null,
      publicObjects: forOperator && puzzle ? puzzle.publicView() : null,
      progress: puzzle ? puzzle.progress() : null,
      mark: this.mark,
      lastEvent: this.lastEvent,
      result: this.result,
      serverMs: Math.round(now),
    };
  }

  /** Decoder だけに送る秘密。問題が無いときは null。 */
  secretFor(): SecretState | null {
    if (!this.puzzle || !this.puzzleId) return null;
    return {
      role: "decoder",
      puzzleId: this.puzzleId,
      stage: this.stage,
      kind: this.puzzle.kind,
      hintPage: this.decoderPage,
      pageCount: this.puzzle.pageCount,
      privatePayload: this.puzzle.secretView(this.puzzleHints.length),
      hints: [...this.puzzleHints],
    };
  }
}

// 問題の生成と判定（サーバー専用）。ブラウザの Operator 画面からは import しない
// （test/bundle.test.ts でビルド成果物に含まれないことを確かめる）。
// 生成は seed から決定的に行い、生成直後に「解が 1 つ以上あり、正解が一意に決まる」ことを検証する。

import {
  DIFFICULTY_RULES,
  ENTRIES_PER_PAGE,
  LAMP_OFF,
  LAMP_ON,
  SYMBOLS,
  cellName,
  parseCell,
  type Difficulty,
  type DifficultyRule,
  type FrequencyEntry,
  type FrequencyPublic,
  type FrequencySecret,
  type PuzzleKind,
  type PuzzleProgress,
  type PuzzlePublic,
  type PuzzleSecret,
  type RoutePublic,
  type RouteSecret,
  type SymbolGlyph,
  type WiringEntry,
  type WiringPublic,
  type WiringSecret,
} from "./protocol.ts";

/** 生成器の目印。ビルド成果物にこの文字列が無いことを検査する。 */
export const GENERATOR_MARKER = "HW_PUZZLE_GENERATOR_V1";

// ---------------- 乱数 ----------------

/** mulberry32。同じ seed から同じ列を返す。 */
export class Rng {
  private s: number;
  constructor(seed: number) {
    this.s = seed >>> 0;
  }
  next(): number {
    this.s = (this.s + 0x6d2b79f5) >>> 0;
    let t = this.s;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  }
  int(maxExclusive: number): number {
    return Math.floor(this.next() * maxExclusive);
  }
  pick<T>(items: readonly T[]): T {
    return items[this.int(items.length)]!;
  }
  shuffle<T>(items: readonly T[]): T[] {
    const a = [...items];
    for (let i = a.length - 1; i > 0; i--) {
      const j = this.int(i + 1);
      [a[i], a[j]] = [a[j]!, a[i]!];
    }
    return a;
  }
}

/** ステージごとに独立した乱数列にする（ステージ 0 はチュートリアル）。 */
export function stageRng(seed: number, stage: number): Rng {
  return new Rng((seed ^ Math.imul(stage + 1, 0x9e3779b9)) >>> 0);
}

// ---------------- 共通 ----------------

export type ApplyOutcome =
  | { ok: true; consequence: "correct" | "mistake" | "moved" | "set" | "solved"; mistake: boolean; solved: boolean; detail: string }
  | { ok: false; reason: "OUT_OF_RANGE" | "SCHEMA" };

export interface Puzzle {
  readonly kind: PuzzleKind;
  readonly pageCount: number;
  publicView(): PuzzlePublic;
  secretView(revealedHints: number): PuzzleSecret;
  progress(): PuzzleProgress;
  /** Operator の操作を適用する。 */
  apply(action: string, target: string | number | undefined): ApplyOutcome;
  /** ヒントの文（index 0 から順に開示）。尽きたら null。 */
  hintText(index: number): string | null;
  readonly solved: boolean;
  /** テスト用: 正解の操作列。 */
  solution(): { action: string; target: string | number }[];
  /** テスト用: 秘密と公開の整合を検証する（生成直後にも呼ぶ）。 */
  verify(): string | null;
}

const pageOf = (index: number, perPage: number) => Math.floor(index / perPage);

// ---------------- 記号配線 ----------------

export class WiringPuzzle implements Puzzle {
  readonly kind = "wiring" as const;
  readonly panelId: string;
  /** 端子の並び（index → 記号）。 */
  readonly terminals: SymbolGlyph[];
  /** 正しい接続順。 */
  readonly order: SymbolGlyph[];
  readonly entries: WiringEntry[];
  private readonly connectedOrder: (number | null)[];
  private connected = 0;

  constructor(rng: Rng, terminalCount: number, entryCount: number) {
    const glyphs = SYMBOLS.map((s) => s.glyph);
    const chosen = rng.shuffle(glyphs).slice(0, terminalCount);
    this.terminals = rng.shuffle(chosen);
    // 左から順に押すだけで解けないよう、端子の並びと同じ順は避ける。
    let order = rng.shuffle(chosen);
    while (order.every((g, i) => g === this.terminals[i])) order = rng.shuffle(chosen);
    this.order = order;

    const ids = new Set<string>();
    const newId = () => {
      for (;;) {
        const id = `${"ABCDEF"[rng.int(6)]}-${1 + rng.int(9)}`;
        if (!ids.has(id)) {
          ids.add(id);
          return id;
        }
      }
    };
    this.panelId = newId();
    const entries: WiringEntry[] = [{ panelId: this.panelId, order: this.order }];
    while (entries.length < entryCount) {
      // 偽物の多くは同じ記号の別の順にし、盤番号を聞かないと決められないようにする。
      const pool = rng.next() < 0.7 ? chosen : rng.shuffle(glyphs).slice(0, terminalCount);
      const o = rng.shuffle(pool);
      if (o.join("") === this.order.join("")) continue;
      entries.push({ panelId: newId(), order: o });
    }
    this.entries = rng.shuffle(entries);
    this.connectedOrder = this.terminals.map(() => null);
  }

  get pageCount(): number {
    return Math.ceil(this.entries.length / ENTRIES_PER_PAGE.wiring);
  }
  get solved(): boolean {
    return this.connected === this.order.length;
  }

  publicView(): WiringPublic {
    return {
      kind: "wiring",
      panelId: this.panelId,
      terminals: this.terminals.map((glyph, index) => ({
        index,
        glyph,
        name: SYMBOLS.find((s) => s.glyph === glyph)!.name,
        connectedOrder: this.connectedOrder[index] ?? null,
      })),
      connected: this.connected,
      total: this.order.length,
    };
  }

  secretView(): WiringSecret {
    return { kind: "wiring", entries: this.entries.map((e) => ({ panelId: e.panelId, order: [...e.order] })) };
  }

  progress(): PuzzleProgress {
    return { kind: "wiring", text: `${this.connected}/${this.order.length} 接続` };
  }

  apply(action: string, target: string | number | undefined): ApplyOutcome {
    if (action !== "connect") return { ok: false, reason: "SCHEMA" };
    if (typeof target !== "number" || !Number.isInteger(target) || target < 0 || target >= this.terminals.length) return { ok: false, reason: "OUT_OF_RANGE" };
    if (this.connectedOrder[target] !== null) return { ok: false, reason: "OUT_OF_RANGE" };
    const glyph = this.terminals[target]!;
    if (glyph !== this.order[this.connected]) {
      return { ok: true, consequence: "mistake", mistake: true, solved: false, detail: `${glyph} は ${this.connected + 1} 番目ではありません` };
    }
    this.connectedOrder[target] = ++this.connected;
    if (this.solved) return { ok: true, consequence: "solved", mistake: false, solved: true, detail: "配線完了" };
    return { ok: true, consequence: "correct", mistake: false, solved: false, detail: `${glyph} を接続（${this.connected}/${this.order.length}）` };
  }

  hintText(index: number): string | null {
    const i = this.entries.findIndex((e) => e.panelId === this.panelId);
    const hints = [`正しい盤は ${pageOf(i, ENTRIES_PER_PAGE.wiring) + 1} ページ目`, `最初の記号は ${this.order[0]}`];
    return hints[index] ?? null;
  }

  solution() {
    return this.order.map((g) => ({ action: "connect", target: this.terminals.indexOf(g) }));
  }

  verify(): string | null {
    const hits = this.entries.filter((e) => e.panelId === this.panelId);
    if (hits.length !== 1) return `盤番号 ${this.panelId} の行が ${hits.length} 個あります`;
    const o = hits[0]!.order;
    if (o.length !== this.terminals.length || new Set(o).size !== o.length) return "接続順の記号数が端子数と合いません";
    if (!o.every((g) => this.terminals.includes(g))) return "接続順に盤に無い記号があります";
    if (new Set(this.entries.map((e) => e.panelId)).size !== this.entries.length) return "盤番号が重複しています";
    return null;
  }
}

// ---------------- ルート選択 ----------------

const DIRS: Record<string, { dc: number; dr: number }> = { N: { dc: 0, dr: -1 }, E: { dc: 1, dr: 0 }, S: { dc: 0, dr: 1 }, W: { dc: -1, dr: 0 } };

export class RoutePuzzle implements Puzzle {
  readonly kind = "route" as const;
  readonly pageCount = 2;
  readonly size: number;
  readonly start: string;
  readonly exit: string;
  readonly hazards: Set<string>;
  private pos: string;
  private readonly revealed = new Set<string>();
  private readonly visited: string[] = [];
  private moves = 0;

  constructor(rng: Rng, size: number, hazardRate: number) {
    this.size = size;
    const startRow = rng.int(size);
    const exitRow = rng.int(size);
    this.start = cellName(0, startRow);
    this.exit = cellName(size - 1, exitRow);
    // 危険区画をランダムに置き、「出口まで安全な経路がある」「まっすぐ進む経路は塞がっている」
    // 「危険区画が全体の 25% 以上」を満たすまで引き直す（seed から決定的）。
    const minHazards = Math.floor(size * size * 0.25);
    const naive = straightRoute(size, startRow, exitRow);
    let hazards = new Set<string>();
    for (let attempt = 0; attempt < 10_000; attempt++) {
      hazards = new Set<string>();
      for (let r = 0; r < size; r++) {
        for (let c = 0; c < size; c++) {
          const n = cellName(c, r);
          if (n !== this.start && n !== this.exit && rng.next() < hazardRate) hazards.add(n);
        }
      }
      if (hazards.size < minHazards) continue;
      if (!naive.some((n) => hazards.has(n))) continue;
      if (shortestSafePath(size, hazards, this.start, this.exit) !== null) break;
    }
    this.hazards = hazards;
    this.pos = this.start;
    this.visited.push(this.start);
  }

  get solved(): boolean {
    return this.pos === this.exit;
  }
  get position(): string {
    return this.pos;
  }

  publicView(): RoutePublic {
    return { kind: "route", size: this.size, position: this.pos, start: this.start, exit: this.exit, revealedHazards: [...this.revealed].sort(), visited: [...this.visited] };
  }

  secretView(revealedHints: number): RouteSecret {
    return {
      kind: "route",
      size: this.size,
      hazards: [...this.hazards].sort(),
      start: this.start,
      exit: this.exit,
      // 1 つ目のヒントで Operator の現在地を（その時点の値で）Decoder に見せる。
      revealedPosition: revealedHints >= 1 ? this.pos : null,
    };
  }

  progress(): PuzzleProgress {
    return { kind: "route", text: this.solved ? "出口に到達" : `移動 ${this.moves} 回` };
  }

  apply(action: string, target: string | number | undefined): ApplyOutcome {
    if (action !== "move" || typeof target !== "string" || !DIRS[target]) return { ok: false, reason: "SCHEMA" };
    const here = parseCell(this.pos, this.size)!;
    const d = DIRS[target]!;
    const col = here.col + d.dc;
    const row = here.row + d.dr;
    if (col < 0 || row < 0 || col >= this.size || row >= this.size) return { ok: false, reason: "OUT_OF_RANGE" };
    const next = cellName(col, row);
    if (this.hazards.has(next)) {
      this.revealed.add(next);
      return { ok: true, consequence: "mistake", mistake: true, solved: false, detail: `${next} は危険区画。隔壁が閉じました` };
    }
    this.pos = next;
    this.moves++;
    this.visited.push(next);
    if (this.solved) return { ok: true, consequence: "solved", mistake: false, solved: true, detail: "出口に到達" };
    return { ok: true, consequence: "moved", mistake: false, solved: false, detail: `${next} へ移動` };
  }

  hintText(index: number): string | null {
    const steps = shortestSafePath(this.size, this.hazards, this.pos, this.exit);
    const hints = ["地図に相手の位置を ◎ で表示", `出口まで最短 ${steps ?? "?"} 手`];
    return hints[index] ?? null;
  }

  solution() {
    const path = shortestPathCells(this.size, this.hazards, this.pos, this.exit) ?? [];
    const out: { action: string; target: string }[] = [];
    for (let i = 1; i < path.length; i++) {
      const a = parseCell(path[i - 1]!, this.size)!;
      const b = parseCell(path[i]!, this.size)!;
      const dir = Object.entries(DIRS).find(([, d]) => a.col + d.dc === b.col && a.row + d.dr === b.row)![0];
      out.push({ action: "move", target: dir });
    }
    return out;
  }

  verify(): string | null {
    if (this.hazards.has(this.start) || this.hazards.has(this.exit)) return "開始または出口が危険区画です";
    if (shortestSafePath(this.size, this.hazards, this.start, this.exit) === null) return "出口まで安全な経路がありません";
    if (this.hazards.size < Math.floor(this.size * this.size * 0.25)) return "危険区画が少なすぎます";
    if (!straightRoute(this.size, parseCell(this.start, this.size)!.row, parseCell(this.exit, this.size)!.row).some((n) => this.hazards.has(n))) return "まっすぐ進む経路が塞がれていません";
    return null;
  }
}

/** 開始行を右端まで進み、出口の行まで縦に進む「何も知らない場合の経路」。 */
function straightRoute(size: number, startRow: number, exitRow: number): string[] {
  const out: string[] = [];
  for (let c = 0; c < size; c++) out.push(cellName(c, startRow));
  const step = exitRow >= startRow ? 1 : -1;
  for (let r = startRow + step; exitRow !== startRow && r !== exitRow + step; r += step) out.push(cellName(size - 1, r));
  return out;
}

function shortestPathCells(size: number, hazards: Set<string>, from: string, to: string): string[] | null {
  const prev = new Map<string, string | null>([[from, null]]);
  const queue = [from];
  while (queue.length > 0) {
    const cur = queue.shift()!;
    if (cur === to) {
      const out: string[] = [];
      for (let n: string | null = cur; n !== null; n = prev.get(n) ?? null) out.unshift(n);
      return out;
    }
    const p = parseCell(cur, size)!;
    for (const d of Object.values(DIRS)) {
      const c = p.col + d.dc;
      const r = p.row + d.dr;
      if (c < 0 || r < 0 || c >= size || r >= size) continue;
      const n = cellName(c, r);
      if (hazards.has(n) || prev.has(n)) continue;
      prev.set(n, cur);
      queue.push(n);
    }
  }
  return null;
}

export function shortestSafePath(size: number, hazards: Set<string>, from: string, to: string): number | null {
  const p = shortestPathCells(size, hazards, from, to);
  return p ? p.length - 1 : null;
}

// ---------------- 周波数合わせ ----------------

export const FREQ_MIN = 0;
export const FREQ_MAX = 99;

const lampText = (lamps: boolean[]) => lamps.map((on) => (on ? LAMP_ON : LAMP_OFF)).join("");

export class FrequencyPuzzle implements Puzzle {
  readonly kind = "frequency" as const;
  readonly lamps: boolean[];
  readonly entries: FrequencyEntry[];
  readonly band: { low: number; high: number };
  private value: number;
  private done = false;

  constructor(rng: Rng, entryCount: number, bandWidth: number) {
    // 全消灯は「故障」と紛らわしいので使わない。4 ランプで 15 通り。
    const patterns = rng.shuffle(Array.from({ length: 15 }, (_, i) => i + 1)).slice(0, entryCount);
    const toLamps = (bits: number) => [0, 1, 2, 3].map((b) => ((bits >> (3 - b)) & 1) === 1);
    this.lamps = toLamps(patterns[0]!);
    const makeBand = () => {
      const low = FREQ_MIN + 2 + rng.int(FREQ_MAX - FREQ_MIN - bandWidth - 3);
      return { low, high: low + bandWidth - 1 };
    };
    this.band = makeBand();
    this.entries = rng.shuffle(
      patterns.map((bits, i) => {
        const b = i === 0 ? this.band : makeBand();
        return { lamps: lampText(toLamps(bits)), low: b.low, high: b.high };
      }),
    );
    // 初期値は帯域から離しておく（偶然の正解を避ける）。
    let v = rng.int(FREQ_MAX + 1);
    while (Math.abs(v - (this.band.low + this.band.high) / 2) < 10) v = rng.int(FREQ_MAX + 1);
    this.value = v;
  }

  get pageCount(): number {
    return Math.ceil(this.entries.length / ENTRIES_PER_PAGE.frequency);
  }
  get solved(): boolean {
    return this.done;
  }

  publicView(): FrequencyPublic {
    return { kind: "frequency", lamps: [...this.lamps], value: this.value, min: FREQ_MIN, max: FREQ_MAX };
  }

  secretView(): FrequencySecret {
    return { kind: "frequency", entries: this.entries.map((e) => ({ ...e })) };
  }

  progress(): PuzzleProgress {
    return { kind: "frequency", text: this.done ? "固定済み" : "未固定" };
  }

  apply(action: string, target: string | number | undefined): ApplyOutcome {
    if (action === "setValue") {
      if (typeof target !== "number" || !Number.isInteger(target) || target < FREQ_MIN || target > FREQ_MAX) return { ok: false, reason: "OUT_OF_RANGE" };
      this.value = target;
      return { ok: true, consequence: "set", mistake: false, solved: false, detail: `${target} に設定` };
    }
    if (action === "lock") {
      if (this.value >= this.band.low && this.value <= this.band.high) {
        this.done = true;
        return { ok: true, consequence: "solved", mistake: false, solved: true, detail: `${this.value} で受信成功` };
      }
      return { ok: true, consequence: "mistake", mistake: true, solved: false, detail: `${this.value} では受信できません` };
    }
    return { ok: false, reason: "SCHEMA" };
  }

  hintText(index: number): string | null {
    const i = this.entries.findIndex((e) => e.lamps === lampText(this.lamps));
    const mid = Math.floor((this.band.low + this.band.high) / 2);
    const hints = [`正しい行は ${pageOf(i, ENTRIES_PER_PAGE.frequency) + 1} ページ目`, `目標は ${mid >= 50 ? "50 以上" : "50 未満"}`];
    return hints[index] ?? null;
  }

  solution() {
    return [
      { action: "setValue", target: this.band.low },
      { action: "lock", target: 0 },
    ];
  }

  verify(): string | null {
    const key = lampText(this.lamps);
    const hits = this.entries.filter((e) => e.lamps === key);
    if (hits.length !== 1) return `ランプ ${key} の行が ${hits.length} 個あります`;
    if (new Set(this.entries.map((e) => e.lamps)).size !== this.entries.length) return "ランプの並びが重複しています";
    if (!this.entries.every((e) => e.low >= FREQ_MIN && e.high <= FREQ_MAX && e.low <= e.high)) return "帯域が範囲外です";
    if (this.value >= this.band.low && this.value <= this.band.high) return "初期値が正解の帯域に入っています";
    return null;
  }
}

// ---------------- 生成 ----------------

/** 本編の 3 ステージの順（扉の配線 → 通路の横断 → 救難信号の受信）。 */
export const STAGE_KINDS: readonly PuzzleKind[] = ["wiring", "route", "frequency"];

/** stage 0 はチュートリアル（2 端子・偽物 1 行の配線）。 */
export function createPuzzle(seed: number, stage: number, difficulty: Difficulty): Puzzle {
  const rule: DifficultyRule = DIFFICULTY_RULES[difficulty];
  const rng = stageRng(seed, stage);
  let puzzle: Puzzle;
  if (stage === 0) {
    puzzle = new WiringPuzzle(rng, 2, 2);
  } else {
    const kind = STAGE_KINDS[stage - 1];
    if (kind === "wiring") puzzle = new WiringPuzzle(rng, rule.wiringTerminals, rule.wiringEntries);
    else if (kind === "route") puzzle = new RoutePuzzle(rng, rule.routeSize, rule.hazardRate);
    else if (kind === "frequency") puzzle = new FrequencyPuzzle(rng, rule.frequencyEntries, rule.bandWidth);
    else throw new Error(`ステージ ${stage} はありません`);
  }
  const problem = puzzle.verify();
  if (problem) throw new Error(`問題の生成に失敗しました（seed=${seed}, stage=${stage}）: ${problem}`);
  return puzzle;
}

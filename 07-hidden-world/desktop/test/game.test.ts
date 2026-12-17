import { describe, expect, it } from "vitest";
import { HiddenWorldGame } from "../server/game.ts";
import { DIFFICULTY_RULES, RESUME_COUNTDOWN_MS, STAGE_CLEAR_MS, type ActionPayload } from "../server/protocol.ts";

let ids = 0;
function setup(opts: { tutorial?: boolean; seed?: number } = {}) {
  const g = new HiddenWorldGame({ randomSeed: () => opts.seed ?? 1234, newId: () => `p${++ids}` });
  let now = 0;
  g.setRoles({ operator: true, decoder: true }, now);
  g.control({ action: "setTutorial", tutorial: opts.tutorial ?? false }, now);
  const at = (ms: number) => {
    now += ms;
    g.advance(now);
    return now;
  };
  let cmd = 0;
  const act = (role: string, action: ActionPayload["action"], target?: string | number, extra: Partial<ActionPayload> = {}) =>
    g.action(role, { commandId: `c${++cmd}`, puzzleId: g.publicFor("operator", now).puzzleId ?? "", action, ...(target !== undefined ? { target } : {}), ...extra }, now);
  /** 今の問題を正解の操作列で解く。 */
  const solve = () => {
    for (const step of g.currentPuzzle!.solution()) expect(act("operator", step.action as ActionPayload["action"], step.target)).toMatchObject({ accepted: true });
  };
  return { g, at, act, solve, now: () => now };
}

describe("ゲーム進行", () => {
  it("100 seedで本編3問を連続クリアし、結果までseedを公開しない", () => {
    for (let seed = 1; seed <= 100; seed++) {
      const { g, at, solve, now } = setup({ seed });
      expect(g.control({ action: "start" }, now()).ok).toBe(true);
      for (const stage of [1, 2, 3]) {
        expect(g.currentStage).toBe(stage);
        expect(JSON.stringify(g.publicFor("operator", now()))).not.toContain('"seed"');
        solve();
        at(STAGE_CLEAR_MS);
      }
      expect(g.publicFor("operator", now()).result).toMatchObject({ outcome: "escaped", seed });
    }
  });

  it("Decoder がいないと開始できない", () => {
    const g = new HiddenWorldGame();
    g.setRoles({ operator: true, decoder: false }, 0);
    expect(g.control({ action: "start" }, 0).ok).toBe(false);
  });

  it("チュートリアル → 3 ステージ → 脱出 → 結果（seed は結果でだけ公開）", () => {
    const { g, at, solve, now } = setup({ tutorial: true, seed: 99 });
    expect(g.control({ action: "start" }, now()).ok).toBe(true);
    expect(g.currentPhase).toBe("TUTORIAL");
    expect(JSON.stringify(g.publicFor("operator", now()))).not.toContain('"seed"');
    const limit = DIFFICULTY_RULES.normal.timeLimitSec * 1000;
    at(5000);
    expect(g.publicFor("operator", now()).remainingMs).toBe(limit); // チュートリアル中は減らない
    solve();
    expect(g.currentPhase).toBe("STAGE_CLEAR");
    at(STAGE_CLEAR_MS);
    for (const stage of [1, 2, 3]) {
      expect(g.currentPhase).toBe("STAGE");
      expect(g.currentStage).toBe(stage);
      solve();
      at(STAGE_CLEAR_MS);
    }
    const s = g.publicFor("operator", now());
    expect(s.phase).toBe("RESULT");
    expect(s.result).toMatchObject({ outcome: "escaped", stagesCleared: 3, mistakes: 0, hintsUsed: 0, seed: 99, rank: "S" });
    expect(s.result!.score).toBeGreaterThan(3000);
  });

  it("誤操作で 10 秒減り、時間切れでゲームオーバー", () => {
    const { g, at, act, now } = setup();
    g.control({ action: "start" }, now());
    const p = g.currentPuzzle!;
    const before = g.publicFor("operator", now()).remainingMs;
    const pub = p.publicView();
    if (pub.kind !== "wiring") throw new Error("1 面は配線");
    const wrong = pub.terminals.find((t) => t.glyph !== p.solution().map((s) => pub.terminals[s.target as number]!.glyph)[0])!;
    expect(act("operator", "connect", wrong.index)).toMatchObject({ accepted: true, consequence: "mistake" });
    const after = g.publicFor("operator", now());
    expect(before - after.remainingMs).toBe(10_000);
    expect(after.mistakes).toBe(1);
    at(DIFFICULTY_RULES.normal.timeLimitSec * 1000);
    const end = g.publicFor("operator", now());
    expect(end.phase).toBe("RESULT");
    expect(end.result).toMatchObject({ outcome: "timeout", rank: "C", stagesCleared: 0 });
  });

  it("再挑戦は同じ seed、新しい問題は別の seed", () => {
    const seeds = [5, 6];
    const g = new HiddenWorldGame({ randomSeed: () => seeds.shift() ?? 7 });
    g.setRoles({ operator: true, decoder: true }, 0);
    g.control({ action: "setTutorial", tutorial: false }, 0);
    g.control({ action: "start" }, 0);
    const first = JSON.stringify(g.secretFor()!.privatePayload);
    g.control({ action: "abort" }, 1);
    expect(g.publicFor("operator", 1).result).toMatchObject({ outcome: "aborted", seed: 5 });
    expect(g.control({ action: "retry" }, 2).ok).toBe(true);
    expect(JSON.stringify(g.secretFor()!.privatePayload)).toBe(first);
    g.control({ action: "abort" }, 3);
    g.control({ action: "newGame" }, 4);
    expect(JSON.stringify(g.secretFor()!.privatePayload)).not.toBe(first);
  });

  it("切断で一時停止し時間が止まる。そろうと秒読み後に再開", () => {
    const { g, at, act, now } = setup();
    g.control({ action: "start" }, now());
    at(1000);
    const r0 = g.publicFor("operator", now()).remainingMs;
    g.setRoles({ operator: true, decoder: false }, now());
    expect(g.publicFor("operator", now())).toMatchObject({ paused: true, pauseReason: "Decoderの接続が切れました" });
    at(20_000);
    expect(g.publicFor("operator", now()).remainingMs).toBe(r0);
    expect(act("operator", "connect", 0)).toMatchObject({ accepted: false, reason: "PAUSED" });
    g.setRoles({ operator: true, decoder: true }, now());
    expect(g.publicFor("operator", now()).resumeInMs).toBe(RESUME_COUNTDOWN_MS);
    at(RESUME_COUNTDOWN_MS);
    expect(g.paused).toBe(false);
    at(1000);
    expect(g.publicFor("operator", now()).remainingMs).toBe(r0 - 1000);
  });

  it("古い問題・古いリビジョン・役割違いの入力を拒否する", () => {
    const { g, act, now } = setup();
    g.control({ action: "start" }, now());
    expect(act("operator", "connect", 0, { puzzleId: "old" })).toMatchObject({ accepted: false, reason: "STALE_PUZZLE" });
    const rev = g.publicFor("operator", now()).revision;
    expect(act("operator", "connect", 0, { expectedRevision: rev - 1 })).toMatchObject({ accepted: false, reason: "REVISION_MISMATCH" });
    expect(act("decoder", "connect", 0)).toMatchObject({ accepted: false, reason: "ROLE_DENIED" });
    expect(act("operator", "hint")).toMatchObject({ accepted: false, reason: "ROLE_DENIED" });
    expect(act("operator", "explode" as never)).toMatchObject({ accepted: false, reason: "SCHEMA" });
  });

  it("Decoder のページ切替・合図・ヒント（上限あり）", () => {
    const { g, act, now } = setup();
    g.control({ action: "setDifficulty", difficulty: "hard" }, now());
    g.control({ action: "start" }, now());
    const pages = g.secretFor()!.pageCount;
    expect(act("decoder", "page", pages - 1)).toMatchObject({ accepted: true });
    expect(g.secretFor()!.hintPage).toBe(pages - 1);
    expect(g.publicFor("operator", now()).decoderPage).toEqual({ page: pages - 1, pageCount: pages });
    expect(act("decoder", "page", pages)).toMatchObject({ accepted: false, reason: "OUT_OF_RANGE" });
    expect(act("decoder", "mark", "○")).toMatchObject({ accepted: true });
    expect(g.publicFor("operator", now()).mark).toMatchObject({ target: "○" });
    expect(act("decoder", "hint")).toMatchObject({ accepted: true });
    expect(g.secretFor()!.hints).toHaveLength(1);
    expect(act("decoder", "hint")).toMatchObject({ accepted: false, reason: "NO_HINTS" }); // hard は 1 回
    expect(g.publicFor("operator", now()).hintsUsed).toBe(1);
  });

  it("Decoder 宛ての公開状態には操作盤の詳細を入れない", () => {
    const { g, now } = setup();
    g.control({ action: "start" }, now());
    expect(g.publicFor("decoder", now()).publicObjects).toBeNull();
    expect(g.publicFor("decoder", now()).progress).toMatchObject({ kind: "wiring" });
    expect(g.publicFor("operator", now()).publicObjects).toMatchObject({ kind: "wiring" });
  });
});

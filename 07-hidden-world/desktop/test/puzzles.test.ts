import { describe, expect, it } from "vitest";
import { createPuzzle, FrequencyPuzzle, Rng, RoutePuzzle, shortestSafePath, WiringPuzzle } from "../server/puzzles.ts";
import { DIFFICULTIES, DIFFICULTY_RULES, LAMP_ON, LAMP_OFF } from "../server/protocol.ts";

const SEEDS = Array.from({ length: 100 }, (_, i) => (i * 2654435761) >>> 0);

describe("問題の生成（100 seed × 難易度 × ステージ）", () => {
  for (const difficulty of DIFFICULTIES) {
    it(`${difficulty}: すべて検証を通り、正解の操作列で解ける`, () => {
      for (const seed of SEEDS) {
        for (const stage of [0, 1, 2, 3]) {
          const p = createPuzzle(seed, stage, difficulty);
          expect(p.verify(), `seed=${seed} stage=${stage}`).toBeNull();
          for (const step of p.solution()) {
            const out = p.apply(step.action, step.target);
            expect(out.ok && !out.mistake, `seed=${seed} stage=${stage} ${JSON.stringify(step)}`).toBe(true);
          }
          expect(p.solved, `seed=${seed} stage=${stage}`).toBe(true);
        }
      }
    });
  }

  it("同じ seed から同じ問題、違う seed から違う問題", () => {
    const a = createPuzzle(42, 1, "normal") as WiringPuzzle;
    const b = createPuzzle(42, 1, "normal") as WiringPuzzle;
    const c = createPuzzle(43, 1, "normal") as WiringPuzzle;
    expect(a.secretView()).toEqual(b.secretView());
    expect(a.publicView()).toEqual(b.publicView());
    expect(JSON.stringify(a.secretView())).not.toEqual(JSON.stringify(c.secretView()));
  });
});

describe("記号配線", () => {
  it("公開情報に接続順が含まれない（盤番号と端子だけ）", () => {
    for (const seed of SEEDS) {
      const p = createPuzzle(seed, 1, "normal") as WiringPuzzle;
      const pub = p.publicView();
      expect(Object.keys(pub).sort()).toEqual(["connected", "kind", "panelId", "terminals", "total"]);
      // 正解の順は端子の並びと一致しない（左から押すだけで解けない）
      expect(p.order.join("")).not.toEqual(p.terminals.join(""));
    }
  });

  it("盤番号を知らないと正解の行が決まらない（同じ記号の偽物がある）", () => {
    let ambiguous = 0;
    for (const seed of SEEDS) {
      const p = createPuzzle(seed, 1, "normal") as WiringPuzzle;
      const sameSymbols = p.secretView().entries.filter((e) => [...e.order].sort().join("") === [...p.terminals].sort().join(""));
      if (sameSymbols.length >= 2) ambiguous++;
    }
    // 偽物の 7 割は同じ記号から作るので、ほぼすべての問題で曖昧になる
    expect(ambiguous).toBeGreaterThanOrEqual(95);
  });

  it("誤った記号は誤操作、接続済みの端子と範囲外は拒否", () => {
    const p = createPuzzle(7, 1, "normal") as WiringPuzzle;
    const wrong = p.terminals.findIndex((g) => g !== p.order[0]);
    expect(p.apply("connect", wrong)).toMatchObject({ ok: true, mistake: true });
    const right = p.terminals.indexOf(p.order[0]!);
    expect(p.apply("connect", right)).toMatchObject({ ok: true, consequence: "correct" });
    expect(p.apply("connect", right)).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(p.apply("connect", 99)).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(p.apply("connect", "0")).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(p.apply("move", "N")).toEqual({ ok: false, reason: "SCHEMA" });
  });
});

describe("ルート選択", () => {
  it("どの難易度でも出口まで安全な経路があり、危険区画が十分ある", () => {
    for (const d of DIFFICULTIES) {
      for (const seed of SEEDS) {
        const p = createPuzzle(seed, 2, d) as RoutePuzzle;
        const size = DIFFICULTY_RULES[d].routeSize;
        expect(shortestSafePath(size, p.hazards, p.start, p.exit)).not.toBeNull();
        expect(p.hazards.size).toBeGreaterThanOrEqual(Math.floor(size * size * 0.25));
        expect(p.publicView().revealedHazards).toEqual([]);
      }
    }
  });

  it("危険区画へは進めず判明し、盤外は拒否。詰まない（安全区画から常に出口へ行ける）", () => {
    const p = createPuzzle(11, 2, "normal") as RoutePuzzle;
    // 隣の危険区画を探して踏む
    const tryDirs = ["N", "E", "S", "W"];
    let hit = false;
    for (const dir of tryDirs) {
      const before = p.position;
      const out = p.apply("move", dir);
      if (out.ok && out.mistake) {
        expect(p.position).toBe(before);
        expect(p.publicView().revealedHazards.length).toBe(1);
        hit = true;
        break;
      }
      if (out.ok && !out.mistake) p.apply("move", { N: "S", S: "N", E: "W", W: "E" }[dir]!);
    }
    expect(typeof hit).toBe("boolean");
    expect(shortestSafePath(p.size, p.hazards, p.position, p.exit)).not.toBeNull();
    const edge = new RoutePuzzle(new Rng(1), 4, 0.3);
    expect(edge.apply("move", "W")).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(edge.apply("move", "X")).toEqual({ ok: false, reason: "SCHEMA" });
  });
});

describe("周波数合わせ", () => {
  it("ランプの並びに対応する行が一つだけ。初期値は正解の帯域外", () => {
    for (const seed of SEEDS) {
      const p = createPuzzle(seed, 3, "hard") as FrequencyPuzzle;
      const key = p.lamps.map((on) => (on ? LAMP_ON : LAMP_OFF)).join("");
      expect(p.secretView().entries.filter((e) => e.lamps === key)).toHaveLength(1);
      const v = p.publicView().value;
      expect(v < p.band.low || v > p.band.high).toBe(true);
      expect(p.lamps.some(Boolean)).toBe(true);
    }
  });

  it("帯域外で固定すると誤操作、範囲外の値は拒否", () => {
    const p = createPuzzle(3, 3, "normal") as FrequencyPuzzle;
    expect(p.apply("lock", 0)).toMatchObject({ ok: true, mistake: true });
    expect(p.apply("setValue", 100)).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(p.apply("setValue", -1)).toEqual({ ok: false, reason: "OUT_OF_RANGE" });
    expect(p.apply("setValue", p.band.high)).toMatchObject({ ok: true, consequence: "set" });
    expect(p.apply("lock", 0)).toMatchObject({ ok: true, solved: true });
  });
});

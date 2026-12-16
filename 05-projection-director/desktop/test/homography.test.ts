import { describe, expect, it } from "vitest";
import {
  UNIT_SQUARE,
  applyHomography,
  computeHomography,
  defaultLimits,
  fullFrame,
  invert,
  quadMatrix,
  validateQuad,
} from "../server/homography.ts";
import type { PointPx } from "../server/protocol.ts";

const W = 1920;
const H = 1080;
const lim = defaultLimits(W, H);

/** 単位正方形の点を出力画素へ写したときの、期待値との最大誤差 px。 */
function maxCornerErrorPx(q: PointPx[]): number {
  const m = quadMatrix(q, W, H);
  let worst = 0;
  for (let i = 0; i < 4; i++) {
    const p = applyHomography(m, UNIT_SQUARE[i]!);
    worst = Math.max(worst, Math.abs(p.x * W - q[i]!.x), Math.abs(p.y * H - q[i]!.y));
  }
  return worst;
}

/** 逆変換で出力画素→単位正方形へ戻したときの、4 隅の誤差（単位正方形を出力幅に換算した px）。 */
function maxInverseErrorPx(q: PointPx[]): number {
  const inv = invert(quadMatrix(q, W, H))!;
  let worst = 0;
  for (let i = 0; i < 4; i++) {
    const u = applyHomography(inv, { x: q[i]!.x / W, y: q[i]!.y / H });
    worst = Math.max(worst, Math.abs(u.x - UNIT_SQUARE[i]!.x) * W, Math.abs(u.y - UNIT_SQUARE[i]!.y) * H);
  }
  return worst;
}

// 決定的な乱数（mulberry32）
function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

describe("射影変換", () => {
  const cases: Record<string, PointPx[]> = {
    恒等: fullFrame(W, H),
    台形: [{ x: 300, y: 80 }, { x: 1620, y: 80 }, { x: 1900, y: 1060 }, { x: 20, y: 1060 }],
    極端な凸: [{ x: -400, y: -200 }, { x: 1500, y: 900 }, { x: 1580, y: 1000 }, { x: 0, y: 1300 }],
    はみ出し許容内: [{ x: -480, y: -270 }, { x: 2400, y: -270 }, { x: 2400, y: 1350 }, { x: -480, y: 1350 }],
  };
  for (const [name, q] of Object.entries(cases)) {
    it(`${name}: 検証に通り、4 隅の誤差が 1px 未満（順・逆）`, () => {
      expect(validateQuad(q, lim)).toBeNull();
      expect(maxCornerErrorPx(q)).toBeLessThan(1);
      expect(maxInverseErrorPx(q)).toBeLessThan(1);
    });
  }

  it("恒等変換は単位行列", () => {
    const m = quadMatrix(fullFrame(W, H), W, H);
    [1, 0, 0, 0, 1, 0, 0, 0, 1].forEach((v, i) => expect(m[i]).toBeCloseTo(v, 12));
  });

  it("中心も射影として正しく写る（台形の対角線の交点）", () => {
    const q = cases.台形!;
    const m = quadMatrix(q, W, H);
    const c = applyHomography(m, { x: 0.5, y: 0.5 });
    // 対角線 q0-q2 と q1-q3 の交点
    const [a, b, d, e] = [q[0]!, q[2]!, q[1]!, q[3]!];
    const t = ((d.x - a.x) * (e.y - d.y) - (d.y - a.y) * (e.x - d.x)) / ((b.x - a.x) * (e.y - d.y) - (b.y - a.y) * (e.x - d.x));
    expect(Math.abs(c.x * W - (a.x + t * (b.x - a.x)))).toBeLessThan(0.01);
    expect(Math.abs(c.y * H - (a.y + t * (b.y - a.y)))).toBeLessThan(0.01);
  });

  it("ランダムな有効形状 1000 個で 4 隅の誤差 1px 未満", () => {
    const r = rng(5);
    let tested = 0;
    for (let i = 0; i < 50000 && tested < 1000; i++) {
      const q = fullFrame(W, H).map((p) => ({ x: Math.round(p.x + (r() - 0.5) * W * 0.9), y: Math.round(p.y + (r() - 0.5) * H * 0.9) }));
      if (validateQuad(q, lim)) continue;
      tested++;
      expect(maxCornerErrorPx(q)).toBeLessThan(1);
      expect(maxInverseErrorPx(q)).toBeLessThan(1);
    }
    expect(tested).toBe(1000);
  });

  it("退化した点（3 点が一直線）では逆変換が無い", () => {
    const m = computeHomography(UNIT_SQUARE, [{ x: 0, y: 0 }, { x: 1, y: 0 }, { x: 2, y: 0 }, { x: 0, y: 1 }]);
    expect(m === null || invert(m) === null).toBe(true);
  });
});

describe("不正な形状の拒否", () => {
  it("種類ごとに理由を返す", () => {
    expect(validateQuad([{ x: 0, y: 0 }, { x: W, y: H }, { x: W, y: 0 }, { x: 0, y: H }], lim)).toBe("SELF_INTERSECTING");
    expect(validateQuad([{ x: 0, y: 0 }, { x: W, y: 0 }, { x: 900, y: 300 }, { x: 0, y: H }], lim)).toBe("NOT_CONVEX");
    expect(validateQuad([{ x: 0, y: 0 }, { x: 200, y: 0 }, { x: 200, y: 100 }, { x: 0, y: 100 }], lim)).toBe("TOO_SMALL");
    expect(validateQuad([{ x: 0, y: 0 }, { x: 5, y: 0 }, { x: W, y: H }, { x: 0, y: H }], lim)).toBe("EDGE_TOO_SHORT");
    expect(validateQuad([{ x: 0, y: 0 }, { x: W, y: 0 }, { x: W, y: H }, { x: Number.NaN, y: H }], lim)).toBe("NOT_FINITE");
    expect(validateQuad([{ x: 0, y: 0 }, { x: W * 2, y: 0 }, { x: W, y: H }, { x: 0, y: H }], lim)).toBe("OUT_OF_BOUNDS");
    // 裏返し（反時計回り）
    expect(validateQuad([...fullFrame(W, H)].reverse(), lim)).toBe("NOT_CONVEX");
    // 一直線（面積 0）
    expect(validateQuad([{ x: 0, y: 0 }, { x: W / 2, y: 0 }, { x: W, y: 0 }, { x: 0, y: H }], lim)).not.toBeNull();
  });

  it("不正な形状 100 ケースを例外なくすべて拒否する", () => {
    const r = rng(42);
    const bad: PointPx[][] = [];
    const base = () => fullFrame(W, H).map((p) => ({ ...p }));
    while (bad.length < 100) {
      const q = base();
      const k = bad.length % 6;
      if (k === 0) [q[1], q[2]] = [q[2]!, q[1]!]; // 交差
      if (k === 1) q[2] = { x: W * (0.2 + r() * 0.2), y: H * (0.2 + r() * 0.2) }; // 凹み
      if (k === 2) q.forEach((p) => { p.x = p.x * 0.05 + 10; p.y = p.y * 0.05 + 10; }); // 小さすぎる
      if (k === 3) q[Math.floor(r() * 4)] = { x: [Number.NaN, Infinity, -Infinity][Math.floor(r() * 3)]!, y: 0 }; // 数値でない
      if (k === 4) q[Math.floor(r() * 4)]!.x += W * (1 + r()); // 範囲外
      if (k === 5) q.reverse(); // 裏返し
      bad.push(q);
    }
    for (const q of bad) expect(() => validateQuad(q, lim)).not.toThrow();
    expect(bad.filter((q) => validateQuad(q, lim) === null)).toEqual([]);
  });
});

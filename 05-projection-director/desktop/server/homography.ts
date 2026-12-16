// 4 点による 2D 射影変換（homography）と四角形の検証。サーバー・操作パネル・投影ウィンドウで共通に使う（DOM・Node に依存しない）。
import type { PointPx } from "./protocol.ts";

/** 行優先の 3×3 行列。 */
export type Mat3 = [number, number, number, number, number, number, number, number, number];

export const UNIT_SQUARE: readonly PointPx[] = [
  { x: 0, y: 0 },
  { x: 1, y: 0 },
  { x: 1, y: 1 },
  { x: 0, y: 1 },
];

/**
 * src の 4 点を dst の 4 点へ写す射影変換を求める（h33=1 とした 8 元連立方程式を部分ピボット付きの消去法で解く）。
 * 退化していて解けないときは null。
 */
export function computeHomography(src: readonly PointPx[], dst: readonly PointPx[]): Mat3 | null {
  if (src.length !== 4 || dst.length !== 4) return null;
  const a: number[][] = [];
  for (let i = 0; i < 4; i++) {
    const { x, y } = src[i]!;
    const { x: u, y: v } = dst[i]!;
    a.push([x, y, 1, 0, 0, 0, -u * x, -u * y, u]);
    a.push([0, 0, 0, x, y, 1, -v * x, -v * y, v]);
  }
  const n = 8;
  for (let col = 0; col < n; col++) {
    let pivot = col;
    for (let r = col + 1; r < n; r++) if (Math.abs(a[r]![col]!) > Math.abs(a[pivot]![col]!)) pivot = r;
    if (Math.abs(a[pivot]![col]!) < 1e-12) return null;
    [a[col], a[pivot]] = [a[pivot]!, a[col]!];
    const row = a[col]!;
    for (let r = 0; r < n; r++) {
      if (r === col) continue;
      const f = a[r]![col]! / row[col]!;
      if (f === 0) continue;
      for (let c = col; c <= n; c++) a[r]![c]! -= f * row[c]!;
    }
  }
  const h = a.map((row, i) => row[n]! / row[i]!);
  const m: Mat3 = [h[0]!, h[1]!, h[2]!, h[3]!, h[4]!, h[5]!, h[6]!, h[7]!, 1];
  return m.every(Number.isFinite) ? m : null;
}

export function applyHomography(m: Mat3, p: PointPx): PointPx {
  const w = m[6] * p.x + m[7] * p.y + m[8];
  return { x: (m[0] * p.x + m[1] * p.y + m[2]) / w, y: (m[3] * p.x + m[4] * p.y + m[5]) / w };
}

export function determinant(m: Mat3): number {
  return m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
}

export function invert(m: Mat3): Mat3 | null {
  const det = determinant(m);
  if (!Number.isFinite(det) || Math.abs(det) < 1e-12) return null;
  const inv: Mat3 = [
    (m[4] * m[8] - m[5] * m[7]) / det,
    (m[2] * m[7] - m[1] * m[8]) / det,
    (m[1] * m[5] - m[2] * m[4]) / det,
    (m[5] * m[6] - m[3] * m[8]) / det,
    (m[0] * m[8] - m[2] * m[6]) / det,
    (m[2] * m[3] - m[0] * m[5]) / det,
    (m[3] * m[7] - m[4] * m[6]) / det,
    (m[1] * m[6] - m[0] * m[7]) / det,
    (m[0] * m[4] - m[1] * m[3]) / det,
  ];
  return inv.every(Number.isFinite) ? inv : null;
}

const cross = (o: PointPx, a: PointPx, b: PointPx) => (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x);

/** 符号付き面積（画面座標で時計回りが正）。 */
export function signedArea(q: readonly PointPx[]): number {
  let s = 0;
  for (let i = 0; i < q.length; i++) {
    const a = q[i]!;
    const b = q[(i + 1) % q.length]!;
    s += a.x * b.y - b.x * a.y;
  }
  return s / 2;
}

export type QuadIssue = "NOT_FINITE" | "OUT_OF_BOUNDS" | "SELF_INTERSECTING" | "NOT_CONVEX" | "TOO_SMALL" | "EDGE_TOO_SHORT" | "SINGULAR";

export const QUAD_ISSUE_TEXT: Record<QuadIssue, string> = {
  NOT_FINITE: "座標が数値ではありません",
  OUT_OF_BOUNDS: "頂点が安全な範囲の外です",
  SELF_INTERSECTING: "辺が交差しています",
  NOT_CONVEX: "凹んだ形です",
  TOO_SMALL: "面積が小さすぎます",
  EDGE_TOO_SHORT: "辺が短すぎます",
  SINGULAR: "変換が計算できません",
};

export interface QuadLimits {
  width: number;
  height: number;
  /** 出力の外へ置ける量（出力幅・高さに対する割合）。 */
  margin: number;
  /** 出力面積に対する最小面積の割合。 */
  minAreaRatio: number;
  minEdgePx: number;
}

export function defaultLimits(width: number, height: number): QuadLimits {
  return { width, height, margin: 0.25, minAreaRatio: 0.02, minEdgePx: 16 };
}

function segmentsIntersect(p1: PointPx, p2: PointPx, p3: PointPx, p4: PointPx): boolean {
  const d1 = cross(p3, p4, p1);
  const d2 = cross(p3, p4, p2);
  const d3 = cross(p1, p2, p3);
  const d4 = cross(p1, p2, p4);
  return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
}

/**
 * 投影に使える四角形か（出力画素座標で判定）。問題が無ければ null。
 * 頂点の並びは 左上・右上・右下・左下（画面座標で時計回り）を前提にし、裏返った形も拒否する。
 */
export function validateQuad(q: readonly PointPx[], lim: QuadLimits): QuadIssue | null {
  if (q.length !== 4 || q.some((p) => !Number.isFinite(p.x) || !Number.isFinite(p.y))) return "NOT_FINITE";
  const mx = lim.width * lim.margin;
  const my = lim.height * lim.margin;
  if (q.some((p) => p.x < -mx || p.x > lim.width + mx || p.y < -my || p.y > lim.height + my)) return "OUT_OF_BOUNDS";
  // 対辺どうしの交差（蝶ネクタイ形）
  if (segmentsIntersect(q[0]!, q[1]!, q[2]!, q[3]!) || segmentsIntersect(q[1]!, q[2]!, q[3]!, q[0]!)) return "SELF_INTERSECTING";
  for (let i = 0; i < 4; i++) {
    const a = q[i]!;
    const b = q[(i + 1) % 4]!;
    if (Math.hypot(b.x - a.x, b.y - a.y) < lim.minEdgePx) return "EDGE_TOO_SHORT";
  }
  // すべての角で曲がる向きが同じ（時計回り）であること。0 は一直線（退化）
  for (let i = 0; i < 4; i++) {
    if (cross(q[i]!, q[(i + 1) % 4]!, q[(i + 2) % 4]!) <= 0) return "NOT_CONVEX";
  }
  if (signedArea(q) < lim.width * lim.height * lim.minAreaRatio) return "TOO_SMALL";
  const norm = q.map((p) => ({ x: p.x / lim.width, y: p.y / lim.height }));
  const m = computeHomography(UNIT_SQUARE, norm);
  if (!m || !invert(m)) return "SINGULAR";
  // 求めた変換が 4 隅を本当に写すこと（数値誤差の確認、出力画素で 0.01px 未満）
  for (let i = 0; i < 4; i++) {
    const p = applyHomography(m, UNIT_SQUARE[i]!);
    if (!Number.isFinite(p.x) || Math.abs(p.x * lim.width - q[i]!.x) > 0.01 || Math.abs(p.y * lim.height - q[i]!.y) > 0.01) return "SINGULAR";
  }
  return null;
}

/** 単位正方形→正規化出力座標の変換。検証済みの四角形に使う。 */
export function quadMatrix(cornersPx: readonly PointPx[], width: number, height: number): Mat3 {
  const m = computeHomography(UNIT_SQUARE, cornersPx.map((p) => ({ x: p.x / width, y: p.y / height })));
  if (!m) throw new Error("検証済みでない四角形です");
  return m;
}

/** 既定の四角形（出力いっぱい）。 */
export function fullFrame(width: number, height: number): PointPx[] {
  return [
    { x: 0, y: 0 },
    { x: width, y: 0 },
    { x: width, y: height },
    { x: 0, y: height },
  ];
}

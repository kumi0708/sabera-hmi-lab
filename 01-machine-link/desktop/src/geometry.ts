// 生産セルの配置（ワールド座標, 単位 m 相当）。描画とテストで共有する純粋関数だけを置く。
// x: 右, z: 手前, y: 上。コンベア(西→東) → 回転台(90°向きを変える) → 検査ゲート(北→南) → 排出。

export const BELT_Y = 0.55;
export const CONVEYOR = { x0: -7, x1: -1.2, z: 0 } as const;
export const TURNTABLE = { cx: 0, cz: 0, r: 0.8, radius: 1.2 } as const;
export const GATE_LINE = { x: 0, z0: 1.2, z1: 5.6, archZ: 3.4 } as const;
export const EXIT = { passZ: 7.6, rejectX: 2.4, rejectZ: 6.2 } as const;

export interface Vec3 {
  x: number;
  y: number;
  z: number;
}

const clamp01 = (v: number) => Math.min(1, Math.max(0, v));

/** 品物の位置。stage と progress はサーバーの CellItem と同じ意味。 */
export function itemPosition(stage: number, progress: number, verdict: "pass" | "reject" | null): Vec3 {
  const p = clamp01(progress);
  switch (stage) {
    case 0:
      return { x: CONVEYOR.x0 + (CONVEYOR.x1 - CONVEYOR.x0) * p, y: BELT_Y, z: CONVEYOR.z };
    case 1: {
      // 回転台の上で西から南へ 90°回る
      const th = Math.PI - (p * Math.PI) / 2;
      return { x: TURNTABLE.cx + TURNTABLE.r * Math.cos(th), y: BELT_Y, z: TURNTABLE.cz + TURNTABLE.r * Math.sin(th) };
    }
    case 2:
      return { x: GATE_LINE.x, y: BELT_Y, z: GATE_LINE.z0 + (GATE_LINE.z1 - GATE_LINE.z0) * p };
    default:
      if (verdict === "reject") {
        return { x: GATE_LINE.x + (EXIT.rejectX - GATE_LINE.x) * p, y: BELT_Y - 0.25 * p, z: GATE_LINE.z1 + (EXIT.rejectZ - GATE_LINE.z1) * p };
      }
      return { x: GATE_LINE.x, y: BELT_Y - 0.2 * p, z: GATE_LINE.z1 + (EXIT.passZ - GATE_LINE.z1) * p };
  }
}

/** 品物の向き（y 軸回転, rad）。回転台の上では台と一緒に回る。 */
export function itemYaw(stage: number, progress: number): number {
  if (stage === 0) return 0;
  if (stage === 1) return -(clamp01(progress) * Math.PI) / 2;
  return -Math.PI / 2;
}

/** 補間: 前回位置から目標へ指数的に寄せる。dt が大きくても行き過ぎない。 */
export function approach(current: number, target: number, dtMs: number, timeConstantMs = 60): number {
  const k = 1 - Math.exp(-Math.max(0, dtMs) / timeConstantMs);
  return current + (target - current) * k;
}

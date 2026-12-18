import type { SignalFrame, SignalPhase } from "./protocol.ts";

/** 1交差点の信号サイクルシミュレーター（研究用）。
 * 安全上の理由から、実交通制御システムとは一切連携しない。
 */
export class IntersectionSimulator {
  private frameCount = 0;
  private phaseIndex = 0;
  private phaseElapsedMs = 0;

  // RED 30s / TRANSITION 3s / GREEN 25s / TRANSITION 3s のサイクル
  private readonly cycle: Array<{ phase: SignalPhase; durationMs: number }> = [
    { phase: "RED", durationMs: 30_000 },
    { phase: "TRANSITION", durationMs: 3_000 },
    { phase: "GREEN", durationMs: 25_000 },
    { phase: "TRANSITION", durationMs: 3_000 },
  ];

  constructor(
    readonly intersectionId: string,
    private clock: () => number,
    offsetMs = 0,
  ) {
    this.phaseElapsedMs = ((offsetMs % this.totalCycleMs()) + this.totalCycleMs()) % this.totalCycleMs();
    this.syncPhaseIndex();
  }

  private totalCycleMs() {
    return this.cycle.reduce((s, c) => s + c.durationMs, 0);
  }

  private syncPhaseIndex() {
    this.phaseIndex = 0;
    for (const phase of this.cycle) {
      if (this.phaseElapsedMs < phase.durationMs) return;
      this.phaseElapsedMs -= phase.durationMs;
      this.phaseIndex++;
    }
    this.phaseIndex = 0;
  }

  tick(deltaMs: number): SignalFrame {
    if (!Number.isFinite(deltaMs) || deltaMs < 0) throw new RangeError("deltaMs");
    this.phaseElapsedMs = (this.phaseElapsedMs + deltaMs) % this.totalCycleMs();
    while (this.phaseElapsedMs >= this.cycle[this.phaseIndex]!.durationMs) {
      this.phaseElapsedMs -= this.cycle[this.phaseIndex]!.durationMs;
      this.phaseIndex = (this.phaseIndex + 1) % this.cycle.length;
    }
    const now = this.clock();
    return {
      frameId: `${this.intersectionId}_${++this.frameCount}`,
      intersectionId: this.intersectionId,
      phase: this.cycle[this.phaseIndex]!.phase,
      timestampMs: now,
      sourceMode: "SIM",
    };
  }

  currentPhase(): SignalPhase {
    return this.cycle[this.phaseIndex]!.phase;
  }
}

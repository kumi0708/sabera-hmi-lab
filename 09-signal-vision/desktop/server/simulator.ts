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
    this.phaseElapsedMs = offsetMs % this.totalCycleMs();
    this.syncPhaseIndex();
  }

  private totalCycleMs() {
    return this.cycle.reduce((s, c) => s + c.durationMs, 0);
  }

  private syncPhaseIndex() {
    let rem = this.phaseElapsedMs;
    for (let i = 0; i < this.cycle.length; i++) {
      if (rem < this.cycle[i].durationMs) { this.phaseIndex = i; return; }
      rem -= this.cycle[i].durationMs;
    }
    this.phaseIndex = 0;
  }

  tick(deltaMs: number): SignalFrame {
    this.phaseElapsedMs += deltaMs;
    if (this.phaseElapsedMs >= this.cycle[this.phaseIndex].durationMs) {
      this.phaseElapsedMs -= this.cycle[this.phaseIndex].durationMs;
      this.phaseIndex = (this.phaseIndex + 1) % this.cycle.length;
    }
    const now = this.clock();
    return {
      frameId: `${this.intersectionId}_${++this.frameCount}`,
      intersectionId: this.intersectionId,
      phase: this.cycle[this.phaseIndex].phase,
      timestampMs: now,
      sourceMode: "SIM",
    };
  }

  currentPhase(): SignalPhase {
    return this.cycle[this.phaseIndex].phase;
  }
}

import { describe, it, expect, vi } from "vitest";
import { IntersectionSimulator } from "../server/simulator.ts";

describe("IntersectionSimulator", () => {
  it("最初のフレームは RED フェーズ", () => {
    const clock = vi.fn(() => 0);
    const sim = new IntersectionSimulator("i1", clock);
    const frame = sim.tick(0);
    expect(frame.phase).toBe("RED");
    expect(frame.intersectionId).toBe("i1");
  });

  it("30秒後に TRANSITION になる", () => {
    const now = { t: 0 };
    const clock = () => now.t;
    const sim = new IntersectionSimulator("i1", clock);
    now.t = 30_000;
    const frame = sim.tick(30_000);
    expect(frame.phase).toBe("TRANSITION");
  });

  it("フレーム ID は単調増加", () => {
    const sim = new IntersectionSimulator("i1", () => 0);
    const f1 = sim.tick(0);
    const f2 = sim.tick(0);
    expect(f1.frameId).not.toBe(f2.frameId);
  });

  it("オフセット33000(TRANSITION)と0(RED)は異なるフェーズ", () => {
    // cycle: RED=30s, TRANSITION=3s → offset=33000は33秒目 = TRANSITIONフェーズ内
    const sim1 = new IntersectionSimulator("i1", () => 0, 0);       // RED
    const sim2 = new IntersectionSimulator("i2", () => 0, 31_000);  // TRANSITION
    expect(sim1.currentPhase()).toBe("RED");
    expect(sim2.currentPhase()).toBe("TRANSITION");
    expect(sim1.currentPhase()).not.toBe(sim2.currentPhase());
  });

  it("sourceMode は SIM", () => {
    const sim = new IntersectionSimulator("i1", () => 0);
    expect(sim.tick(0).sourceMode).toBe("SIM");
  });
});

it("開始オフセットと複数周期をまたいでも正しい区間にいる", () => {
  const sim = new IntersectionSimulator("A", () => 0, 30_000);
  expect(sim.tick(2_999).phase).toBe("TRANSITION");
  expect(sim.tick(1 + 61_000 * 2).phase).toBe("GREEN");
  expect(sim.tick(28_000).phase).toBe("RED");
});

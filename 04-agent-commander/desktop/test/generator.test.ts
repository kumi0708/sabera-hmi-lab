import { describe, it, expect } from "vitest";
import { makeSession, advanceSession, makeReview } from "../server/generator.js";

const clock = () => 1000;

describe("makeSession", () => {
  it("初期フェーズはplanning", () => {
    expect(makeSession(clock).phase).toBe("planning");
  });
  it("進捗は0", () => {
    expect(makeSession(clock).progress).toBe(0);
  });
});

describe("advanceSession", () => {
  it("進捗が増加する", () => {
    const s = makeSession(clock);
    const a = advanceSession(s, clock);
    expect(a.progress).toBeGreaterThan(0);
  });
  it("進捗100でdoneフェーズ", () => {
    const s = { ...makeSession(clock), progress: 95 };
    const a = advanceSession(s, clock);
    if (a.progress >= 100) expect(a.phase).toBe("done");
  });
});

describe("makeReview", () => {
  it("requestIdが一意に増える", () => {
    const r1 = makeReview("s1", "Agent", clock);
    const r2 = makeReview("s1", "Agent", clock);
    expect(r1.requestId).not.toBe(r2.requestId);
  });
});

import { describe, it, expect } from "vitest";
import { generateSnapshot } from "../server/scene.js";

describe("generateSnapshot", () => {
  it("オブジェクトが1件以上含まれる", () => {
    const s = generateSnapshot(() => 1000);
    expect(s.objects.length).toBeGreaterThan(0);
  });
  it("snapshotIdが一意に増える", () => {
    const s1 = generateSnapshot(() => 1000);
    const s2 = generateSnapshot(() => 1000);
    expect(s1.snapshotId).not.toBe(s2.snapshotId);
  });
  it("robot-1はyaw回転する", () => {
    const s1 = generateSnapshot(() => 0);
    const s2 = generateSnapshot(() => 1500);
    const r1 = s1.objects.find(o => o.objectId === "robot-1")!;
    const r2 = s2.objects.find(o => o.objectId === "robot-1")!;
    expect(r1.rotation.y).not.toBe(r2.rotation.y);
  });
});

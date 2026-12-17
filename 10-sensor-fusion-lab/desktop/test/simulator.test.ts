import { describe, it, expect } from "vitest";
import { generateFrame } from "../server/simulator.js";

describe("generateFrame", () => {
  it("必須フィールドを持つフレームを生成する", () => {
    const f = generateFrame(() => 1000);
    expect(f.frameId).toBeTruthy();
    expect(f.accel).toBeDefined();
    expect(f.gyro).toBeDefined();
  });
  it("sourceはsimulator", () => {
    expect(generateFrame(() => 1000).source).toBe("simulator");
  });
  it("重力加速度Zは約9.8", () => {
    const f = generateFrame(() => 0);
    expect(f.accel.z).toBeGreaterThan(9);
  });
  it("frameIdが呼ぶたびに増える", () => {
    const f1 = generateFrame(() => 1000);
    const f2 = generateFrame(() => 1000);
    expect(f1.frameId).not.toBe(f2.frameId);
  });
});

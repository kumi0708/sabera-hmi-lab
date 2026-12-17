import { describe, it, expect } from "vitest";
import type { VjCommand, EffectName } from "../server/protocol.js";

describe("VjCommand型", () => {
  it("必須フィールドを持つオブジェクトを作れる", () => {
    const cmd: VjCommand = { commandId: "c1", effect: "strobe", intensity: 0.5, bpm: 120, timestamp: 1000 };
    expect(cmd.effect).toBe("strobe");
    expect(cmd.intensity).toBe(0.5);
  });
  const effects: EffectName[] = ["strobe","zoom","kaleidoscope","glitch","wave","none"];
  it("6種類のエフェクトがある", () => { expect(effects.length).toBe(6); });
});

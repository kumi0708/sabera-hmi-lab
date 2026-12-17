import { describe, it, expect } from "vitest";
import type { GestureEvent, GestureKind } from "../server/protocol.js";

describe("GestureEvent型", () => {
  it("必須フィールドを持つオブジェクトを作れる", () => {
    const e: GestureEvent = { eventId: "e1", kind: "TAP", confidence: 0.9, timestamp: 1000 };
    expect(e.kind).toBe("TAP");
    expect(e.confidence).toBe(0.9);
  });
  const kinds: GestureKind[] = ["TAP","DOUBLE_TAP","SWIPE_LEFT","SWIPE_RIGHT","SWIPE_UP","SWIPE_DOWN","HOLD"];
  it("7種類のジェスチャー種別がある", () => { expect(kinds.length).toBe(7); });
});

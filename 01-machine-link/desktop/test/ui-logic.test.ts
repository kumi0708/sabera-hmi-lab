import { describe, expect, it } from "vitest";
import { approach, CONVEYOR, GATE_LINE, itemPosition, TURNTABLE } from "../src/geometry.ts";
import { TimelineStore, toCsv } from "../src/timeline.ts";
import type { TimelineEvent } from "../server/protocol.ts";

describe("geometry", () => {
  it("区間の境目で位置がつながる", () => {
    const close = (a: { x: number; z: number }, b: { x: number; z: number }, tol: number) =>
      expect(Math.hypot(a.x - b.x, a.z - b.z)).toBeLessThan(tol);
    // コンベア終端 → 回転台入口（台の縁と載せ位置の差だけ離れる）
    close(itemPosition(0, 1, null), itemPosition(1, 0, null), TURNTABLE.radius - TURNTABLE.r + 1e-6);
    close(itemPosition(1, 1, null), itemPosition(2, 0, null), GATE_LINE.z0 - TURNTABLE.r + 1e-6);
    close(itemPosition(2, 1, "pass"), itemPosition(3, 0, "pass"), 1e-6);
    close(itemPosition(2, 1, "reject"), itemPosition(3, 0, "reject"), 1e-6);
    expect(itemPosition(0, 0, null).x).toBe(CONVEYOR.x0);
  });

  it("合格と不合格で排出先が分かれる", () => {
    expect(itemPosition(3, 1, "reject").x).toBeGreaterThan(itemPosition(3, 1, "pass").x + 1);
  });

  it("approach は行き過ぎない", () => {
    expect(approach(0, 10, 1e6)).toBeCloseTo(10);
    const v = approach(0, 10, 16);
    expect(v).toBeGreaterThan(0);
    expect(v).toBeLessThan(10);
  });
});

const ev = (seq: number, detail = "x", commandId: string | null = null): TimelineEvent => ({
  seq, atServerMs: seq * 10, kind: "STATE", equipmentId: "conveyor", commandId, eventId: null, detail,
});

describe("TimelineStore / CSV", () => {
  it("seq の重複を除き、容量を超えたら古いものから捨てる", () => {
    const t = new TimelineStore(3);
    expect(t.add([ev(1), ev(2)])).toBe(2);
    expect(t.add([ev(2), ev(3), ev(4)])).toBe(2);
    expect(t.all().map((e) => e.seq)).toEqual([2, 3, 4]);
  });

  it("CSV は BOM + ヘッダー + CRLF で、カンマ・引用符・数式を安全に扱う", () => {
    const csv = toCsv([ev(1, 'a,"b"'), ev(2, "=HYPERLINK(1)", "c-1")]);
    expect(csv.startsWith("﻿seq,server_ms,kind")).toBe(true);
    const lines = csv.split("\r\n");
    expect(lines[1]).toBe('1,10.0,STATE,conveyor,,,"a,""b"""');
    expect(lines[2]).toBe(`2,20.0,STATE,conveyor,c-1,,"'=HYPERLINK(1)"`);
    expect(lines.at(-1)).toBe("");
  });
});

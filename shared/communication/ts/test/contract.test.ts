import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { DedupWindow, LatencyWindow, decodeEnvelope, encodeEnvelope } from "../src/envelope.ts";
import { decodeOsc, encodeOsc } from "../src/osc.ts";

const fixtures = JSON.parse(readFileSync(fileURLToPath(new URL("../../fixtures/envelopes.json", import.meta.url)), "utf8"));

describe("契約フィクスチャ（Kotlin と共通）", () => {
  it("valid をすべて受理する", () => {
    for (const m of fixtures.valid) expect(decodeEnvelope(JSON.stringify(m)).ok, JSON.stringify(m)).toBe(true);
  });
  it("invalid をすべて拒否する", () => {
    for (const c of fixtures.invalid) expect(decodeEnvelope(JSON.stringify(c.message)).ok, c.case).toBe(false);
    for (const t of fixtures.invalidText) expect(decodeEnvelope(t).ok).toBe(false);
  });
  it("往復で同じ値になる", () => {
    const e = { v: 1 as const, sessionId: "s", seq: 3, id: "i", type: "x", source: "desktop", sentAtMs: 1, payload: { a: [1, "b"] } };
    const r = decodeEnvelope(encodeEnvelope(e));
    expect(r.ok && r.envelope).toEqual(e);
  });
});

describe("補助", () => {
  it("重複窓は容量を超えたら古い ID を忘れる", () => {
    const d = new DedupWindow(2);
    expect(d.firstTime("a")).toBe(true);
    expect(d.firstTime("a")).toBe(false);
    d.firstTime("b");
    d.firstTime("c");
    expect(d.firstTime("a")).toBe(true);
  });
  it("p50 / p95 は Kotlin と同じ定義", () => {
    const w = new LatencyWindow();
    for (let i = 1; i <= 100; i++) w.add(i);
    expect(w.snapshot()).toEqual({ count: 100, p50: 50, p95: 95, max: 100 });
  });
});

describe("OSC", () => {
  it("符号化と復号が往復する（4 バイト境界）", () => {
    const msg = { address: "/vj/layer/1", args: [{ type: "i", value: -7 }, { type: "f", value: 0.5 }, { type: "s", value: "あい" }, { type: "T" }] } as const;
    const buf = encodeOsc({ address: msg.address, args: [...msg.args] });
    expect(buf.length % 4).toBe(0);
    expect(decodeOsc(buf)).toEqual(msg);
  });
  it("不正な値は送らない", () => {
    expect(() => encodeOsc({ address: "x", args: [] })).toThrow();
    expect(() => encodeOsc({ address: "/a", args: [{ type: "f", value: NaN }] })).toThrow();
    expect(() => encodeOsc({ address: "/a", args: [{ type: "i", value: 2 ** 31 }] })).toThrow();
  });
});

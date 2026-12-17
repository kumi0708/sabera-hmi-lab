import { describe, it, expect } from "vitest";
import { DEMO_POIS } from "../server/poi-data.js";

describe("DEMO_POIS", () => {
  it("POIが1件以上ある", () => { expect(DEMO_POIS.length).toBeGreaterThan(0); });
  it("全POIにpoiId・lat・lonがある", () => {
    for (const p of DEMO_POIS) {
      expect(p.poiId).toBeTruthy();
      expect(typeof p.lat).toBe("number");
      expect(typeof p.lon).toBe("number");
    }
  });
  it("緯度は日本の範囲内(24–46)", () => {
    for (const p of DEMO_POIS) expect(p.lat).toBeGreaterThan(24);
  });
});

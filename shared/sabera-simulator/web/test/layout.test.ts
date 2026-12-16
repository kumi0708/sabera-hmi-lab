import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { ASSUMED_PROFILE, layoutText } from "../src/hud.ts";

const fx = JSON.parse(readFileSync(fileURLToPath(new URL("../../fixtures/text-layout.json", import.meta.url)), "utf8"));

describe("HUD 折り返し（Kotlin と共通の契約）", () => {
  for (const c of fx.cases) {
    it(JSON.stringify(c.text), () => {
      const r = layoutText(c.text, c.width, c.height, { name: "fixture", isMeasured: false, ...fx.profile });
      expect(r.lines).toEqual(c.lines);
      expect(r.overflow).toBe(c.overflow);
    });
  }
  it("推定プロファイルは Kotlin の ASSUMED と同じ値", () => {
    expect(ASSUMED_PROFILE).toMatchObject({ lineHeightPx: 32, wideAdvancePx: 28, narrowAdvancePx: 15, isMeasured: false });
  });
});

// ビルド成果物の検査（npm test は先に vite build する）。
// Operator 画面（index.html）が読み込む JS に、問題生成のコードと Decoder HUD のコードが入っていないことを確かめる。
import { describe, expect, it } from "vitest";
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { join } from "node:path";
import { GENERATOR_MARKER } from "../server/puzzles.ts";
import { HINT_GESTURES } from "../src/decoder-hud.ts";

const dist = fileURLToPath(new URL("../dist/", import.meta.url));

/** HTML から読み込まれる JS を、import をたどってすべて集める。 */
function scriptsOf(html: string): string[] {
  const seen = new Set<string>();
  const queue = [...html.matchAll(/(?:src|href)="\/(assets\/[^"]+\.js)"/g)].map((m) => m[1]!);
  while (queue.length > 0) {
    const f = queue.shift()!;
    if (seen.has(f)) continue;
    seen.add(f);
    const code = readFileSync(join(dist, f), "utf8");
    for (const m of code.matchAll(/["'`]\.\/([\w.-]+\.js)["'`]/g)) queue.push(`assets/${m[1]}`);
  }
  return [...seen];
}

describe.skipIf(!existsSync(join(dist, "index.html")))("ビルド成果物", () => {
  it("Operator 画面の JS に問題生成・Decoder HUD のコードが含まれない", () => {
    const files = scriptsOf(readFileSync(join(dist, "index.html"), "utf8"));
    expect(files.length).toBeGreaterThan(0);
    for (const f of files) {
      const code = readFileSync(join(dist, f), "utf8");
      expect(code, f).not.toContain(GENERATOR_MARKER);
      expect(code, f).not.toContain(HINT_GESTURES);
      expect(code, f).not.toContain("mulberry");
      expect(code, f).not.toContain("privatePayload");
    }
  });

  it("開発用 Decoder 画面は別のエントリーとして出力される", () => {
    const decoder = scriptsOf(readFileSync(join(dist, "decoder.html"), "utf8"));
    const joined = decoder.map((f) => readFileSync(join(dist, f), "utf8")).join("\n");
    expect(joined).toContain(HINT_GESTURES);
    expect(joined).not.toContain(GENERATOR_MARKER);
  });
});

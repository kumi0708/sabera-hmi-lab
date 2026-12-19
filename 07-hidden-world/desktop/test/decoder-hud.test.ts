import { describe, expect, it } from "vitest";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { layoutText, widthOf, ASSUMED_PROFILE } from "@sabera-hmi/hud-preview";
import { HiddenWorldGame } from "../server/game.ts";
import { DIFFICULTIES, STAGE_CLEAR_MS, type Difficulty, type PublicState, type SecretState } from "../server/protocol.ts";
import { composeDecoderHud, SLOTS, MAP_SLOTS } from "../src/decoder-hud.ts";

const FIXTURE = fileURLToPath(new URL("./fixtures/hud-cases.json", import.meta.url));

interface Case {
  name: string;
  public: PublicState | null;
  secret: SecretState | null;
  expected: ReturnType<typeof composeDecoderHud>;
}

/** 代表的な状態を実際のゲーム進行から作る（Kotlin 側も同じ入力から同じ HUD を作ることを確かめる）。 */
function buildCases(): Case[] {
  const cases: Case[] = [];
  const add = (name: string, pub: PublicState | null, secret: SecretState | null) => cases.push({ name, public: pub, secret, expected: composeDecoderHud(pub, secret) });
  add("未接続", null, null);
  for (const difficulty of DIFFICULTIES) {
    const g = new HiddenWorldGame({ randomSeed: () => 777, newId: (() => { let i = 0; return () => `pz-${difficulty}-${++i}`; })() });
    let now = 1000;
    let cmd = 0;
    g.setRoles({ operator: true, decoder: true }, now);
    g.control({ action: "setDifficulty", difficulty: difficulty as Difficulty }, now);
    add(`${difficulty}/ロビー`, g.publicFor("decoder", now), g.secretFor());
    g.control({ action: "start" }, now);
    const act = (role: string, action: string, target?: string | number) =>
      g.action(role, { commandId: `c${++cmd}`, puzzleId: g.publicFor(role, now).puzzleId ?? "", action: action as never, ...(target !== undefined ? { target } : {}) }, now);
    add(`${difficulty}/練習`, g.publicFor("decoder", now), g.secretFor());
    for (const s of g.currentPuzzle!.solution()) act("operator", s.action, s.target);
    add(`${difficulty}/練習完了`, g.publicFor("decoder", now), g.secretFor());
    now += STAGE_CLEAR_MS;
    g.advance(now);
    for (const stage of [1, 2, 3]) {
      const pages = g.secretFor()!.pageCount;
      for (let page = 0; page < pages; page++) {
        act("decoder", "page", page);
        add(`${difficulty}/S${stage}/P${page + 1}`, g.publicFor("decoder", now), g.secretFor());
      }
      act("decoder", "page", 0);
      act("decoder", "hint");
      add(`${difficulty}/S${stage}/ヒント`, g.publicFor("decoder", now), g.secretFor());
      act("decoder", "page", pages - 1);
      add(`${difficulty}/S${stage}/ヒント最終ページ`, g.publicFor("decoder", now), g.secretFor());
      // 誤操作の表示
      const pub = g.publicFor("operator", now).publicObjects!;
      if (pub.kind === "wiring") {
        const first = g.currentPuzzle!.solution()[0]!.target;
        act("operator", "connect", pub.terminals.find((t) => t.index !== first)!.index);
      } else if (pub.kind === "frequency") {
        act("operator", "lock", 0);
      }
      add(`${difficulty}/S${stage}/誤操作`, g.publicFor("decoder", now), g.secretFor());
      now += 9000;
      g.advance(now);
      add(`${difficulty}/S${stage}/進み具合`, g.publicFor("decoder", now), g.secretFor());
      if (stage === 2) {
        g.setRoles({ operator: true, decoder: false }, now);
        add(`${difficulty}/S2/一時停止`, g.publicFor("decoder", now), g.secretFor());
        g.setRoles({ operator: true, decoder: true }, now);
        add(`${difficulty}/S2/再開秒読み`, g.publicFor("decoder", now), g.secretFor());
        now += 3000;
        g.advance(now);
      }
      for (const s of g.currentPuzzle!.solution()) act("operator", s.action, s.target);
      add(`${difficulty}/S${stage}/達成`, g.publicFor("decoder", now), g.secretFor());
      now += STAGE_CLEAR_MS;
      g.advance(now);
    }
    add(`${difficulty}/結果`, g.publicFor("decoder", now), g.secretFor());
  }
  return cases;
}

describe("Decoder HUD", () => {
  const cases = buildCases();

  it("どの状態でも枠内・安全余白内に収まり、はみ出さない（推定フォント）", () => {
    for (const c of cases) {
      const ids = new Set<number>();
      for (const t of c.expected) {
        expect(ids.has(t.id), `${c.name} id重複`).toBe(false);
        ids.add(t.id);
        expect(t.id).toBeGreaterThanOrEqual(0);
        expect(t.id).toBeLessThanOrEqual(7);
        expect(t.x >= 16 && t.y >= 16 && t.x + t.width <= 560 && t.y + t.height <= 260, `${c.name} id${t.id} 安全余白`).toBe(true);
        expect(t.text.length, `${c.name} id${t.id} 空`).toBeGreaterThan(0);
        expect(new TextEncoder().encode(t.text).length, `${c.name} id${t.id} バイト数`).toBeLessThanOrEqual(173);
        const r = layoutText(t.text, t.width, t.height, ASSUMED_PROFILE);
        expect(r.overflow, `${c.name} id${t.id}: ${JSON.stringify(r.lines)}`).toBe(false);
        // 1 行のつもりの行が折り返していない（地図の桁ずれを防ぐ）
        for (const line of t.text.split("\n")) expect(widthOf(line, ASSUMED_PROFILE), `${c.name} id${t.id} 「${line}」`).toBeLessThanOrEqual(t.width);
      }
    }
  });

  it.each([SLOTS, MAP_SLOTS])("スロットが重ならない", (slots) => {
    const rects = Object.values(slots);
    for (let i = 0; i < rects.length; i++) {
      for (let j = i + 1; j < rects.length; j++) {
        const a = rects[i]!;
        const b = rects[j]!;
        const overlap = a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height;
        expect(overlap).toBe(false);
      }
    }
  });

  it("Kotlin と共有するフィクスチャと一致する（UPDATE_FIXTURES=1 で更新）", () => {
    const json = JSON.stringify(cases, null, 1) + "\n";
    if (process.env.UPDATE_FIXTURES === "1" || !existsSync(FIXTURE)) {
      mkdirSync(fileURLToPath(new URL("./fixtures/", import.meta.url)), { recursive: true });
      writeFileSync(FIXTURE, json);
    }
    // Windows のチェックアウトで変換された改行だけを正規化する。
    expect(readFileSync(FIXTURE, "utf8").replace(/\r\n/g, "\n")).toBe(json);
  });
});

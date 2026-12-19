// Decoder のグラス HUD（576×360・テキスト要素 0〜7）を組み立てる。
// Android の HiddenHud.kt と同じ規則で作り、test/fixtures/hud-cases.json で両者の出力が一致することを確かめる。
// この画面は秘密を表示するため、Operator 画面（main.ts）からは import しない。
import { SYMBOLS, type PublicState, type SecretState } from "../server/protocol.ts";

export interface HudText {
  id: number;
  x: number;
  y: number;
  width: number;
  height: number;
  text: string;
}

export const HUD_IDS = { TITLE: 0, TIME: 1, BODY: 2, STATUS: 3, HINT: 4 } as const;

/** 配置（設計値。実機の文字サイズは未確認で、推定プロファイルで収まるようにしている）。 */
export const SLOTS: Record<keyof typeof HUD_IDS, Omit<HudText, "text" | "id">> = {
  TITLE: { x: 16, y: 16, width: 368, height: 36 },
  TIME: { x: 392, y: 16, width: 168, height: 36 },
  BODY: { x: 16, y: 52, width: 544, height: 132 },
  STATUS: { x: 16, y: 184, width: 544, height: 36 },
  HINT: { x: 16, y: 220, width: 544, height: 40 },
};

export const MAP_SLOTS: typeof SLOTS = {
  BODY: { x: 24, y: 16, width: 224, height: 244 },
  TITLE: { x: 256, y: 16, width: 304, height: 40 },
  TIME: { x: 256, y: 56, width: 304, height: 40 },
  STATUS: { x: 256, y: 96, width: 304, height: 80 },
  HINT: { x: 256, y: 176, width: 304, height: 84 },
};

export const EVENT_SHOW_MS = 8000;
export const HINT_GESTURES = "タップ:次 2回:前 長押し:合図";

const KIND_LABEL = { wiring: "配線", route: "ルート", frequency: "周波数" } as const;
const DIFFICULTY_LABEL = { easy: "やさしい", normal: "ふつう", hard: "むずかしい" } as const;
const FULL_DIGITS = "０１２３４５６７８９";
const FULL_UPPER = "ＡＢＣＤＥＦＧＨ";

export function formatTime(ms: number): string {
  const total = Math.max(0, Math.ceil(ms / 1000));
  return `${String(Math.floor(total / 60)).padStart(2, "0")}:${String(total % 60).padStart(2, "0")}`;
}

// 推定フォント（Kotlin の GlassFontProfile.ASSUMED と同じ値）で幅を測り、はみ出す行は「…」で切る。
const NARROW_PX = 15;
const WIDE_PX = 28;
const advance = (cp: number) => (cp < 0x0100 || (cp >= 0xff61 && cp <= 0xff9f) ? NARROW_PX : WIDE_PX);

export function fitWidth(text: string, widthPx: number): string {
  let w = 0;
  for (const ch of text) w += advance(ch.codePointAt(0)!);
  if (w <= widthPx) return text;
  const budget = widthPx - WIDE_PX; // 「…」は全角扱い
  let out = "";
  w = 0;
  for (const ch of text) {
    const a = advance(ch.codePointAt(0)!);
    if (w + a > budget) break;
    out += ch;
    w += a;
  }
  return out.trimEnd() + "…";
}

const toFullDigit = (n: number) => [...String(n)].map((d) => FULL_DIGITS[Number(d)]).join("");

/** ルートの秘密地図（全角で桁をそろえる。全角の等幅表示は実機で未確認）。 */
export function routeMapLines(secret: Extract<SecretState["privatePayload"], { kind: "route" }>): string[] {
  const size = secret.size;
  const header = "　" + FULL_UPPER.slice(0, size);
  const lines = [header];
  const hazards = new Set(secret.hazards);
  for (let r = 0; r < size; r++) {
    let row = toFullDigit(r + 1);
    for (let c = 0; c < size; c++) {
      const name = `${String.fromCharCode(65 + c)}${r + 1}`;
      row += name === secret.revealedPosition ? "◎" : name === secret.start ? "Ｓ" : name === secret.exit ? "Ｇ" : hazards.has(name) ? "×" : "・";
    }
    lines.push(row);
  }
  return lines;
}

/** 秘密の 1 ページ分の本文（最大 7 行）。 */
export function pageBody(secret: SecretState): string {
  const p = secret.privatePayload;
  const page = secret.hintPage;
  const hints = secret.hints.map((h) => `ヒント: ${h}`);
  let lines: string[];
  if (p.kind === "wiring") {
    const entries = p.entries.slice(page * 2, page * 2 + 2);
    lines = entries.map((e) => `盤 ${e.panelId}：${e.order.join(" → ")}`);
  } else if (p.kind === "route") {
    if (page === 0) return routeMapLines(p).join("\n");
    lines = [`開始 ${p.start} ／ 出口 ${p.exit}`, `× 危険 ${p.hazards.length} 区画`, p.revealedPosition ? `◎ 相手の位置 ${p.revealedPosition}` : "相手の位置は分からない"];
  } else {
    lines = p.entries.slice(page * 3, page * 3 + 3).map((e) => `${e.lamps}：${e.low}〜${e.high}`);
  }
  // 地図以外は4行に収め、最新のヒントを優先する。
  const room = 4 - lines.length;
  if (room > 0 && hints.length > 0) {
    const withGap = room > hints.length; // 区切りの空行を入れる余裕があるか
    const take = withGap ? hints.length : room; // 入りきらないときは新しいヒントを残す
    lines = [...lines, ...(withGap ? [""] : []), ...hints.slice(hints.length - take)];
  }
  return lines.map((l) => fitWidth(l, SLOTS.BODY.width)).join("\n");
}

function statusLine(pub: PublicState): string {
  if (pub.paused) {
    if (pub.resumeInMs !== null) return `再開まで ${Math.ceil(pub.resumeInMs / 1000)}`;
    return `一時停止: ${pub.pauseReason ?? ""}`;
  }
  const e = pub.lastEvent;
  if (e && pub.serverMs - e.serverMs <= EVENT_SHOW_MS && e.kind !== "info") {
    const prefix = e.kind === "mistake" ? "× " : e.kind === "correct" || e.kind === "stage_clear" ? "○ " : "";
    return prefix + e.text;
  }
  if (pub.progress) return `相手: ${pub.progress.text}`;
  return e?.text ?? "";
}

/** 公開状態（Decoder 向け）と秘密から HUD を作る。 */
export function composeDecoderHud(pub: PublicState | null, secret: SecretState | null): HudText[] {
  const t = (key: keyof typeof HUD_IDS, text: string): HudText => ({ id: HUD_IDS[key], ...SLOTS[key], text });
  if (!pub) return [t("TITLE", "HIDDEN WORLD"), t("BODY", "PC に接続していません"), t("HINT", "スマホで接続してください")];

  if (pub.phase === "LOBBY") {
    return [
      t("TITLE", "HIDDEN WORLD 解析担当"),
      t("TIME", formatTime(pub.timeLimitMs)),
      t("BODY", `Operator の開始を待っています\n\n難易度: ${DIFFICULTY_LABEL[pub.difficulty]}\nチュートリアル: ${pub.tutorial ? "あり" : "なし"}`),
      t("STATUS", pub.roles.operator ? "Operator 接続中" : "Operator 未接続"),
    ];
  }
  if (pub.phase === "RESULT" && pub.result) {
    const r = pub.result;
    const head = r.outcome === "escaped" ? "脱出成功" : r.outcome === "timeout" ? "時間切れ" : "中断";
    return [
      t("TITLE", `結果: ${head}`),
      t("TIME", `RANK ${r.rank}`),
      t("BODY", `スコア ${r.score}\n達成 ${r.stagesCleared}/${pub.stageCount}\n残り ${formatTime(r.remainingMs)}\n誤操作 ${r.mistakes}　ヒント ${r.hintsUsed}`),
      t("HINT", "再挑戦は PC で選びます"),
    ];
  }

  const title = pub.stage === 0 ? `練習 ${pub.kind ? KIND_LABEL[pub.kind] : ""}` : `STAGE ${pub.stage}/${pub.stageCount} ${pub.kind ? KIND_LABEL[pub.kind] : ""}`;
  const time = pub.paused ? "停止中" : pub.stage === 0 ? "練習" : `残 ${formatTime(pub.remainingMs)}`;
  if (pub.phase === "STAGE_CLEAR") {
    return [t("TITLE", title.trim()), t("TIME", time), t("BODY", pub.stage === 0 ? "練習 完了\n\n本編を始めます" : `STAGE ${pub.stage} 達成\n\n次の区画へ`), t("STATUS", fitWidth(statusLine(pub), SLOTS.STATUS.width))];
  }
  const out = [t("TITLE", title.trim()), t("TIME", time)];
  if (secret && secret.puzzleId === pub.puzzleId) {
    if (secret.privatePayload.kind === "route" && secret.hintPage === 0) {
      const mapText = (key: keyof typeof HUD_IDS, text: string): HudText => ({ id: HUD_IDS[key], ...MAP_SLOTS[key], text });
      const position = secret.privatePayload.revealedPosition;
      const distance = secret.hints[1]?.replace(/^出口まで/, "");
      const info = [position ? `◎ ${position}` : "", distance].filter(Boolean).join("  ");
      const detail = [statusLine(pub), info].filter(Boolean).map((s) => fitWidth(s, MAP_SLOTS.STATUS.width));
      return [
        mapText("TITLE", title.trim()), mapText("TIME", time), mapText("BODY", pageBody(secret)),
        ...(detail.length ? [mapText("STATUS", detail.join("\n"))] : []),
        mapText("HINT", `P1/${secret.pageCount} タップ:次\n2回:前 長押し:合図`),
      ];
    }
    out.push(t("BODY", pageBody(secret)));
    out.push(t("HINT", `P${secret.hintPage + 1}/${secret.pageCount} ${HINT_GESTURES}`));
  } else {
    out.push(t("BODY", "問題を受信しています"));
  }
  const status = statusLine(pub);
  if (status) out.push(t("STATUS", fitWidth(status, SLOTS.STATUS.width)));
  return out.sort((a, b) => a.id - b.id);
}

/** 記号の読み（スマホの補助表示用）。 */
export const symbolName = (glyph: string) => SYMBOLS.find((s) => s.glyph === glyph)?.name ?? glyph;

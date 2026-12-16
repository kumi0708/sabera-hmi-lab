// ブラウザ用 HUD プレビュー。Kotlin の HudTextLayout / HudPreview と同じ規則で 576×360 を描く。
// 実機の文字サイズは未確認のため、既定は推定プロファイル（Kotlin の GlassFontProfile.ASSUMED と同じ値）。

export const CANVAS_W = 576;
export const CANVAS_H = 360;
export const SAFE_MARGIN = 16;

export interface FontProfile {
  name: string;
  lineHeightPx: number;
  wideAdvancePx: number;
  narrowAdvancePx: number;
  isMeasured: boolean;
}

export const ASSUMED_PROFILE: FontProfile = { name: "推定（未校正）", lineHeightPx: 32, wideAdvancePx: 28, narrowAdvancePx: 15, isMeasured: false };

export interface HudTextElement {
  id: number;
  x: number;
  y: number;
  width: number;
  height: number;
  text: string;
}

export interface HudImageElement {
  id: number;
  x: number;
  y: number;
  width: number;
  height: number;
  /** 1画素1バイトのグレースケール（base64）。 */
  pixelsBase64: string;
}

export interface HudMirror {
  open: boolean;
  texts: HudTextElement[];
  images?: HudImageElement[];
  /** SIM / LIVE */
  mode: "SIM" | "LIVE";
}

const isNarrow = (cp: number) => cp < 0x0100 || (cp >= 0xff61 && cp <= 0xff9f);
export const advanceOf = (cp: number, p: FontProfile) => (isNarrow(cp) ? p.narrowAdvancePx : p.wideAdvancePx);

export function widthOf(s: string, p: FontProfile): number {
  let w = 0;
  for (const ch of s) w += advanceOf(ch.codePointAt(0)!, p);
  return w;
}

function tokenize(s: string): string[] {
  const out: string[] = [];
  let word = "";
  const flush = () => { if (word) { out.push(word); word = ""; } };
  for (const ch of s) {
    const cp = ch.codePointAt(0)!;
    if (ch === " ") { flush(); out.push(" "); }
    else if (cp < 0x0100) word += ch;
    else { flush(); out.push(ch); }
  }
  flush();
  return out;
}

function wrapParagraph(p: string, width: number, prof: FontProfile, out: string[]): void {
  if (p === "") { out.push(""); return; }
  let line = "";
  let lineW = 0;
  const push = () => { out.push(line.trimEnd()); line = ""; lineW = 0; };
  for (const tok of tokenize(p)) {
    const tw = widthOf(tok, prof);
    if (lineW + tw <= width) { line += tok; lineW += tw; continue; }
    if (tok.trim() === "") { if (line) push(); continue; }
    if (line && tw <= width) { push(); line = tok; lineW = tw; continue; }
    for (const ch of tok) {
      const cw = advanceOf(ch.codePointAt(0)!, prof);
      if (lineW + cw > width && line) push();
      line += ch; lineW += cw;
    }
  }
  if (line) out.push(line.trimEnd());
}

export function layoutText(text: string, width: number, height: number, prof: FontProfile = ASSUMED_PROFILE) {
  const lines: string[] = [];
  for (const para of text.split("\n")) wrapParagraph(para, width, prof, lines);
  const visibleLines = Math.max(0, Math.floor(height / prof.lineHeightPx));
  return { lines, visibleLines, overflow: lines.length > visibleLines };
}

/** HUD を Canvas2D に描く。戻り値ははみ出した要素 ID。 */
export function drawHud(ctx: CanvasRenderingContext2D, mirror: HudMirror, prof: FontProfile = ASSUMED_PROFILE, opts: { safeArea?: boolean } = {}): number[] {
  const W = ctx.canvas.width;
  const s = W / CANVAS_W;
  ctx.save();
  ctx.fillStyle = "#000";
  ctx.fillRect(0, 0, W, CANVAS_H * s);
  if (opts.safeArea ?? true) {
    ctx.strokeStyle = "rgba(255,255,255,0.18)";
    ctx.strokeRect(SAFE_MARGIN * s, SAFE_MARGIN * s, (CANVAS_W - 2 * SAFE_MARGIN) * s, (CANVAS_H - 2 * SAFE_MARGIN) * s);
  }
  for (const img of mirror.images ?? []) drawImage(ctx, img, s);
  const overflows: number[] = [];
  ctx.fillStyle = "#EAF2EC";
  ctx.textBaseline = "top";
  ctx.font = `500 ${Math.round(prof.lineHeightPx * 0.74 * s)}px system-ui, "Noto Sans JP", sans-serif`;
  for (const t of [...mirror.texts].sort((a, b) => a.id - b.id)) {
    const r = layoutText(t.text, t.width, t.height, prof);
    ctx.save();
    ctx.beginPath();
    ctx.rect(t.x * s, t.y * s, t.width * s, t.height * s);
    ctx.clip();
    r.lines.forEach((ln, i) => {
      let x = t.x * s;
      const y = (t.y + i * prof.lineHeightPx) * s;
      for (const ch of ln) {
        ctx.fillText(ch, x, y);
        x += advanceOf(ch.codePointAt(0)!, prof) * s;
      }
    });
    ctx.restore();
    if (r.overflow) {
      overflows.push(t.id);
      ctx.strokeStyle = "#FF4D4D";
      ctx.lineWidth = 2;
      ctx.strokeRect(t.x * s, t.y * s, t.width * s, t.height * s);
    }
  }
  if (!mirror.open) {
    ctx.fillStyle = "rgba(0,0,0,0.55)";
    ctx.fillRect(0, 0, W, CANVAS_H * s);
  }
  ctx.restore();
  return overflows;
}

function drawImage(ctx: CanvasRenderingContext2D, img: HudImageElement, s: number): void {
  const raw = atob(img.pixelsBase64);
  const data = ctx.createImageData(img.width, img.height);
  for (let i = 0; i < img.width * img.height; i++) {
    const v = ((raw.charCodeAt(i) >> 5) * 255) / 7; // 3bit 量子化（SDK と同じ pixel >> 5）
    data.data[i * 4] = v; data.data[i * 4 + 1] = v; data.data[i * 4 + 2] = v; data.data[i * 4 + 3] = 255;
  }
  const off = new OffscreenCanvas(img.width, img.height);
  off.getContext("2d")!.putImageData(data, 0, 0);
  ctx.imageSmoothingEnabled = false;
  ctx.drawImage(off, img.x * s, img.y * s, img.width * s, img.height * s);
}

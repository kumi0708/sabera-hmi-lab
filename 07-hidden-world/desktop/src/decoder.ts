// 開発モード専用の Decoder 画面（npm run solo のときだけサーバーが受け入れる）。
// Android の Decoder と同じ HUD をブラウザで描き、1 人で UI と進行を確かめる。
import "./style.css";
import "./decoder.css";
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import { drawHud } from "@sabera-hmi/hud-preview";
import { APP_ID, MSG, ROLE_DECODER, type PublicState, type SecretState } from "../server/protocol.ts";
import { composeDecoderHud } from "./decoder-hud.ts";

const $ = <T extends HTMLElement = HTMLElement>(id: string) => document.getElementById(id) as T;
const TOKEN_KEY = "hiddenworld.decoderDevToken";
const urlToken = tokenFromLocation();
if (urlToken) {
  sessionStorage.setItem(TOKEN_KEY, urlToken);
  history.replaceState(null, "", location.pathname + location.search);
}
const token = urlToken ?? sessionStorage.getItem(TOKEN_KEY) ?? "";
const bridge = new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: ROLE_DECODER, clientName: "Decoder (dev)", token });

let pub: PublicState | null = null;
let secret: SecretState | null = null;
const ctx = $<HTMLCanvasElement>("hud").getContext("2d")!;

bridge.onState((s) => ($("dev-state").textContent = s.kind === "unauthorized" ? `認証できません（開発モードで起動していますか？）: ${s.reason}` : s.kind));
bridge.onMessage((e) => {
  if (e.type === MSG.PUBLIC) pub = e.payload as unknown as PublicState;
  if (e.type === MSG.SECRET) secret = (e.payload as unknown as SecretState).puzzleId ? (e.payload as unknown as SecretState) : null;
  if (e.type === MSG.RESULT && !(e.payload as { accepted: boolean }).accepted) $("dev-state").textContent = String((e.payload as { reasonText: string }).reasonText);
  draw();
});
bridge.start();

function draw(): void {
  drawHud(ctx, { open: true, mode: "SIM", texts: composeDecoderHud(pub, secret) });
}

function act(action: string, target?: string | number): void {
  if (!pub?.puzzleId) return;
  bridge.send(MSG.ACTION, { commandId: crypto.randomUUID(), puzzleId: pub.puzzleId, action, ...(target !== undefined ? { target } : {}) });
}
const turnPage = (d: number) => {
  if (!secret) return;
  act("page", (secret.hintPage + d + secret.pageCount) % secret.pageCount);
};
$("next").addEventListener("click", () => turnPage(1));
$("prev").addEventListener("click", () => turnPage(-1));
$("ping").addEventListener("click", () => act("mark", ""));
$("mark").addEventListener("click", () => act("mark", $<HTMLInputElement>("mark-target").value.trim()));
$("hint").addEventListener("click", () => {
  if (confirm("ヒントを使うとスコアが 200 減ります。使いますか？")) act("hint");
});
window.addEventListener("keydown", (e) => {
  if ((e.target as HTMLElement).tagName === "INPUT") return;
  if (e.code === "Space") {
    e.preventDefault();
    turnPage(e.shiftKey ? -1 : 1);
  }
  if (e.key === "h" || e.key === "H") act("mark", "");
});
setInterval(draw, 500);

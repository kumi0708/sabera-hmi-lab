// 投影ウィンドウ。PC サーバーの状態を受けて描くだけで、調整の権限は持たない（暗転と表示サイズの報告のみ）。
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import { APP_ID, MSG, ROLE_PROJECTOR, type ProjectionState } from "../server/protocol.ts";
import { ProjectionRenderer } from "./renderer.ts";

const TOKEN_KEY = "projectiondirector.token";
const urlToken = tokenFromLocation();
if (urlToken) {
  sessionStorage.setItem(TOKEN_KEY, urlToken);
  history.replaceState(null, "", location.pathname + location.search);
}
const token = urlToken ?? sessionStorage.getItem(TOKEN_KEY);

const canvas = document.getElementById("out") as HTMLCanvasElement;
const statusEl = document.getElementById("status")!;
const helpEl = document.getElementById("help")!;
const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
const renderer = new ProjectionRenderer(canvas, { preview: false, reducedMotion: reduced });

let connected = false;
let lastState: ProjectionState | null = null;

function showStatus(text: string, persist: boolean): void {
  statusEl.textContent = text;
  statusEl.hidden = false;
  if (!persist) setTimeout(() => { if (connected) statusEl.hidden = true; }, 2500);
}

function fit(): void {
  renderer.resize(window.innerWidth, window.innerHeight);
  reportViewport();
}

function reportViewport(): void {
  if (!connected || !bridge) return;
  // 実際の画素数（devicePixelRatio を含む）を報告し、操作パネルで出力解像度との違いを示す
  const w = Math.round(window.innerWidth * devicePixelRatio);
  const h = Math.round(window.innerHeight * devicePixelRatio);
  bridge.send(MSG.ACTION, { commandId: crypto.randomUUID(), action: "viewport", width: w, height: h });
}

const bridge = token
  ? new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: ROLE_PROJECTOR, clientName: "Projection Director Projector", token })
  : null;

if (!bridge) {
  showStatus("トークンがありません。操作パネルの「投影ウィンドウを開く」から開いてください", true);
} else {
  bridge.onState((s) => {
    const was = connected;
    connected = s.kind === "ready";
    if (connected && !was) {
      showStatus("PC に接続しました", false);
      reportViewport();
    } else if (!connected) {
      // 切断中は最後の状態で投影を続ける（調整は止まる）。暗転 B キーはこの画面だけで効く
      const text = s.kind === "unauthorized" ? `認証できません: ${s.reason}` : lastState ? "PC と切断中（最後の状態で投影を継続）" : "接続しています…";
      showStatus(text, true);
    }
  });
  bridge.onMessage((e) => {
    if (e.type === MSG.STATE) {
      lastState = e.payload as unknown as ProjectionState;
      renderer.setState(lastState);
    }
  });
  bridge.start();
}

window.addEventListener("resize", fit);
window.addEventListener("keydown", (e) => {
  if (e.key === "f" || e.key === "F") {
    if (document.fullscreenElement) void document.exitFullscreen();
    else void document.documentElement.requestFullscreen().catch(() => undefined);
  } else if (e.key === "b" || e.key === "B") {
    renderer.setLocalBlackout(!renderer.isLocalBlackout);
    showStatus(renderer.isLocalBlackout ? "この画面だけ暗転中（B で解除）" : "暗転を解除しました", !connected);
  } else if (e.key === "h" || e.key === "H") {
    helpEl.hidden = !helpEl.hidden;
  }
});
document.addEventListener("fullscreenchange", () => { helpEl.hidden = !!document.fullscreenElement; });

fit();
renderer.start();

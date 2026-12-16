// 操作パネル。表示と入力だけを持ち、判定（形の検証・ロック・履歴）はすべて PC サーバーが行う。
import "./style.css";
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import {
  APP_ID,
  CORNER_LABELS,
  MSG,
  PARAM_RANGES,
  RESOLUTIONS,
  ROLE_CONSOLE,
  SCENES,
  SCENE_LABELS,
  type ActionPayload,
  type Params,
  type ProjectionState,
  type ResultPayload,
} from "../server/protocol.ts";
import { ProjectionRenderer } from "./renderer.ts";

const $ = <T extends HTMLElement = HTMLElement>(id: string) => document.getElementById(id) as T;

// ---------------- 接続 ----------------
// トークンはアドレスバーから消し、このタブの sessionStorage にだけ残す
const TOKEN_KEY = "projectiondirector.token";
const urlToken = tokenFromLocation();
if (urlToken) {
  sessionStorage.setItem(TOKEN_KEY, urlToken);
  history.replaceState(null, "", location.pathname + location.search);
}
const token = urlToken ?? sessionStorage.getItem(TOKEN_KEY);

let state: ProjectionState | null = null;
let ready = false;
let pairing: { code: string; expiresInMs: number; at: number } | null = null;
// 頂点移動の送信待ち（まとめて送る。下の queueAdjust を参照）
const pending = { corner: -1, dx: 0, dy: 0 };
let inFlight: { commandId: string; sentAt: number } | null = null;
let knownRevision = -1;
// スライダーを動かしている最中は、受信した値で上書きしない
const dragging = new Set<keyof Params>();

const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
const preview = new ProjectionRenderer($<HTMLCanvasElement>("preview"), { preview: true, reducedMotion: reduced });

const bridge = token ? new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: ROLE_CONSOLE, clientName: "Projection Director Console", token }) : null;

if (!bridge) {
  $("unauth").hidden = false;
  setChip("bridge-state", "トークンがありません", "bad");
} else {
  bridge.onState((s) => {
    const label = { idle: "未接続", connecting: "接続しています…", ready: "サーバー接続中", unauthorized: "認証できません", reconnecting: "再接続を待っています…" }[s.kind];
    ready = s.kind === "ready";
    setChip("bridge-state", label, ready ? "ok" : s.kind === "unauthorized" ? "bad" : "warn");
    if (s.kind === "unauthorized") {
      $("unauth").hidden = false;
      $("unauth-reason").textContent = s.reason;
    } else if (ready) $("unauth").hidden = true;
    if (!ready) resetAdjustQueue();
    render();
  });
  bridge.onMessage((e) => {
    switch (e.type) {
      case MSG.STATE:
        state = e.payload as unknown as ProjectionState;
        preview.setState(state);
        render();
        break;
      case MSG.PAIRING:
        pairing = { ...(e.payload as unknown as { code: string; expiresInMs: number }), at: performance.now() };
        renderPairing();
        break;
      case MSG.RESULT:
        onResult(e.payload as unknown as ResultPayload);
        break;
      case MSG.EXPORT:
        download(e.payload);
        break;
    }
  });
}

// ---------------- 送信 ----------------
function sendAction(p: Omit<ActionPayload, "commandId">): void {
  if (!bridge || !ready) return;
  bridge.send(MSG.ACTION, { commandId: crypto.randomUUID(), ...p });
}

// 頂点の移動はまとめて送る。応答（新しいリビジョン）を待ってから次を送るので、
// ドラッグや押しっぱなしでも古い状態への操作として拒否されない

function queueAdjust(corner: number, dx: number, dy: number): void {
  if (!state || state.locked || !ready) return;
  if (pending.corner !== corner && (pending.dx !== 0 || pending.dy !== 0)) flushAdjust();
  if (pending.corner !== corner) { pending.corner = corner; pending.dx = 0; pending.dy = 0; }
  pending.dx += dx;
  pending.dy += dy;
  flushAdjust();
}

function flushAdjust(): void {
  if (!bridge || !state || !ready) return;
  if (inFlight && performance.now() - inFlight.sentAt > 2000) inFlight = null; // 応答が無ければ詰まりを解く（再送はしない）
  if (inFlight || pending.corner < 0) return;
  // サーバーは 1 回の移動を出力幅・高さの 1/4 までに制限する。超えた分は次の送信に回す
  const maxX = Math.floor(state.outputWidth / 4);
  const maxY = Math.floor(state.outputHeight / 4);
  const dx = Math.max(-maxX, Math.min(maxX, Math.round(pending.dx)));
  const dy = Math.max(-maxY, Math.min(maxY, Math.round(pending.dy)));
  if (dx === 0 && dy === 0) return;
  const commandId = crypto.randomUUID();
  const sent = bridge.send(MSG.ADJUST, { commandId, cornerIndex: pending.corner, dxPx: dx, dyPx: dy, expectedRevision: Math.max(knownRevision, state.revision) });
  if (!sent) { resetAdjustQueue(); return; }
  pending.dx -= dx;
  pending.dy -= dy;
  inFlight = { commandId, sentAt: performance.now() };
}

function resetAdjustQueue(): void {
  pending.corner = -1; pending.dx = 0; pending.dy = 0;
  inFlight = null;
}

let toastTimer = 0;
function toast(text: string): void {
  const t = $("toast");
  t.textContent = text;
  t.dataset.show = "true";
  clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => (t.dataset.show = "false"), 2600);
}

function onResult(r: ResultPayload): void {
  if (inFlight?.commandId === r.commandId) {
    inFlight = null;
    if (r.revision >= 0) knownRevision = r.revision;
    // 不正な形で拒否されたら、溜めていた移動も捨てる（その先も不正になるため）
    if (!r.accepted) { pending.dx = 0; pending.dy = 0; }
    queueMicrotask(flushAdjust);
  }
  if (!r.accepted && r.reasonText) toast(r.reasonText);
}

// ---------------- 描画 ----------------
function setChip(id: string, text: string, tone: string): void {
  const el = $(id);
  el.textContent = text;
  el.dataset.tone = tone;
}

function renderPairing(): void {
  if (!pairing) return;
  const left = Math.max(0, Math.round((pairing.expiresInMs - (performance.now() - pairing.at)) / 1000));
  $("pairing-code").textContent = pairing.code;
  $("pairing-ttl").textContent = `残り ${left} 秒`;
}
setInterval(renderPairing, 1000);

function render(): void {
  const s = state;
  $<HTMLFieldSetElement>("controls").disabled = !ready || !s;
  if (!s) return;
  setChip("chip-mode", s.mode, s.locked ? "warn" : "accent");
  $("chip-blackout").hidden = !s.blackout;
  setChip("chip-blackout", "暗転中", "bad");
  setChip("chip-director", s.directorConnected ? "グラス接続中" : "グラス未接続", s.directorConnected ? "ok" : "muted");
  const vp = s.projectorViewport;
  setChip("chip-projector", vp ? "投影ウィンドウあり" : "投影ウィンドウなし", vp ? "ok" : "muted");

  $("out-res").textContent = `${s.outputWidth}×${s.outputHeight}`;
  $("viewport").textContent = vp ? `${vp.width}×${vp.height}` : "-";
  const warn = $("viewport-warn");
  const mismatch = vp && (vp.width !== s.outputWidth || vp.height !== s.outputHeight);
  warn.hidden = !mismatch;
  if (mismatch) warn.textContent = "投影ウィンドウの画素数が出力解像度と違います（全画面にするか、出力解像度を合わせてください）";
  $("revision").textContent = String(s.revision);
  const rej = $("reject");
  rej.hidden = !s.lastReject;
  if (s.lastReject) rej.textContent = `直近の拒否（${s.lastReject.source}）: ${s.lastReject.text}`;

  // 頂点
  const corners = $("corners");
  corners.replaceChildren(
    ...s.corners.map((p, i) => {
      const b = document.createElement("button");
      b.setAttribute("role", "radio");
      b.setAttribute("aria-checked", String(i === s.selectedCorner));
      b.innerHTML = `<span>${i + 1} ${CORNER_LABELS[i]}</span><span class="coord mono">${p.x}, ${p.y}</span>`;
      b.onclick = () => sendAction({ action: "select", cornerIndex: i });
      return b;
    }),
  );
  $("coarse-px").textContent = String(s.coarsePx);
  $("step-coarse").setAttribute("aria-checked", String(s.stepMode === "coarse"));
  $("step-fine").setAttribute("aria-checked", String(s.stepMode === "fine"));
  document.querySelectorAll<HTMLButtonElement>(".dpad button, #reset-corners, #step-coarse, #step-fine").forEach((b) => (b.disabled = s.locked));

  // 履歴
  $<HTMLButtonElement>("undo").disabled = s.locked || !s.canUndo;
  $<HTMLButtonElement>("redo").disabled = s.locked || !s.canRedo;
  $("history-size").textContent = `${s.historySize} 件`;
  $("history").replaceChildren(
    ...s.history.map((h) => {
      const li = document.createElement("li");
      li.textContent = `${h.label}（${h.source}）`;
      return li;
    }),
  );

  // 映像
  document.querySelectorAll<HTMLButtonElement>("#scenes button").forEach((b) => {
    b.setAttribute("aria-checked", String(b.dataset.scene === s.scene));
    b.disabled = s.locked;
  });
  for (const k of Object.keys(PARAM_RANGES) as (keyof Params)[]) {
    const input = $<HTMLInputElement>(`param-${k}`);
    if (document.activeElement !== input || !dragging.has(k)) input.value = String(s.params[k]);
    input.disabled = s.locked;
    $(`param-${k}-out`).textContent = formatParam(k, s.params[k]);
  }

  // プリセット（解像度が違うものは読み込めない）
  $("presets").replaceChildren(
    ...s.presets.map((p) => {
      const li = document.createElement("li");
      const other = p.width !== s.outputWidth || p.height !== s.outputHeight;
      li.dataset.other = String(other);
      const name = document.createElement("span");
      name.className = "name";
      name.textContent = p.name;
      name.title = `${p.name} — ${p.width}×${p.height} / ${SCENE_LABELS[p.scene]} / ${new Date(p.savedAt).toLocaleString()}`;
      const res = document.createElement("span");
      res.className = "small muted mono";
      res.textContent = `${p.width}×${p.height}`;
      const load = document.createElement("button");
      load.textContent = "読込";
      load.disabled = s.locked || other;
      load.title = other ? "解像度が違うため適用できません" : "このプリセットを適用";
      load.onclick = () => sendAction({ action: "load", presetId: p.id });
      const del = document.createElement("button");
      del.textContent = "削除";
      del.className = "ghost";
      del.disabled = s.locked;
      del.onclick = () => { if (confirm(`プリセット「${p.name}」を削除しますか？`)) sendAction({ action: "deletePreset", presetId: p.id }); };
      li.append(name, res, load, del);
      return li;
    }),
  );
  if (s.presets.length === 0) {
    const li = document.createElement("li");
    li.className = "small muted";
    li.textContent = "保存されたプリセットはありません";
    $("presets").append(li);
  }
  $<HTMLButtonElement>("export").disabled = false;
  for (const id of ["preset-name", "import", "resolution"]) $<HTMLInputElement>(id).disabled = s.locked;
  $("save-form").querySelector("button")!.disabled = s.locked;

  // 出力
  const bo = $("blackout");
  bo.setAttribute("aria-pressed", String(s.blackout));
  bo.textContent = s.blackout ? "暗転を解除" : "暗転";
  const lk = $("lock");
  lk.setAttribute("aria-pressed", String(s.locked));
  lk.textContent = s.locked ? "ロックを解除" : "編集ロック";
  $<HTMLSelectElement>("resolution").value = `${s.outputWidth}x${s.outputHeight}`;

  layoutPreview();
}

function formatParam(k: keyof Params, v: number): string {
  if (k === "brightness") return `${Math.round(v * 100)}%`;
  if (k === "gravity") return `${v.toFixed(1)} ${PARAM_RANGES[k].unit}`;
  return `${v} ${PARAM_RANGES[k].unit}`;
}

// ---------------- プレビューとドラッグ ----------------
const wrap = $("preview-wrap");
const handles = $("handles");
let previewRect = { w: 0, h: 0 };

function layoutPreview(): void {
  if (!state) return;
  const aspect = state.outputWidth / state.outputHeight;
  const maxW = wrap.clientWidth;
  const maxH = wrap.clientHeight;
  let w = maxW;
  let h = w / aspect;
  if (h > maxH) { h = maxH; w = h * aspect; }
  w = Math.floor(w); h = Math.floor(h);
  if (w !== previewRect.w || h !== previewRect.h) {
    previewRect = { w, h };
    const c = $<HTMLCanvasElement>("preview");
    c.style.width = `${w}px`;
    c.style.height = `${h}px`;
    preview.resize(w, h);
  }
  handles.style.width = `${w}px`;
  handles.style.height = `${h}px`;
  handles.dataset.locked = String(state.locked);
  if (handles.childElementCount !== 4) {
    handles.replaceChildren(...[0, 1, 2, 3].map((i) => makeHandle(i)));
  }
  state.cornersNorm.forEach((p, i) => {
    const el = handles.children[i] as HTMLElement;
    el.style.left = `${p.x * w}px`;
    el.style.top = `${p.y * h}px`;
    el.dataset.selected = String(i === state!.selectedCorner);
  });
}

function makeHandle(i: number): HTMLElement {
  const el = document.createElement("div");
  el.className = "handle";
  el.textContent = String(i + 1);
  el.title = `${CORNER_LABELS[i]}（ドラッグで移動）`;
  let last: { x: number; y: number } | null = null;
  el.addEventListener("pointerdown", (e) => {
    if (!state || state.locked || !ready) return;
    el.setPointerCapture(e.pointerId);
    last = { x: e.clientX, y: e.clientY };
    if (state.selectedCorner !== i) sendAction({ action: "select", cornerIndex: i });
  });
  el.addEventListener("pointermove", (e) => {
    if (!last || !state || previewRect.w === 0) return;
    // 画面上の移動量を出力画素へ換算する
    const sx = state.outputWidth / previewRect.w;
    const sy = state.outputHeight / previewRect.h;
    const dx = (e.clientX - last.x) * sx;
    const dy = (e.clientY - last.y) * sy;
    last = { x: e.clientX, y: e.clientY };
    queueAdjust(i, dx, dy);
  });
  const end = () => (last = null);
  el.addEventListener("pointerup", end);
  el.addEventListener("pointercancel", end);
  return el;
}

new ResizeObserver(() => layoutPreview()).observe(wrap);

// ---------------- 入力 ----------------
function nudge(dir: string, fine: boolean): void {
  if (!state) return;
  const step = fine ? state.finePx : state.stepPx;
  const d = { up: [0, -step], down: [0, step], left: [-step, 0], right: [step, 0] }[dir];
  if (d) queueAdjust(state.selectedCorner, d[0]!, d[1]!);
}

// D パッドは押しっぱなしで繰り返す（最初 350ms 待ってから 80ms 毎）
document.querySelectorAll<HTMLButtonElement>(".dpad button").forEach((b) => {
  let timer = 0;
  const stop = () => { clearTimeout(timer); clearInterval(timer); timer = 0; };
  b.addEventListener("pointerdown", (e) => {
    const dir = b.dataset.dir!;
    nudge(dir, e.shiftKey);
    timer = window.setTimeout(() => { timer = window.setInterval(() => nudge(dir, e.shiftKey), 80); }, 350);
  });
  b.addEventListener("pointerup", stop);
  b.addEventListener("pointerleave", stop);
  b.addEventListener("pointercancel", stop);
  b.addEventListener("keydown", (e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); nudge(b.dataset.dir!, e.shiftKey); } });
});

$("step-coarse").onclick = () => sendAction({ action: "step", stepMode: "coarse" });
$("step-fine").onclick = () => sendAction({ action: "step", stepMode: "fine" });
$("reset-corners").onclick = () => sendAction({ action: "resetCorners" });
$("undo").onclick = () => sendAction({ action: "undo" });
$("redo").onclick = () => sendAction({ action: "redo" });
$("blackout").onclick = () => sendAction({ action: "blackout" });
$("lock").onclick = () => sendAction({ action: "lock" });

// シーン
$("scenes").replaceChildren(
  ...SCENES.map((sc) => {
    const b = document.createElement("button");
    b.dataset.scene = sc;
    b.setAttribute("role", "radio");
    b.textContent = SCENE_LABELS[sc];
    b.onclick = () => sendAction({ action: "scene", scene: sc });
    return b;
  }),
);

// パラメータ（スライダーは動かしている間も送り、サーバー側で 1 件の履歴にまとめる）
const paramsEl = $("params");
for (const k of Object.keys(PARAM_RANGES) as (keyof Params)[]) {
  const r = PARAM_RANGES[k];
  const label = document.createElement("label");
  label.htmlFor = `param-${k}`;
  label.textContent = r.label;
  const input = document.createElement("input");
  Object.assign(input, { type: "range", id: `param-${k}`, min: String(r.min), max: String(r.max), step: String(r.step) });
  const out = document.createElement("output");
  out.id = `param-${k}-out`;
  out.className = "mono small";
  let lastSent = 0;
  input.addEventListener("pointerdown", () => dragging.add(k));
  input.addEventListener("pointerup", () => dragging.delete(k));
  input.addEventListener("input", () => {
    out.textContent = formatParam(k, Number(input.value));
    const now = performance.now();
    if (now - lastSent < 60) return; // 送りすぎない
    lastSent = now;
    sendAction({ action: "param", key: k, value: Number(input.value) });
  });
  input.addEventListener("change", () => {
    dragging.delete(k);
    sendAction({ action: "param", key: k, value: Number(input.value) });
  });
  paramsEl.append(label, input, out);
}

// プリセット
$("save-form").addEventListener("submit", (e) => {
  e.preventDefault();
  const input = $<HTMLInputElement>("preset-name");
  const name = input.value.trim();
  if (!name) { toast("名前を入力してください"); input.focus(); return; }
  sendAction({ action: "save", name });
  input.value = "";
});
$("export").onclick = () => sendAction({ action: "export" });
$<HTMLInputElement>("import").addEventListener("change", async (e) => {
  const input = e.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) return;
  if (file.size > 1_000_000) { toast("ファイルが大きすぎます（1MB まで）"); return; }
  try {
    const data = JSON.parse(await file.text()) as unknown;
    if (confirm("読み込んだプリセットを追加します（同じ名前・解像度のものは置き換えます）。よろしいですか？")) sendAction({ action: "import", data });
  } catch {
    toast("JSON として読めません");
  }
});

function download(doc: unknown): void {
  const blob = new Blob([JSON.stringify(doc, null, 2)], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `projection-director-${new Date().toISOString().slice(0, 19).replace(/[:T]/g, "-")}.json`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  toast("JSON を書き出しました");
}

// 出力解像度（変えると履歴は消え、四隅は比率を保って移る）
const resSel = $<HTMLSelectElement>("resolution");
resSel.replaceChildren(...RESOLUTIONS.map((r) => new Option(`${r.width}×${r.height}`, `${r.width}x${r.height}`)));
resSel.addEventListener("change", () => {
  const [w, h] = resSel.value.split("x").map(Number);
  if (!state || (w === state.outputWidth && h === state.outputHeight)) return;
  if (confirm(`出力解像度を ${w}×${h} に変えます。取り消し履歴は消えます。よろしいですか？`)) sendAction({ action: "resolution", width: w!, height: h! });
  else resSel.value = `${state.outputWidth}x${state.outputHeight}`;
});

// 投影ウィンドウ。2 画面目が分かれば（Window Management API）そこへ開く
interface ScreenDetailed { availLeft: number; availTop: number; availWidth: number; availHeight: number; isPrimary: boolean }
$("open-projector").onclick = async () => {
  if (!token) return;
  let features = "popup,width=1280,height=720";
  let placed = false;
  const gsd = (window as unknown as { getScreenDetails?: () => Promise<{ screens: ScreenDetailed[]; currentScreen: ScreenDetailed }> }).getScreenDetails;
  if (gsd) {
    try {
      const d = await gsd.call(window);
      const other = d.screens.find((sc) => sc !== d.currentScreen);
      if (other) {
        features = `popup,left=${other.availLeft},top=${other.availTop},width=${other.availWidth},height=${other.availHeight}`;
        placed = true;
      }
    } catch {
      // 許可されなければ通常のウィンドウで開く
    }
  }
  const w = window.open(`projector.html#token=${token}`, "pd-projector", features);
  if (!w) { toast("ポップアップがブロックされました。ブラウザで許可してください"); return; }
  $("projector-help").textContent = placed
    ? "2 画面目に開きました。投影ウィンドウをクリックして F キーで全画面にします。"
    : "開いたウィンドウを投影機の画面へ移し、F キーで全画面にします。";
};

// キーボード
window.addEventListener("keydown", (e) => {
  const t = e.target as HTMLElement;
  if (t.tagName === "INPUT" || t.tagName === "SELECT" || t.tagName === "TEXTAREA") return;
  if (!state || !ready) return;
  const ctrl = e.ctrlKey || e.metaKey;
  if (ctrl && (e.key === "z" || e.key === "Z")) { e.preventDefault(); sendAction({ action: e.shiftKey ? "redo" : "undo" }); return; }
  if (ctrl && (e.key === "y" || e.key === "Y")) { e.preventDefault(); sendAction({ action: "redo" }); return; }
  if (ctrl) return;
  if (["1", "2", "3", "4"].includes(e.key)) { sendAction({ action: "select", cornerIndex: Number(e.key) - 1 }); return; }
  const dir = { ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right" }[e.key];
  if (dir) { e.preventDefault(); nudge(dir, e.shiftKey); return; }
  if (e.key === "b" || e.key === "B") sendAction({ action: "blackout" });
  else if (e.key === "l" || e.key === "L") sendAction({ action: "lock" });
});

render();
preview.start();
// 接続はすべての定義が済んでから始める（コールバックが下の変数を参照するため）
bridge?.start();

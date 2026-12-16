// Operator 画面（PC ブラウザ）。公開情報だけを受け取り、装置を操作する。
// 秘密（解答・危険区画・帯域）はこの画面に届かない。問題生成と Decoder HUD のコードもここから import しない。
import "./style.css";
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import {
  APP_ID,
  MSG,
  ROLE_OPERATOR,
  type ControlPayload,
  type FrequencyPublic,
  type PublicState,
  type ResultPayload,
  type RoutePublic,
  type WiringPublic,
} from "../server/protocol.ts";
import { SoundBoard } from "./audio.ts";
import { FacilityScene } from "./scene.ts";

const $ = <T extends HTMLElement = HTMLElement>(id: string) => document.getElementById(id) as T;
const el = <K extends keyof HTMLElementTagNameMap>(tag: K, cls?: string, text?: string): HTMLElementTagNameMap[K] => {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text !== undefined) e.textContent = text;
  return e;
};

const KIND_TITLE = { wiring: "扉の配線盤", route: "区画の通路", frequency: "救難信号の受信機" } as const;
const KIND_HELP = {
  wiring: "盤番号を Decoder に伝え、教わった順に端子を接続する。違う端子は −10 秒。",
  route: "現在地を伝え、危険区画を避けて出口（G）へ。危険区画に入ろうとすると −10 秒。",
  frequency: "ランプの点灯パターンを伝え、教わった帯域に合わせて「固定」。外れると −10 秒。",
} as const;
const STAGE_NAMES = ["配線", "通路", "受信"];

const scene = new FacilityScene($("scene"));
scene.start();
const sound = new SoundBoard();

let pub: PublicState | null = null;
let pubAt = 0;
let lastEventSeq = 0;
let lastMarkSeq = 0;
let pairing: { code: string; expiresInMs: number; at: number } | null = null;
let consoleKey = "";
let lastTickSecond = -1;
let penaltyUntil = 0;
let reduceMotion = localStorage.getItem("hiddenworld.reduceMotion") === "1";

// ---------------- 接続 ----------------
// トークンはアドレスバーから消し、このタブの sessionStorage にだけ残す（画面共有・履歴に残さない）。
const TOKEN_KEY = "hiddenworld.operatorToken";
const urlToken = tokenFromLocation();
if (urlToken) {
  sessionStorage.setItem(TOKEN_KEY, urlToken);
  history.replaceState(null, "", location.pathname + location.search);
}
const token = urlToken ?? sessionStorage.getItem(TOKEN_KEY);
const bridge = token ? new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: ROLE_OPERATOR, clientName: "Hidden World Operator", token }) : null;

if (!bridge) {
  $("unauth").hidden = false;
  $("bridge-state").textContent = "トークンがありません";
} else {
  bridge.onState((s) => {
    const label = { idle: "未接続", connecting: "接続しています…", ready: "サーバー接続中", unauthorized: "認証できません", reconnecting: "再接続を待っています…" }[s.kind];
    $("bridge-state").textContent = label;
    if (s.kind === "unauthorized") {
      $("unauth").hidden = false;
      $("unauth-reason").textContent = s.reason;
    }
    if (s.kind === "ready") $("unauth").hidden = true;
  });
  bridge.onMessage((e) => {
    switch (e.type) {
      case MSG.PUBLIC:
        onPublic(e.payload as unknown as PublicState);
        break;
      case MSG.PAIRING:
        pairing = { ...(e.payload as unknown as { code: string; expiresInMs: number }), at: performance.now() };
        renderPairing();
        break;
      case MSG.RESULT:
        onResult(e.payload as unknown as ResultPayload);
        break;
      case "game.notice": {
        const n = e.payload as { ok: boolean; message: string };
        $("lobby-notice").textContent = n.ok ? "" : n.message;
        if (!n.ok) toast("info", n.message);
        break;
      }
    }
  });
  bridge.start();
}

// 操作は 1 つずつ送り、結果（新しいリビジョン）を受け取ってから次を送る。
// 連打でも「古い状態への操作」として拒否されず、押した順に確実に適用される。
const actionQueue: { action: string; target?: string | number }[] = [];
let inFlight: { commandId: string; puzzleId: string; sentAt: number } | null = null;
let knownRevision = -1;

function sendAction(action: string, target?: string | number): void {
  if (!pub?.puzzleId || !bridge) return;
  if (actionQueue.length >= 8) return; // 押しっぱなしで溜めすぎない
  actionQueue.push({ action, ...(target !== undefined ? { target } : {}) });
  pumpActions();
}

function pumpActions(): void {
  if (!bridge || !pub?.puzzleId) return;
  // 応答が 2 秒来なければ詰まりを解く（命令は再送しない）
  if (inFlight && performance.now() - inFlight.sentAt > 2000) inFlight = null;
  if (inFlight || actionQueue.length === 0) return;
  const next = actionQueue.shift()!;
  const commandId = crypto.randomUUID();
  const revision = Math.max(knownRevision, pub.revision);
  const sent = bridge.send(MSG.ACTION, { commandId, puzzleId: pub.puzzleId, action: next.action, expectedRevision: revision, ...(next.target !== undefined ? { target: next.target } : {}) });
  if (sent) inFlight = { commandId, puzzleId: pub.puzzleId, sentAt: performance.now() };
  else actionQueue.length = 0;
}

function sendControl(p: ControlPayload): void {
  bridge?.send(MSG.CONTROL, p);
}

function onResult(r: ResultPayload): void {
  if (inFlight?.commandId === r.commandId) {
    inFlight = null;
    if (r.revision >= 0) knownRevision = r.revision;
    // 拒否されたら残りの操作は捨てる（前提が崩れているため）
    if (!r.accepted) actionQueue.length = 0;
    queueMicrotask(pumpActions);
  }
  if (r.accepted) {
    if (r.consequence === "set" || r.consequence === "moved") sound.play("click");
    return;
  }
  freqPending = null;
  // 拒否は理由を出す（古い画面からの操作・盤外への移動など）
  if (r.reason !== "OUT_OF_RANGE") toast("info", r.reasonText ?? "操作できません");
}

// ---------------- 状態の反映 ----------------

function onPublic(s: PublicState): void {
  const prev = pub;
  pub = s;
  if (prev?.puzzleId !== s.puzzleId) {
    // 問題が変わったら溜まっている操作は捨てる
    actionQueue.length = 0;
    inFlight = null;
    knownRevision = s.revision;
  } else {
    knownRevision = Math.max(knownRevision, s.revision);
  }
  pubAt = performance.now();
  scene.update(s);
  if (s.lastEvent && s.lastEvent.seq !== lastEventSeq) {
    const first = lastEventSeq === 0;
    lastEventSeq = s.lastEvent.seq;
    if (!first) onEvent(s.lastEvent.kind, s.lastEvent.text);
  }
  if (s.mark && s.mark.seq !== lastMarkSeq) {
    const first = lastMarkSeq === 0 && prev === null;
    lastMarkSeq = s.mark.seq;
    if (!first) showMark(s.mark.label, s.mark.target);
  }
  render();
}

function onEvent(kind: string, text: string): void {
  toast(kind, text);
  switch (kind) {
    case "mistake":
      sound.play("mistake");
      flash("mistake");
      scene.burst("mistake");
      penaltyUntil = performance.now() + 450;
      $("timer").dataset.tone = "penalty";
      break;
    case "correct":
      sound.play("correct");
      break;
    case "stage_clear":
      sound.play("stageClear");
      flash("success");
      scene.burst("success");
      break;
    case "escaped":
      sound.play("escaped");
      flash("success");
      scene.burst("success");
      break;
    case "timeout":
      sound.play("timeout");
      flash("mistake");
      break;
    case "paused":
      sound.play("pause");
      break;
    case "resumed":
      sound.play("start");
      break;
  }
}

let toastTimer: ReturnType<typeof setTimeout> | undefined;
function toast(kind: string, text: string): void {
  const e = $("event");
  e.textContent = text;
  e.dataset.kind = kind;
  e.dataset.show = "1";
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (e.dataset.show = "0"), 4000);
}

function flash(kind: "mistake" | "success"): void {
  if (reduceMotion) return;
  const f = $("flash");
  f.dataset.kind = kind;
  requestAnimationFrame(() => requestAnimationFrame(() => (f.dataset.kind = "")));
}

let markTimer: ReturnType<typeof setTimeout> | undefined;
function showMark(label: string, target: string): void {
  const m = $("mark");
  m.textContent = label;
  m.hidden = false;
  sound.play("mark");
  document.querySelectorAll("[data-marked]").forEach((n) => n.removeAttribute("data-marked"));
  document.querySelectorAll<HTMLElement>(`[data-glyph="${CSS.escape(target)}"], [data-cell="${CSS.escape(target)}"]`).forEach((n) => (n.dataset.marked = "1"));
  clearTimeout(markTimer);
  markTimer = setTimeout(() => {
    m.hidden = true;
    document.querySelectorAll("[data-marked]").forEach((n) => n.removeAttribute("data-marked"));
  }, 5000);
}

/** 残り時間（サーバー基準）を受信からの経過で補間する。一時停止・練習・結果では止める。 */
function remainingNow(): number {
  if (!pub) return 0;
  const running = (pub.phase === "STAGE" || (pub.phase === "STAGE_CLEAR" && pub.stage > 0)) && !pub.paused;
  return Math.max(0, pub.remainingMs - (running ? performance.now() - pubAt : 0));
}

const fmt = (ms: number) => {
  const sec = Math.max(0, Math.ceil(ms / 1000));
  return `${String(Math.floor(sec / 60)).padStart(2, "0")}:${String(sec % 60).padStart(2, "0")}`;
};

function updateTimer(): void {
  const t = $("timer");
  if (!pub) {
    t.textContent = "--:--";
    return;
  }
  const ms = pub.phase === "RESULT" && pub.result ? pub.result.remainingMs : remainingNow();
  t.textContent = pub.phase === "TUTORIAL" || (pub.phase === "STAGE_CLEAR" && pub.stage === 0) ? "練習" : fmt(ms);
  if (performance.now() >= penaltyUntil) t.dataset.tone = pub.phase === "STAGE" && ms < 30_000 ? "bad" : pub.phase === "STAGE" && ms < 60_000 ? "warn" : "";
  // 残り 30 秒からは毎秒の警告音
  const sec = Math.ceil(ms / 1000);
  if (pub.phase === "STAGE" && !pub.paused && ms < 30_000 && sec !== lastTickSecond) {
    lastTickSecond = sec;
    sound.play("tick");
  }
}

function render(): void {
  const s = pub;
  if (!s) return;
  // ステージの印
  const pips = $("stage-pips");
  if (pips.childElementCount !== s.stageCount) {
    pips.replaceChildren(...Array.from({ length: s.stageCount }, (_, i) => {
      const p = el("div", "pip");
      p.append(el("span", "", `${i + 1} ${STAGE_NAMES[i] ?? ""}`));
      return p;
    }));
  }
  [...pips.children].forEach((p, i) => {
    const stage = i + 1;
    const done = s.phase === "RESULT" ? stage <= (s.result?.stagesCleared ?? 0) : stage < s.stage || (stage === s.stage && s.phase === "STAGE_CLEAR");
    (p as HTMLElement).dataset.state = done ? "done" : stage === s.stage && s.phase === "STAGE" ? "current" : "";
  });
  updateTimer();
  $("score").textContent = String(s.score);
  $("mistakes").textContent = String(s.mistakes);
  $("hints").textContent = s.phase === "LOBBY" ? "-" : String(s.hintsLeft);
  setChip($("role-operator"), "Operator", true);
  setChip($("role-decoder"), s.roles.decoder ? "Decoder 接続中" : "Decoder 未接続", s.roles.decoder);
  const dp = $("decoder-page");
  dp.hidden = !s.decoderPage || s.phase === "LOBBY" || s.phase === "RESULT";
  if (s.decoderPage) dp.textContent = `Decoder は ${s.decoderPage.page + 1}/${s.decoderPage.pageCount} ページを表示中`;

  // 重ね画面
  $("lobby").hidden = s.phase !== "LOBBY";
  $("result").hidden = s.phase !== "RESULT";
  $("paused").hidden = !s.paused;
  if (s.paused) {
    $("pause-reason").textContent = s.pauseReason ?? "まもなく再開します";
    $("pause-count").textContent = s.resumeInMs !== null ? String(Math.ceil(s.resumeInMs / 1000)) : "";
  }
  if (s.phase === "LOBBY") renderLobby(s);
  if (s.phase === "RESULT") renderResult(s);
  renderConsole(s);
}

function setChip(e: HTMLElement, text: string, ok: boolean): void {
  e.textContent = text;
  e.dataset.tone = ok ? "ok" : "bad";
}

function renderPairing(): void {
  if (!pairing) return;
  $("pair-code").textContent = pairing.code;
  const left = Math.max(0, pairing.expiresInMs - (performance.now() - pairing.at));
  $("pair-ttl").textContent = `有効 あと ${Math.ceil(left / 1000)} 秒・一回限り`;
}

// ---------------- ロビー・結果 ----------------

function renderLobby(s: PublicState): void {
  for (const r of document.querySelectorAll<HTMLInputElement>('input[name="difficulty"]')) r.checked = r.value === s.difficulty;
  $<HTMLInputElement>("tutorial").checked = s.tutorial;
  const wait = $("decoder-wait");
  wait.textContent = s.roles.decoder ? "Decoder 接続済み。準備ができたら開始。" : "Decoder の接続を待っています…（スマホのアプリでペアリングコードを入力）";
  wait.dataset.ok = s.roles.decoder ? "1" : "0";
  $<HTMLButtonElement>("start").disabled = !s.roles.decoder;
}

for (const r of document.querySelectorAll<HTMLInputElement>('input[name="difficulty"]')) {
  r.addEventListener("change", () => sendControl({ action: "setDifficulty", difficulty: r.value as ControlPayload["difficulty"] }));
}
$<HTMLInputElement>("tutorial").addEventListener("change", (e) => sendControl({ action: "setTutorial", tutorial: (e.target as HTMLInputElement).checked }));
$("start").addEventListener("click", () => {
  const raw = $<HTMLInputElement>("seed").value.trim();
  if (raw !== "" && !/^\d{1,10}$/.test(raw)) {
    $("lobby-notice").textContent = "問題番号は数字で入力してください";
    return;
  }
  sound.play("start");
  sendControl({ action: "start", ...(raw !== "" ? { seed: Number(raw) } : {}) });
});

function renderResult(s: PublicState): void {
  const r = s.result;
  if (!r) return;
  const out = $("result-outcome");
  out.textContent = r.outcome === "escaped" ? "脱出成功" : r.outcome === "timeout" ? "時間切れ" : "中断";
  out.dataset.outcome = r.outcome;
  $("result-rank").textContent = r.rank;
  $("result-score").textContent = String(r.score);
  $("result-stages").textContent = `${r.stagesCleared}/${s.stageCount}`;
  $("result-remaining").textContent = fmt(r.remainingMs);
  $("result-mistakes").textContent = String(r.mistakes);
  $("result-hints").textContent = String(r.hintsUsed);
  $("result-duration").textContent = fmt(r.durationMs);
  $("result-seed").textContent = `${r.seed}（${{ easy: "やさしい", normal: "ふつう", hard: "むずかしい" }[r.difficulty]}）`;
  const decoderOk = s.roles.decoder;
  $<HTMLButtonElement>("retry").disabled = !decoderOk;
  $<HTMLButtonElement>("new-game").disabled = !decoderOk;
}
$("retry").addEventListener("click", () => sendControl({ action: "retry" }));
$("new-game").addEventListener("click", () => sendControl({ action: "newGame" }));
$("to-lobby").addEventListener("click", () => sendControl({ action: "toLobby" }));

// ---------------- 操作盤 ----------------

function renderConsole(s: PublicState): void {
  const box = $("console");
  const obj = s.publicObjects;
  const show = (s.phase === "STAGE" || s.phase === "TUTORIAL" || s.phase === "STAGE_CLEAR") && obj !== null;
  box.hidden = !show;
  if (!show || !obj) {
    consoleKey = "";
    return;
  }
  const key = `${s.puzzleId}`;
  if (key !== consoleKey) {
    consoleKey = key;
    $("console-title").textContent = `${s.stage === 0 ? "練習 — " : `STAGE ${s.stage} — `}${KIND_TITLE[obj.kind]}`;
    $("console-help").textContent = KIND_HELP[obj.kind];
    const body = $("console-body");
    body.replaceChildren();
    if (obj.kind === "wiring") buildWiring(body, obj);
    if (obj.kind === "route") buildRoute(body, obj);
    if (obj.kind === "frequency") buildFrequency(body, obj);
  }
  const locked = s.phase !== "STAGE" && s.phase !== "TUTORIAL";
  box.querySelectorAll<HTMLButtonElement | HTMLInputElement>("button, input").forEach((b) => (b.disabled = locked || s.paused || b.dataset.done === "1"));
  if (obj.kind === "wiring") updateWiring(obj);
  if (obj.kind === "route") updateRoute(obj);
  if (obj.kind === "frequency") updateFrequency(obj);
}

function buildWiring(body: HTMLElement, w: WiringPublic): void {
  const id = el("div", "panel-id");
  id.append(el("div", "label", "盤番号"), el("div", "value", w.panelId));
  const terms = el("div", "terminals");
  for (const t of w.terminals) {
    const b = el("button", "terminal");
    b.dataset.index = String(t.index);
    b.dataset.glyph = t.glyph;
    b.setAttribute("aria-label", `端子 ${t.index + 1}: ${t.name}`);
    b.append(el("span", "key", String(t.index + 1)), el("span", "glyph", t.glyph), el("span", "name", t.name));
    b.addEventListener("click", () => sendAction("connect", t.index));
    terms.append(b);
  }
  body.append(id, terms);
}

function updateWiring(w: WiringPublic): void {
  for (const t of w.terminals) {
    const b = document.querySelector<HTMLButtonElement>(`.terminal[data-index="${t.index}"]`);
    if (!b) continue;
    b.dataset.connected = t.connectedOrder ? "1" : "0";
    b.dataset.done = t.connectedOrder ? "1" : "0";
    if (t.connectedOrder) b.disabled = true;
    b.querySelector(".order")?.remove();
    if (t.connectedOrder) b.append(el("span", "order", String(t.connectedOrder)));
  }
}

function buildRoute(body: HTMLElement, r: RoutePublic): void {
  const map = el("div", "map");
  const head = el("div", "map-row");
  head.append(el("div", "axis row", ""));
  for (let c = 0; c < r.size; c++) head.append(el("div", "axis", String.fromCharCode(65 + c)));
  map.append(head);
  for (let row = 0; row < r.size; row++) {
    const line = el("div", "map-row");
    line.append(el("div", "axis row", String(row + 1)));
    for (let c = 0; c < r.size; c++) {
      const name = `${String.fromCharCode(65 + c)}${row + 1}`;
      const cell = el("div", "cell", name);
      cell.dataset.cell = name;
      line.append(cell);
    }
    map.append(line);
  }
  const pad = el("div", "dpad");
  const dirs: [string, string, string][] = [["N", "n", "▲"], ["W", "w", "◀"], ["E", "e", "▶"], ["S", "s", "▼"]];
  for (const [dir, cls, label] of dirs) {
    const b = el("button", cls, label);
    b.setAttribute("aria-label", { N: "上へ", W: "左へ", E: "右へ", S: "下へ" }[dir]!);
    b.addEventListener("click", () => sendAction("move", dir));
    pad.append(b);
  }
  const center = el("div", "c", "");
  center.id = "route-pos";
  pad.append(center);
  body.append(map, pad);
}

function updateRoute(r: RoutePublic): void {
  const visited = new Set(r.visited);
  const hazards = new Set(r.revealedHazards);
  document.querySelectorAll<HTMLElement>(".cell").forEach((c) => {
    const n = c.dataset.cell!;
    c.dataset.pos = n === r.position ? "1" : "0";
    c.dataset.exit = n === r.exit ? "1" : "0";
    c.dataset.visited = visited.has(n) ? "1" : "0";
    c.dataset.hazard = hazards.has(n) ? "1" : "0";
    c.textContent = n === r.position ? "◉" : n === r.exit ? "G" : hazards.has(n) ? "✕" : n;
    c.setAttribute("aria-label", `${n}${n === r.position ? " 現在地" : ""}${n === r.exit ? " 出口" : ""}${hazards.has(n) ? " 危険" : ""}`);
  });
  $("route-pos").textContent = r.position;
}

let freqDragging = false;
let freqLocal = 0;
let freqSendTimer: ReturnType<typeof setTimeout> | undefined;
/** 送ったがまだサーバーの状態に反映されていない値（その間は手元の値を表示し続ける）。 */
let freqPending: number | null = null;

function buildFrequency(body: HTMLElement, f: FrequencyPublic): void {
  const lamps = el("div", "lamps");
  f.lamps.forEach((_, i) => {
    const l = el("div", "lamp");
    l.dataset.lamp = String(i);
    l.append(el("div", "bulb", ""), el("div", "lbl", `ランプ ${i + 1}`));
    lamps.append(l);
  });
  const tuner = el("div", "tuner");
  const readout = el("div", "readout mono");
  readout.id = "freq-readout";
  const slider = el("input");
  slider.type = "range";
  slider.min = String(f.min);
  slider.max = String(f.max);
  slider.id = "freq-slider";
  slider.setAttribute("aria-label", "周波数");
  slider.addEventListener("pointerdown", () => (freqDragging = true));
  slider.addEventListener("pointerup", () => (freqDragging = false));
  slider.addEventListener("input", () => setFreq(Number(slider.value)));
  const steps = el("div", "steps");
  for (const d of [-10, -1, 1, 10]) {
    const b = el("button", "", d > 0 ? `+${d}` : String(d));
    b.addEventListener("click", () => setFreq(freqLocal + d));
    steps.append(b);
  }
  const lock = el("button", "primary lock-btn", "固定（受信）");
  lock.addEventListener("click", () => {
    flushFreq();
    sendAction("lock", 0);
  });
  tuner.append(readout, slider, steps, lock);
  body.append(lamps, tuner);
  freqLocal = f.value;
}

function setFreq(v: number): void {
  freqLocal = Math.min(99, Math.max(0, Math.round(v)));
  renderFreq();
  clearTimeout(freqSendTimer);
  // つまみを動かしている間は 120ms ごとにまとめて送る
  freqSendTimer = setTimeout(flushFreq, 120);
}

function flushFreq(): void {
  clearTimeout(freqSendTimer);
  freqSendTimer = undefined;
  const p = pub?.publicObjects;
  if (p?.kind === "frequency" && p.value !== freqLocal) {
    freqPending = freqLocal;
    sendAction("setValue", freqLocal);
  }
}

function renderFreq(): void {
  const r = document.getElementById("freq-readout");
  if (r) r.innerHTML = `${String(freqLocal).padStart(2, "0")}<small> MHz</small>`;
  const sl = document.getElementById("freq-slider") as HTMLInputElement | null;
  if (sl && !freqDragging) sl.value = String(freqLocal);
}

function updateFrequency(f: FrequencyPublic): void {
  f.lamps.forEach((on, i) => {
    const l = document.querySelector<HTMLElement>(`.lamp[data-lamp="${i}"]`);
    if (!l) return;
    l.dataset.on = on ? "1" : "0";
    l.querySelector(".bulb")!.textContent = on ? "●" : "○";
    l.setAttribute("aria-label", `ランプ ${i + 1}: ${on ? "点灯" : "消灯"}`);
  });
  // 送信待ち・反映待ちが無いときだけサーバーの値に合わせる
  if (freqPending !== null && f.value === freqPending) freqPending = null;
  if (!freqDragging && freqSendTimer === undefined && freqPending === null) freqLocal = f.value;
  renderFreq();
}

// ---------------- キーボード ----------------

window.addEventListener("keydown", (e) => {
  if (!pub || (pub.phase !== "STAGE" && pub.phase !== "TUTORIAL") || pub.paused) return;
  if ((e.target as HTMLElement).tagName === "INPUT" && (e.target as HTMLInputElement).type !== "range") return;
  const obj = pub.publicObjects;
  if (obj?.kind === "wiring" && /^[1-9]$/.test(e.key)) {
    const i = Number(e.key) - 1;
    const t = obj.terminals[i];
    if (t && !t.connectedOrder) sendAction("connect", i);
  }
  if (obj?.kind === "route") {
    const dir = { ArrowUp: "N", w: "N", ArrowDown: "S", s: "S", ArrowLeft: "W", a: "W", ArrowRight: "E", d: "E" }[e.key];
    if (dir) {
      e.preventDefault();
      sendAction("move", dir);
    }
  }
  if (obj?.kind === "frequency") {
    if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
      e.preventDefault();
      setFreq(freqLocal + (e.key === "ArrowRight" ? 1 : -1) * (e.shiftKey ? 10 : 1));
    }
    if (e.key === "Enter") {
      e.preventDefault();
      flushFreq();
      sendAction("lock", 0);
    }
  }
});

// ---------------- 設定 ----------------

const dlg = $<HTMLDialogElement>("settings");
$("settings-btn").addEventListener("click", () => {
  $<HTMLInputElement>("volume").value = String(Math.round(sound.volume * 100));
  $<HTMLInputElement>("mute").checked = sound.muted;
  $<HTMLInputElement>("reduce-motion").checked = reduceMotion;
  $<HTMLButtonElement>("abort").disabled = !pub || !(pub.phase === "STAGE" || pub.phase === "TUTORIAL" || pub.phase === "STAGE_CLEAR");
  dlg.showModal();
});
$<HTMLInputElement>("volume").addEventListener("input", (e) => {
  sound.setVolume(Number((e.target as HTMLInputElement).value) / 100);
  sound.play("click");
});
$<HTMLInputElement>("mute").addEventListener("change", (e) => sound.setMuted((e.target as HTMLInputElement).checked));
$<HTMLInputElement>("reduce-motion").addEventListener("change", (e) => applyReduceMotion((e.target as HTMLInputElement).checked));
$("abort").addEventListener("click", () => {
  if (confirm("プレイを中断して結果画面に進みます。よろしいですか？")) {
    sendControl({ action: "abort" });
    dlg.close();
  }
});

function applyReduceMotion(on: boolean): void {
  reduceMotion = on;
  localStorage.setItem("hiddenworld.reduceMotion", on ? "1" : "0");
  document.body.classList.toggle("reduce-motion", on);
  scene.setReducedMotion(on);
}
applyReduceMotion(reduceMotion || matchMedia("(prefers-reduced-motion: reduce)").matches);

// 時計とペアリング残り時間の表示更新
setInterval(() => {
  updateTimer();
  renderPairing();
}, 200);

// Machine Link 監視画面（PC ブラウザ）。表示・異常注入・停止・証跡出力を担う。開始操作は持たない。
import "./style.css";
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import { drawHud, type HudMirror } from "@sabera-hmi/hud-preview";
import { APP_ID, EQUIPMENT_IDS, ROLE_CONSOLE, type EquipmentState, type MachineSnapshot, type TimelineEvent } from "../server/protocol.ts";
import { CellView } from "./cell-view.ts";
import { TimelineStore, toCsv } from "./timeline.ts";

const $ = <T extends HTMLElement = HTMLElement>(id: string) => document.getElementById(id) as T;
const el = (tag: string, cls?: string, text?: string) => {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text !== undefined) e.textContent = text;
  return e;
};

const view = new CellView($("view"), $("labels"));
view.start();

const timeline = new TimelineStore();
let snapshot: MachineSnapshot | null = null;
let snapshotTimes: number[] = [];
let pairing: { code: string; expiresInMs: number; at: number } | null = null;

// ---- 接続 ----
// トークンを画面共有や履歴に残さないよう、読み取ったらアドレスバーから消す。
// 再読み込みに備えてこのタブの sessionStorage にだけ残す（タブを閉じると消える）。
const TOKEN_KEY = "machinelink.consoleToken";
const urlToken = tokenFromLocation();
if (urlToken) {
  sessionStorage.setItem(TOKEN_KEY, urlToken);
  history.replaceState(null, "", location.pathname + location.search);
}
const token = urlToken ?? sessionStorage.getItem(TOKEN_KEY);

const bridge = token
  ? new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: ROLE_CONSOLE, clientName: "Machine Link Console", token })
  : null;

if (!bridge) {
  $("unauth").hidden = false;
  setChip($("bridge-state"), "トークンなし", "bad");
} else {
  bridge.onState((s) => {
    const chip = $("bridge-state");
    switch (s.kind) {
      case "ready":
        setChip(chip, "サーバー接続中", "ok");
        $("unauth").hidden = true;
        break;
      case "connecting":
        setChip(chip, "接続しています…", "warn");
        break;
      case "reconnecting":
        setChip(chip, `再接続待ち ${Math.ceil(s.inMs / 1000)} 秒`, "warn");
        snapshot = null;
        break;
      case "unauthorized":
        setChip(chip, "認証できません", "bad");
        $("unauth").hidden = false;
        $("unauth-title").textContent = "監視画面を認証できません";
        $("unauth-reason").textContent = `${s.reason}（サーバーを再起動するとトークンが変わります）`;
        sessionStorage.removeItem(TOKEN_KEY);
        break;
      case "idle":
        setChip(chip, "未接続", "muted");
        break;
    }
  });
  bridge.onMessage((e) => {
    switch (e.type) {
      case "machine.state":
        snapshot = e.payload as unknown as MachineSnapshot;
        view.update(snapshot);
        snapshotTimes.push(performance.now());
        renderEquipment();
        break;
      case "machine.timeline":
        if (timeline.add((e.payload as unknown as { events: TimelineEvent[] }).events) > 0) timelineDirty = true;
        break;
      case "machine.pairing":
        pairing = { code: String(e.payload.code), expiresInMs: Number(e.payload.expiresInMs), at: performance.now() };
        break;
      case "hud.mirror":
        renderHud(e.payload as unknown as HudMirror);
        break;
    }
  });
  bridge.start();
}

function setChip(node: HTMLElement, text: string, tone: "ok" | "warn" | "bad" | "muted"): void {
  node.textContent = text;
  node.dataset.tone = tone;
}

// ---- 設備カード（構造は一度だけ作り、値だけ更新する） ----
const eqCards = new Map<string, { root: HTMLElement; mode: HTMLElement; speed: HTMLElement; count: HTMLElement; rev: HTMLElement; note: HTMLElement }>();
for (const id of EQUIPMENT_IDS) {
  const root = el("div", "eq");
  const head = el("div", "eq-head");
  const name = el("span", "eq-name", id);
  const mode = el("span", "chip");
  head.append(name, mode);
  const nums = el("div", "eq-nums mono");
  const speed = el("span");
  const count = el("span");
  const rev = el("span", "muted");
  nums.append(speed, count, rev);
  const note = el("div", "eq-note small");
  root.append(head, nums, note);
  root.dataset.name = id;
  $("equipment").append(root);
  eqCards.set(id, { root, mode, speed, count, rev, note });
}

const MODE_TONE: Record<string, "ok" | "warn" | "bad" | "muted"> = { RUNNING: "ok", ARMED: "warn", FAULT: "bad", STOPPED: "muted", IDLE: "muted" };
const STOP_REASON_JA: Record<string, string> = {
  WATCHDOG: "通信途絶または操作端末の離脱でウォッチドッグが停止",
  ARM_EXPIRED: "アーム期限切れ（開始されないまま 30 秒経過）",
  OPERATOR: "停止命令で停止",
  RESET: "リセット済み。開始するには再アームが必要",
};

function renderEquipment(): void {
  if (!snapshot) return;
  for (const eq of snapshot.equipment) {
    const c = eqCards.get(eq.equipmentId);
    if (!c) continue;
    c.root.querySelector(".eq-name")!.textContent = eq.name;
    setChip(c.mode, eq.faultCode ? `${eq.mode} ${eq.faultCode}` : eq.mode, MODE_TONE[eq.mode] ?? "muted");
    c.speed.textContent = `速度 ${eq.speedPct}%`;
    c.count.textContent = `通過 ${eq.count}`;
    c.rev.textContent = `rev ${eq.revision}`;
    c.note.textContent = noteFor(eq, snapshot.serverTimeMs);
    c.root.dataset.mode = eq.mode;
    const fn = document.querySelector<HTMLElement>(`.fault-name[data-name="${eq.equipmentId}"]`);
    if (fn && fn.textContent !== eq.name) fn.textContent = eq.name;
  }
  $("stats").textContent = `合格 ${snapshot.stats.passed} / 不合格 ${snapshot.stats.rejected}`;
}

function noteFor(eq: EquipmentState, serverNow: number): string {
  if (eq.mode === "FAULT") {
    return eq.faultActive ? "原因が残っています。原因を解消してから操作端末でリセット" : "原因は解消済み。操作端末でリセットしてください（自動では再開しません）";
  }
  if (eq.mode === "ARMED" && eq.armExpiresAtServerMs !== null) {
    return `アーム中: 残り ${Math.max(0, (eq.armExpiresAtServerMs - serverNow) / 1000).toFixed(1)} 秒`;
  }
  if (eq.stopReason) return STOP_REASON_JA[eq.stopReason] ?? eq.stopReason;
  return "";
}

// ---- 異常注入 ----
for (const id of EQUIPMENT_IDS) {
  const row = el("div", "row");
  const label = el("span", "label fault-name", id);
  label.dataset.name = id;
  const jam = el("button", "btn", "ジャム");
  const loss = el("button", "btn", "センサー欠落");
  const clear = el("button", "btn btn-ghost", "解消");
  clear.title = "注入した原因を解消する（リセットは操作端末から）";
  jam.addEventListener("click", () => bridge?.send("machine.fault", { equipmentId: id, faultCode: "JAM", action: "inject" }));
  loss.addEventListener("click", () => bridge?.send("machine.fault", { equipmentId: id, faultCode: "SENSOR_LOSS", action: "inject" }));
  clear.addEventListener("click", () => bridge?.send("machine.fault", { equipmentId: id, action: "clear" }));
  row.append(label, jam, loss, clear);
  $("fault-panel").append(row);
}
document.querySelectorAll<HTMLButtonElement>("[data-blackout]").forEach((b) =>
  b.addEventListener("click", () => bridge?.send("machine.inject", { kind: "commBlackout", durationMs: Number(b.dataset.blackout) })),
);
$<HTMLSelectElement>("delay").addEventListener("change", (ev) =>
  bridge?.send("machine.inject", { kind: "processDelay", ms: Number((ev.target as HTMLSelectElement).value) }),
);
$("all-stop").addEventListener("click", () => bridge?.send("machine.consoleStop", {}));

// ---- タイムライン ----
let timelineDirty = false;
const KIND_GROUP: Record<string, string> = { REQUEST: "cmd", ACCEPTED: "cmd", EXECUTED: "cmd", REJECTED: "cmd", FAULT: "fault", WATCHDOG: "fault", LINK: "fault", STATE: "state" };
$("tl-filter").addEventListener("change", () => (timelineDirty = true));

function renderTimeline(): void {
  const filter = $<HTMLSelectElement>("tl-filter").value;
  const all = timeline.all();
  const rows = all.filter((e) => filter === "all" || KIND_GROUP[e.kind] === filter).slice(-300).reverse();
  const body = $("tl-body");
  const frag = document.createDocumentFragment();
  for (const e of rows) {
    const tr = el("tr");
    tr.dataset.kind = e.kind;
    tr.append(
      el("td", "mono", String(e.seq)),
      el("td", "mono", (e.atServerMs / 1000).toFixed(2)),
      el("td", "kind", e.kind),
      el("td", "", e.equipmentId ?? "—"),
      el("td", "mono small", e.commandId ? e.commandId.slice(0, 8) : "—"),
      el("td", "", e.detail),
    );
    if (e.commandId) tr.title = `commandId ${e.commandId}${e.eventId ? ` / eventId ${e.eventId}` : ""}`;
    frag.append(tr);
  }
  body.replaceChildren(frag);
  $("tl-count").textContent = `${rows.length} / ${all.length} 件`;
}

$("tl-csv").addEventListener("click", () => {
  const blob = new Blob([toCsv(timeline.all())], { type: "text/csv;charset=utf-8" });
  const a = document.createElement("a");
  const stamp = new Date().toISOString().replace(/[:.]/g, "-");
  a.href = URL.createObjectURL(blob);
  a.download = `machine-link-timeline-${stamp}.csv`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
});

// ---- HUD ミラー ----
function renderHud(m: HudMirror): void {
  const canvas = $<HTMLCanvasElement>("hud");
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  const overflow = drawHud(ctx, m, undefined, { safeArea: true });
  const note = $("hud-note");
  note.textContent =
    `${m.mode === "LIVE" ? "実機（LIVE）" : "シミュレーター（SIM）"}の送信内容を推定フォントで再現。実機の文字サイズは未確認です。` +
    (overflow.length ? ` 枠からはみ出す要素: id ${overflow.join(", ")}` : "");
  // 注記は 2 行で省略表示するため、全文はツールチップで読めるようにする
  note.title = note.textContent;
}

// ---- 定期更新（低頻度の表示） ----
let frames = 0;
let fpsAt = performance.now();
let fps = 0;
function tick(): void {
  frames++;
  const now = performance.now();
  if (now - fpsAt >= 1000) {
    fps = (frames * 1000) / (now - fpsAt);
    frames = 0;
    fpsAt = now;
    snapshotTimes = snapshotTimes.filter((t) => now - t < 1000);
    $("perf").textContent = `${fps.toFixed(0)} fps · 描画 ${view.frameMs.toFixed(1)} ms · 状態 ${snapshotTimes.length} Hz`;
  }
  if (timelineDirty) {
    timelineDirty = false;
    renderTimeline();
  }
  if (pairing) {
    const left = Math.max(0, pairing.expiresInMs - (now - pairing.at));
    $("pair-code").textContent = pairing.code.replace(/(\d{3})(\d{3})/, "$1 $2");
    $("pair-ttl").textContent = `残り ${Math.ceil(left / 1000)} 秒`;
  }
  if (snapshot) {
    const wd = snapshot.watchdogMs;
    $("wd-ms").textContent = String(wd);
    const op = $("operator-state");
    if (!snapshot.operatorConnected) setChip(op, "操作端末なし", "muted");
    else if (snapshot.operatorSilenceMs !== null && snapshot.operatorSilenceMs > wd) setChip(op, "操作端末 応答なし", "bad");
    else setChip(op, "操作端末 接続中", "ok");
    const silence = snapshot.operatorSilenceMs;
    const bar = $("silence-bar");
    bar.style.width = `${silence === null ? 0 : Math.min(100, (silence / (wd * 1.5)) * 100)}%`;
    bar.dataset.tone = silence === null ? "muted" : silence > wd ? "bad" : silence > wd * 0.6 ? "warn" : "ok";
    $("silence-text").textContent = silence === null ? "受信なし" : `${silence.toFixed(0)} ms`;
    const bo = snapshot.injections.commBlackoutUntilMs;
    $("blackout-state").textContent = bo !== null ? `注入中 残り ${Math.max(0, (bo - snapshot.serverTimeMs) / 1000).toFixed(1)} 秒` : "";
    const sel = $<HTMLSelectElement>("delay");
    if (document.activeElement !== sel) sel.value = String(snapshot.injections.processDelayMs);
    renderEquipment();
  }
  requestAnimationFrame(tick);
}
requestAnimationFrame(tick);

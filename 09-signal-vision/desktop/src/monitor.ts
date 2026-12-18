import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import { APP_ID, MSG_FRAME, MSG_MODE, MSG_INJECT, type SignalFrame } from "../server/protocol.js";
const ROLE_MONITOR = "monitor";

const statusEl = document.getElementById("status")!;
const gridEl = document.getElementById("intersections")!;
const faultBtns = document.querySelectorAll<HTMLButtonElement>('[id^="fault-"]');

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({
  url: bridgeUrlFromLocation(),
  appId: APP_ID,
  role: ROLE_MONITOR,
  clientName: "Signal Vision Monitor",
  token,
});

const frames = new Map<string, SignalFrame>();

bridge.onState((s) => {
  statusEl.textContent = s.kind;
  statusEl.className = s.kind === "ready" ? "connected" : "";
});

bridge.onMessage((env) => {
  if (env.type === MSG_MODE) {
    faultBtns.forEach(btn => btn.classList.toggle("active", btn.id === "fault-" + env.payload.activeFault));
  }
  if (env.type !== MSG_FRAME) return;
  const f: Partial<SignalFrame> = env.payload;
  if (typeof f.intersectionId !== "string" || typeof f.frameId !== "string" ||
      typeof f.timestampMs !== "number" || !f.phase || !["RED", "GREEN", "TRANSITION", "UNKNOWN"].includes(f.phase) ||
      f.sourceMode !== "SIM" || !/^intersection_[ABC]$/.test(f.intersectionId)) return;
  const prev = frames.get(f.intersectionId);
  if (prev && prev.timestampMs >= f.timestampMs) return;
  frames.set(f.intersectionId, { frameId: f.frameId, intersectionId: f.intersectionId,
    timestampMs: f.timestampMs, phase: f.phase, sourceMode: f.sourceMode });
  renderGrid();
});

function renderGrid(): void {
  gridEl.replaceChildren(...[...frames.values()].map(f => {
    const age = Date.now() - f.timestampMs;
    const stale = age < 0 || age > 5000;
    const card = document.createElement("div");
    card.className = stale ? "card stale" : "card";
    const title = document.createElement("h2");
    title.textContent = f.intersectionId + " / SIM";
    const phase = document.createElement("div");
    phase.className = "phase " + (stale ? "UNKNOWN" : f.phase);
    phase.textContent = stale ? "UNKNOWN" : f.phase;
    card.append(title, phase, "age: " + (age / 1000).toFixed(1) + "s");
    return card;
  }));
}

faultBtns.forEach(btn => {
  btn.addEventListener("click", () => bridge.send(MSG_INJECT, { faultKind: btn.id.slice(6) }));
});
setInterval(renderGrid, 500);
bridge.start();

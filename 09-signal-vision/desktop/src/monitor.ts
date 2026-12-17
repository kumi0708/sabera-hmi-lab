import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { SignalFrame, FaultKind } from "../server/protocol.js";

const APP_ID = "signal-vision";
const ROLE_MONITOR = "monitor";

const statusEl = document.getElementById("status")!;
const gridEl = document.getElementById("grid")!;
const faultBtns = document.querySelectorAll<HTMLButtonElement>("[data-fault]");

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
  if (env.type === "signal.frame") {
    const f = env.payload as SignalFrame;
    frames.set(f.intersectionId, f);
    renderGrid();
  }
});

function renderGrid(): void {
  gridEl.innerHTML = [...frames.values()].map(f => {
    const ageMs = Date.now() - f.timestamp;
    const stale = ageMs > 5000;
    return `
      <div class="frame-card${stale ? " stale" : ""}">
        <div class="int-id">${f.intersectionId}</div>
        <div class="phase phase-${f.phase}">${f.phase}</div>
        <div class="remaining">${f.remainingMs >= 0 ? (f.remainingMs / 1000).toFixed(1) + "s" : "—"}</div>
        <div class="age">age: ${(ageMs / 1000).toFixed(1)}s</div>
        ${f.fault ? `<div class="fault">[FAULT: ${f.fault}]</div>` : ""}
      </div>`;
  }).join("");
}

faultBtns.forEach(btn => {
  btn.addEventListener("click", () => {
    const fault = btn.dataset.fault as FaultKind | "none";
    bridge.send("fault.inject", { fault });
  });
});

bridge.start();

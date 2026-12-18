import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { SensorFrame } from "../server/protocol.js";

const statusEl = document.getElementById("status")!;
const cardsEl = document.getElementById("cards")!;

type GraphKey = "accelX" | "accelZ" | "gyroX" | "baroHpa" | "roll" | "pitch";
const histories: Record<GraphKey, number[]> = {
  accelX: [], accelZ: [], gyroX: [], baroHpa: [], roll: [], pitch: []
};
const MAX_HISTORY = 60;

function ensureCards(): void {
  if (cardsEl.children.length > 0) return;
  const defs: Array<{ key: GraphKey; label: string; unit: string }> = [
    { key: "accelX", label: "ACCEL X", unit: "m/s²" },
    { key: "accelZ", label: "ACCEL Z", unit: "m/s²" },
    { key: "gyroX",  label: "GYRO X",  unit: "rad/s" },
    { key: "baroHpa",label: "BARO",    unit: "hPa" },
    { key: "roll",   label: "ROLL",    unit: "°" },
    { key: "pitch",  label: "PITCH",   unit: "°" },
  ];
  for (const d of defs) {
    cardsEl.innerHTML += `
      <div class="card" id="card-${d.key}">
        <div class="card-title">${d.label}</div>
        <span class="value" id="val-${d.key}">—</span>
        <span class="unit">${d.unit}</span>
        <canvas id="cv-${d.key}"></canvas>
      </div>`;
  }
}

function pushHistory(key: GraphKey, v: number): void {
  histories[key].push(v);
  if (histories[key].length > MAX_HISTORY) histories[key].shift();
}

function drawGraph(key: GraphKey): void {
  const cv = document.getElementById(`cv-${key}`) as HTMLCanvasElement | null;
  if (!cv) return;
  cv.width = cv.offsetWidth || 200;
  cv.height = 60;
  const data = histories[key];
  if (data.length < 2) return;
  const ctx = cv.getContext("2d")!;
  ctx.clearRect(0, 0, cv.width, cv.height);
  const min = Math.min(...data), max = Math.max(...data);
  const range = max - min || 1;
  ctx.strokeStyle = "#4477cc";
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  data.forEach((v, i) => {
    const x = (i / (data.length - 1)) * cv.width;
    const y = cv.height - ((v - min) / range) * cv.height;
    i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y);
  });
  ctx.stroke();
}

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({ url: bridgeUrlFromLocation(), appId: "sensorfusionlab", role: "monitor", clientName: "Sensor Fusion Dashboard", token });
bridge.onState((s) => { statusEl.textContent = s.kind === "ready" ? "ready / PC SIM" : s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });
bridge.onMessage((env) => {
  if (env.type === "sfl.status" && typeof env.payload.sourceKind === "string") {
    statusEl.textContent = "PC SIM / Android入力: " + env.payload.sourceKind.slice(0, 64);
  }
  if (env.type === "sensor.frame") {
    const f: Partial<SensorFrame> = env.payload;
    if (!f.accel || !f.gyro || ![f.accel.x, f.accel.z, f.gyro.x, f.baro ?? 0,
      f.fusedOrientation?.roll ?? 0, f.fusedOrientation?.pitch ?? 0].every(Number.isFinite)) return;
    ensureCards();
    const vals: Record<GraphKey, number> = {
      accelX: f.accel.x, accelZ: f.accel.z, gyroX: f.gyro.x,
      baroHpa: f.baro ?? 0,
      roll: f.fusedOrientation?.roll ?? 0, pitch: f.fusedOrientation?.pitch ?? 0,
    };
    for (const [key, val] of Object.entries(vals) as [GraphKey, number][]) {
      const el = document.getElementById(`val-${key}`);
      if (el) el.textContent = val.toFixed(3);
      pushHistory(key, val);
      drawGraph(key);
    }
  }
});
bridge.start();

import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { VjCommand, EffectName } from "../server/protocol.js";

const canvas = document.getElementById("cv") as HTMLCanvasElement;
const ctx = canvas.getContext("2d")!;
const statusEl = document.getElementById("status")!;
let currentEffect: EffectName = "none";
let intensity = 0;
let frame = 0;
let phase = 0;
let speed = 0.5;
let origin: { yaw: number; pitch: number } | undefined;
let dx = 0, dy = 0;

function resize(): void { canvas.width = innerWidth; canvas.height = innerHeight; }
window.addEventListener("resize", resize); resize();

function drawFrame(): void {
  frame++;
  phase += 0.1 + speed * 1.8;
  const W = canvas.width, H = canvas.height;
  // 最初に受けた姿勢を中央に置き、画面端では移動を緩やかに抑える。
  if (origin) {
    dx += (0.37 * Math.tanh((intensity - origin.yaw) * 10) - dx) * 0.28;
    dy += (0.34 * Math.tanh((origin.pitch - speed) * 11) - dy) * 0.28;
  }
  const cx = W * (0.5 + dx), cy = H * (0.5 + dy);
  ctx.fillStyle = "rgba(0,0,0,0.3)";
  ctx.fillRect(0, 0, W, H);

  if (currentEffect === "strobe" && frame % 4 < 2 * intensity) {
    ctx.fillStyle = `rgba(255,255,255,${intensity * 0.8})`;
    ctx.fillRect(0, 0, W, H);
  } else if (currentEffect === "wave") {
    ctx.strokeStyle = `hsl(${frame % 360},100%,50%)`;
    ctx.lineWidth = 2;
    ctx.beginPath();
    for (let x = 0; x < W; x++) {
      const y = cy + Math.sin((x / W - dx) * Math.PI * 4 + phase * 0.05) * H * 0.24 * intensity;
      x === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y);
    }
    ctx.stroke();
  } else if (currentEffect === "glitch") {
    for (let i = 0; i < 5 * intensity; i++) {
      ctx.fillStyle = `hsl(${Math.random() * 360},100%,50%)`;
      ctx.fillRect(Math.random() * W - W / 2, Math.random() * H, W * 2, 2 + Math.random() * 20);
    }
  } else if (currentEffect === "zoom") {
    ctx.save();
    ctx.translate(cx, cy);
    ctx.scale(1 + Math.sin(phase * 0.03) * 0.1 * intensity, 1 + Math.sin(phase * 0.03) * 0.1 * intensity);
    ctx.translate(-W / 2, -H / 2);
    ctx.strokeStyle = `hsla(${frame % 360},80%,60%,0.5)`;
    for (const size of [0.2, 0.5, 0.8]) {
      ctx.strokeRect(W * (1-size)/2, H * (1-size)/2, W * size, H * size);
    }
    ctx.restore();
  } else if (currentEffect === "kaleidoscope") {
    const slices = 8;
    ctx.save();
    ctx.translate(cx, cy);
    const radius = Math.min(W, H) * (0.11 + intensity * 0.21);
    ctx.lineWidth = 3;
    ctx.shadowBlur = 14;
    ctx.rotate(phase * 0.012);
    for (let i = 0; i < slices; i++) {
      ctx.rotate((Math.PI * 2) / slices);
      ctx.shadowColor = ctx.strokeStyle = `hsl(${(phase + intensity * 360 + i * 45) % 360},100%,60%)`;
      ctx.beginPath();
      ctx.moveTo(0, 0);
      ctx.bezierCurveTo(radius * 0.4, -radius * 0.5, radius * 0.7, radius * dy, radius, 0);
      ctx.bezierCurveTo(radius * 0.7, radius * 0.42, radius * 0.25, radius * dx, 0, 0);
      ctx.stroke();
    }
    ctx.fillStyle = "white";
    ctx.beginPath();
    ctx.arc(0, 0, 8, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  }
  requestAnimationFrame(drawFrame);
}
requestAnimationFrame(drawFrame);

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({ url: bridgeUrlFromLocation(), appId: "vjconductor", role: "operator", clientName: "VJ Conductor Stage", token });
bridge.onState((s) => { statusEl.textContent = s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });
bridge.onMessage((env) => {
  if (env.type === "vj.command") {
    const cmd: Partial<VjCommand> = env.payload;
    if (!cmd.effect || !["strobe", "zoom", "kaleidoscope", "glitch", "wave", "none"].includes(cmd.effect) ||
        typeof cmd.intensity !== "number" || cmd.intensity < 0 || cmd.intensity > 1) return;
    currentEffect = cmd.effect;
    intensity = cmd.intensity;
    speed = cmd.speed ?? 0.5;
    origin ??= { yaw: intensity, pitch: speed };
    statusEl.textContent = currentEffect + " · 強度 " + Math.round(intensity * 100) + "% · 速度 " + Math.round(speed * 100) + "%";
    document.querySelectorAll("button").forEach(b => b.classList.toggle("active", (b as HTMLButtonElement).dataset.effect === currentEffect));
  }
});
bridge.start();

document.querySelectorAll("button[data-effect]").forEach(btn => {
  btn.addEventListener("click", () => {
    const effect = (btn as HTMLButtonElement).dataset.effect as EffectName;
    bridge.send("vj.command", { commandId: `ui-${Date.now()}`, effect, intensity: 0.7, bpm: 120, timestamp: Date.now() });
  });
});

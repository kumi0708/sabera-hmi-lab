import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { VjCommand, EffectName } from "../server/protocol.js";

const canvas = document.getElementById("cv") as HTMLCanvasElement;
const ctx = canvas.getContext("2d")!;
const statusEl = document.getElementById("status")!;
let currentEffect: EffectName = "none";
let intensity = 0;
let frame = 0;

function resize(): void { canvas.width = innerWidth; canvas.height = innerHeight; }
window.addEventListener("resize", resize); resize();

function drawFrame(): void {
  frame++;
  const W = canvas.width, H = canvas.height;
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
      const y = H / 2 + Math.sin((x / W) * Math.PI * 4 + frame * 0.05) * H * 0.3 * intensity;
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
    ctx.translate(W / 2, H / 2);
    ctx.scale(1 + Math.sin(frame * 0.03) * 0.1 * intensity, 1 + Math.sin(frame * 0.03) * 0.1 * intensity);
    ctx.translate(-W / 2, -H / 2);
    ctx.strokeStyle = `hsla(${frame % 360},80%,60%,0.5)`;
    ctx.strokeRect(W * 0.1, H * 0.1, W * 0.8, H * 0.8);
    ctx.restore();
  } else if (currentEffect === "kaleidoscope") {
    const slices = 8;
    ctx.save();
    ctx.translate(W / 2, H / 2);
    for (let i = 0; i < slices; i++) {
      ctx.rotate((Math.PI * 2) / slices);
      ctx.strokeStyle = `hsl(${(frame + i * 45) % 360},100%,60%)`;
      ctx.beginPath();
      ctx.moveTo(0, 0);
      ctx.lineTo(Math.cos(frame * 0.02) * 200 * intensity, Math.sin(frame * 0.02) * 200 * intensity);
      ctx.stroke();
    }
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

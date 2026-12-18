import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";

const APP_ID = "gesturestudio";
const statusEl = document.getElementById("status")!;
const logEl = document.getElementById("log")!;
const canvas = document.getElementById("cv") as HTMLCanvasElement;
const ctx = canvas.getContext("2d")!;

const particles: Array<{ x: number; y: number; vx: number; vy: number; life: number; color: string }> = [];
const GESTURE_COLORS: Record<string, string> = {
  TAP: "#bb88ff", DOUBLE_TAP: "#ff88bb",
  SWIPE_LEFT: "#88bbff", SWIPE_RIGHT: "#88ffbb",
  SWIPE_UP: "#ffbb88", SWIPE_DOWN: "#88ffff", HOLD: "#ffff88",
};

function spawnParticles(kind: string): void {
  const color = GESTURE_COLORS[kind] ?? "#ffffff";
  const cx = canvas.width / 2, cy = canvas.height / 2;
  for (let i = 0; i < 30; i++) {
    const angle = Math.random() * Math.PI * 2;
    const speed = 2 + Math.random() * 4;
    particles.push({ x: cx, y: cy, vx: Math.cos(angle) * speed, vy: Math.sin(angle) * speed, life: 1, color });
  }
}

function drawFrame(): void {
  canvas.width = canvas.offsetWidth;
  canvas.height = canvas.offsetHeight;
  ctx.fillStyle = "rgba(5,5,10,0.3)";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  for (let i = particles.length - 1; i >= 0; i--) {
    const p = particles[i];
    if (!p) continue;
    p.x += p.vx; p.y += p.vy; p.life -= 0.02;
    if (p.life <= 0) { particles.splice(i, 1); continue; }
    ctx.globalAlpha = p.life;
    ctx.fillStyle = p.color;
    ctx.beginPath();
    ctx.arc(p.x, p.y, 3, 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.globalAlpha = 1;
  requestAnimationFrame(drawFrame);
}
requestAnimationFrame(drawFrame);

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({ url: bridgeUrlFromLocation(), appId: APP_ID, role: "monitor", clientName: "Gesture Studio Visualizer", token });
bridge.onState((s) => { statusEl.textContent = s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });
bridge.onMessage((env) => {
  if (env.type === "gesture.event") {
    const g = env.payload;
    if (typeof g.kind !== "string" || typeof g.timestamp !== "number" || typeof g.confidence !== "number") return;
    spawnParticles(g.kind);
    const entry = document.createElement("div");
    entry.className = "log-entry";
    for (const [cls, value] of Object.entries({ kind: g.kind, conf: (g.confidence * 100).toFixed(0) + "%", time: new Date(g.timestamp).toLocaleTimeString() })) {
      const span = document.createElement("span");
      span.className = "log-" + cls;
      span.textContent = value;
      entry.append(span);
    }
    logEl.prepend(entry);
    if (logEl.children.length > 50) logEl.lastElementChild?.remove();
  }
});
bridge.start();

import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { AgentSession, ReviewRequest } from "../server/protocol.js";

const APP_ID = "agentcommander";
const ROLE_MONITOR = "monitor";

const statusEl = document.getElementById("status")!;
const sessionsEl = document.getElementById("sessions")!;
const reviewsEl = document.getElementById("reviews")!;

const sessions = new Map<string, AgentSession>();
const reviews = new Map<string, ReviewRequest>();

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({
  url: bridgeUrlFromLocation(),
  appId: APP_ID,
  role: ROLE_MONITOR,
  clientName: "Agent Commander Dashboard",
  token,
});

bridge.onState((s) => { statusEl.textContent = s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });

bridge.onMessage((env) => {
  if (env.type === "agent.event") {
    const s: Partial<AgentSession> = env.payload;
    if (!isSession(s)) return;
    if (s.phase === "done" || s.phase === "failed") sessions.delete(s.sessionId);
    else sessions.set(s.sessionId, s);
    renderSessions();
  } else if (env.type === "review.request") {
    const r: Partial<ReviewRequest> = env.payload;
    if (!isReview(r)) return;
    reviews.set(r.requestId, r);
    renderReviews();
  }
});

bridge.start();

function renderSessions(): void {
  sessionsEl.innerHTML = [...sessions.values()].map(s => `
    <div class="session-card">
      <div class="session-name">${s.agentName}</div>
      <div class="session-task">${s.taskSummary}</div>
      <div class="progress-bar"><div class="progress-fill" style="width:${s.progress}%"></div></div>
      <div class="phase">${s.phase} · ${s.progress}%</div>
    </div>
  `).join("") || "<div style='color:#666;font-size:0.75rem'>セッションなし</div>";
}

function renderReviews(): void {
  reviewsEl.innerHTML = [...reviews.values()].slice(-5).map(r => `
    <div class="review-card">
      <span class="review-risk risk-${r.riskClass}">${r.riskClass.toUpperCase()}</span>
      <span style="font-size:0.75rem;margin-left:8px">${r.description}</span>
    </div>
  `).join("") || "<div style='color:#666;font-size:0.75rem'>レビューなし</div>";
}

function isSession(s: Partial<AgentSession>): s is AgentSession {
  return typeof s.sessionId === "string" && typeof s.agentName === "string" && typeof s.taskSummary === "string" &&
    ["planning", "executing", "reviewing", "done", "failed"].includes(s.phase ?? "") &&
    [s.progress, s.startedAt, s.updatedAt].every(Number.isFinite);
}

function isReview(r: Partial<ReviewRequest>): r is ReviewRequest {
  return typeof r.requestId === "string" && typeof r.sessionId === "string" && typeof r.agentName === "string" &&
    typeof r.description === "string" && ["low", "medium", "high", "critical"].includes(r.riskClass ?? "") &&
    Array.isArray(r.options) && r.options.every(o => typeof o === "string") && Number.isFinite(r.expiresAt);
}

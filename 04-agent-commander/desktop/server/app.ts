import { fileURLToPath } from "node:url";
import { BridgeServer } from "@sabera-hmi/communication/server";
import { makeSession, advanceSession, makeReview } from "./generator.js";
import type { AgentSession } from "./protocol.js";

export interface AgentCommanderServerOptions {
  port?: number;
  clock?: () => number;
}

export class AgentCommanderServer {
  readonly bridge: BridgeServer;
  private sessions: Map<string, AgentSession> = new Map();
  private timer: ReturnType<typeof setInterval> | null = null;
  private readonly clock: () => number;
  private tickCount = 0;

  constructor(opts: AgentCommanderServerOptions = {}) {
    const port = opts.port ?? Number(process.env.AGENT_COMMANDER_PORT ?? 8708);
    this.clock = opts.clock ?? (() => Date.now());
    this.bridge = new BridgeServer({
      pairingRoles: ["observer"], consoleRoles: ["monitor"],
      staticDir: fileURLToPath(new URL("../dist", import.meta.url)),
      port, appId: "agentcommander", serverName: "Agent Commander",
    });
  }

  async start(): Promise<void> {
    await this.bridge.start();
    this.timer = setInterval(() => this.tick(), 2_000);
  }

  async stop(): Promise<void> {
    if (this.timer) { clearInterval(this.timer); this.timer = null; }
    await this.bridge.stop();
  }

  private publishSession(s: AgentSession): void {
    const phase = { planning: "PLAN", executing: "IMPLEMENT", reviewing: "REVIEW", done: "DONE", failed: "FAILED" }[s.phase];
    this.bridge.broadcast("agent.event", c => c.role === "observer" ? {
      eventId: crypto.randomUUID(), sessionId: s.sessionId, phase, name: s.agentName,
      timestampMs: s.updatedAt, summary: s.taskSummary,
    } : s);
  }

  tick(): void {
    this.tickCount++;
    if (this.sessions.size < 5) {
      const s = makeSession(this.clock);
      this.sessions.set(s.sessionId, s);
      this.publishSession(s);
    }
    for (const [id, s] of this.sessions) {
      if (s.phase === "done" || s.phase === "failed") { this.sessions.delete(id); continue; }
      const updated = advanceSession(s, this.clock);
      this.sessions.set(id, updated);
      this.publishSession(updated);
      if (this.tickCount % 7 === 0 && updated.phase === "reviewing") {
        const req = makeReview(id, s.agentName, this.clock);
        // Android側には3段階しかないため、criticalは最高リスクとして表示する。
        this.bridge.broadcast("review.request", c => c.role === "observer" ? {
          ...req, riskClass: req.riskClass === "critical" ? "HIGH" : req.riskClass.toUpperCase(),
          summary: req.description, expiresAtMs: req.expiresAt,
        } : req);
      }
    }
  }
}

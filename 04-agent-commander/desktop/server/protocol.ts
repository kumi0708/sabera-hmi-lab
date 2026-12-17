// Agent Commander PC側プロトコル型定義
export type WorkflowPhase = "planning" | "executing" | "reviewing" | "done" | "failed";
export type RiskClass = "low" | "medium" | "high" | "critical";

export interface AgentSession {
  sessionId: string;
  agentName: string;
  taskSummary: string;
  phase: WorkflowPhase;
  progress: number;      // 0–100
  startedAt: number;
  updatedAt: number;
}

export interface ReviewRequest {
  requestId: string;
  sessionId: string;
  agentName: string;
  riskClass: RiskClass;
  description: string;
  options: string[];
  expiresAt: number;
}

export type AcMessage =
  | { type: "agent.event"; payload: AgentSession }
  | { type: "review.request"; payload: ReviewRequest }
  | { type: "review.ack"; payload: { requestId: string; chosenOption: string } };

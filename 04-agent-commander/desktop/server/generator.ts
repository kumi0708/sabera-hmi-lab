// デモ用エージェントイベント生成
import type { AgentSession, ReviewRequest, WorkflowPhase } from "./protocol.js";

const AGENTS = [
  { name: "DataAnalyst", tasks: ["データ収集と前処理", "統計分析", "レポート生成"] },
  { name: "CodeReviewer", tasks: ["コードスキャン", "脆弱性チェック", "PR作成"] },
  { name: "Orchestrator", tasks: ["サブタスク分割", "並列実行調整", "結果集約"] },
];

const PHASES: WorkflowPhase[] = ["planning", "executing", "reviewing", "done"];
const RISK: Array<ReviewRequest["riskClass"]> = ["low", "medium", "high", "critical"];

let sessionCounter = 0;
let reviewCounter = 0;

export function makeSession(clock: () => number): AgentSession {
  const agent = AGENTS[sessionCounter % AGENTS.length]!;
  const task = agent.tasks[Math.floor(Math.random() * agent.tasks.length)]!;
  sessionCounter++;
  return {
    sessionId: `session-${sessionCounter}`,
    agentName: agent.name,
    taskSummary: task,
    phase: "planning",
    progress: 0,
    startedAt: clock(),
    updatedAt: clock(),
  };
}

export function advanceSession(s: AgentSession, clock: () => number): AgentSession {
  if (s.phase === "failed" || s.phase === "done") return s;
  const phaseIdx = PHASES.indexOf(s.phase);
  const nextProgress = Math.min(s.progress + 15 + Math.floor(Math.random() * 10), 100);
  const nextPhase: WorkflowPhase =
    nextProgress >= 100 ? "done" : PHASES[Math.min(phaseIdx + (nextProgress > 60 ? 1 : 0), 3)]!;
  return { ...s, phase: nextPhase, progress: nextProgress, updatedAt: clock() };
}

export function makeReview(sessionId: string, agentName: string, clock: () => number): ReviewRequest {
  reviewCounter++;
  const riskClass = RISK[reviewCounter % RISK.length]!;
  return {
    requestId: `review-${reviewCounter}`,
    sessionId,
    agentName,
    riskClass,
    description: `${agentName}: 高コスト操作の実行許可を要求（リスク: ${riskClass}）`,
    options: ["承認", "却下", "詳細確認"],
    expiresAt: clock() + 60_000,
  };
}

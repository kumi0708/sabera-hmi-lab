package dev.saberahmilab.agentcommander.domain

object AcProtocol {
    const val APP_ID = "agentcommander"
    const val DEFAULT_PORT = 8708

    const val T_AGENT_EVENT = "agent.event"
    const val T_REVIEW_REQUEST = "review.request"
    const val T_REVIEW_NOTE = "review.note"

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** エージェント作業フェーズ */
enum class WorkflowPhase(val ja: String) {
    PLAN("計画"),
    IMPLEMENT("実装"),
    TEST("テスト"),
    REVIEW("レビュー"),
    DONE("完了"),
    FAILED("失敗"),
    WAITING("待機"),
}

/** レビューリスク分類 */
enum class RiskClass(val ja: String) {
    LOW("低"), MEDIUM("中"), HIGH("高"),
}

/** エージェントセッション */
data class AgentSession(
    val sessionId: String,
    val name: String,
    val phase: WorkflowPhase,
    val updatedAtMs: Long,
    val testsPassed: Int = 0,
    val testsFailed: Int = 0,
    val summary: String = "",
)

/** レビュー要求 */
data class ReviewRequest(
    val requestId: String,
    val sessionId: String,
    val riskClass: RiskClass,
    val summary: String,
    val changedFiles: Int,
    val expiresAtMs: Long,
    val acknowledged: Boolean = false,
)

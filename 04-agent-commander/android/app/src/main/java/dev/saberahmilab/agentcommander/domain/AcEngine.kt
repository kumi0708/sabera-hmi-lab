package dev.saberahmilab.agentcommander.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * エージェントセッション・レビューキューを管理するドメインエンジン。
 * イベントの重複・順序逆転に対応する（イベントIDで重複排除）。
 */
class AcEngine {
    private val _sessions = mutableMapOf<String, AgentSession>()
    private val _reviews = mutableMapOf<String, ReviewRequest>()
    private val processedEventIds = mutableSetOf<String>()

    val sessions: List<AgentSession> get() = _sessions.values.sortedByDescending { it.updatedAtMs }
    val reviews: List<ReviewRequest> get() = _reviews.values.filter { !it.acknowledged }.sortedBy { it.expiresAtMs }
    val pendingReviewCount: Int get() = reviews.size

    /** エージェントイベントを取り込む。重複は無視する。 */
    fun applyEvent(
        eventId: String,
        sessionId: String,
        name: String,
        phase: WorkflowPhase,
        timestampMs: Long,
        testsPassed: Int = 0,
        testsFailed: Int = 0,
        summary: String = "",
    ) {
        if (!processedEventIds.add(eventId)) return // 重複排除
        val existing = _sessions[sessionId]
        // 順序逆転: 既存より古いイベントは無視
        if (existing != null && timestampMs < existing.updatedAtMs) return
        _sessions[sessionId] = AgentSession(
            sessionId = sessionId,
            name = name,
            phase = phase,
            updatedAtMs = timestampMs,
            testsPassed = testsPassed,
            testsFailed = testsFailed,
            summary = summary,
        )
    }

    /** レビュー要求を登録する。同一IDは重複登録しない。 */
    fun addReviewRequest(req: ReviewRequest) {
        if (_reviews.containsKey(req.requestId)) return
        _reviews[req.requestId] = req
    }

    /** レビューを確認済みにする */
    fun acknowledgeReview(requestId: String, nowMs: Long): Boolean {
        val req = _reviews[requestId] ?: return false
        if (nowMs > req.expiresAtMs) return false // 期限切れは拒否
        _reviews[requestId] = req.copy(acknowledged = true)
        return true
    }

    /** 期限切れのレビュー要求を除去する */
    fun pruneExpired(nowMs: Long) {
        _reviews.entries.removeAll { (_, v) -> nowMs > v.expiresAtMs && !v.acknowledged }
    }

    fun session(id: String): AgentSession? = _sessions[id]

    /** デモ用: 3セッションを初期化する */
    fun loadDemo(nowMs: Long) {
        _sessions.clear(); _reviews.clear(); processedEventIds.clear()
        applyEvent("e1", "s1", "auth-service", WorkflowPhase.TEST, nowMs - 60_000, 12, 2, "JWT テスト実行中")
        applyEvent("e2", "s2", "ui-components", WorkflowPhase.IMPLEMENT, nowMs - 30_000, 0, 0, "コンポーネント実装中")
        applyEvent("e3", "s3", "api-gateway", WorkflowPhase.REVIEW, nowMs - 10_000, 28, 0, "レビュー待ち")
        addReviewRequest(ReviewRequest(
            requestId = "r1", sessionId = "s3",
            riskClass = RiskClass.MEDIUM,
            summary = "API エンドポイント追加（5ファイル変更）",
            changedFiles = 5,
            expiresAtMs = nowMs + 3_600_000,
        ))
    }

    fun reviewNotePayload(requestId: String, decision: String): JsonObject = buildJsonObject {
        put("requestId", requestId)
        put("decision", decision)
    }
}

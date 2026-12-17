package dev.saberahmilab.agentcommander.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

object AcHudId {
    const val SESSION_1 = 1
    const val SESSION_2 = 2
    const val SESSION_3 = 3
    const val HEADLINE = 4
    const val TEST_RESULT = 5
    const val REVIEW_COUNT = 6
}

/** グラス HUD シーンを構築する */
fun buildAcHud(
    sessions: List<AgentSession>,
    pendingReviews: Int,
): HudScene {
    fun phaseIcon(p: WorkflowPhase) = when (p) {
        WorkflowPhase.PLAN -> "📋"
        WorkflowPhase.IMPLEMENT -> "⚙"
        WorkflowPhase.TEST -> "🧪"
        WorkflowPhase.REVIEW -> "👁"
        WorkflowPhase.DONE -> "✓"
        WorkflowPhase.FAILED -> "✗"
        WorkflowPhase.WAITING -> "⏸"
    }

    fun sessionLine(s: AgentSession?) =
        if (s == null) "" else "${phaseIcon(s.phase)} ${s.name.take(16)} [${s.phase.ja}]"

    val headlineSession = sessions.firstOrNull()
    val headline = if (headlineSession != null) {
        val t = headlineSession.testsPassed + headlineSession.testsFailed
        if (t > 0) "通過 ${headlineSession.testsPassed}/${t}" else headlineSession.summary.take(24)
    } else "接続待ち"

    val testLine = sessions.firstOrNull { it.testsPassed + it.testsFailed > 0 }?.let { s ->
        val total = s.testsPassed + s.testsFailed
        "テスト ${s.testsPassed}/${total} (${s.name.take(10)})"
    } ?: ""

    val reviewLine = if (pendingReviews > 0) "⚠ レビュー確認 $pendingReviews 件" else ""

    return HudScene.of(
        listOf(
            HudText(AcHudId.SESSION_1, 10, 10, 220, 20, sessionLine(sessions.getOrNull(0))),
            HudText(AcHudId.SESSION_2, 10, 32, 220, 20, sessionLine(sessions.getOrNull(1))),
            HudText(AcHudId.SESSION_3, 10, 54, 220, 20, sessionLine(sessions.getOrNull(2))),
            HudText(AcHudId.HEADLINE, 10, 80, 220, 20, headline),
            HudText(AcHudId.TEST_RESULT, 10, 102, 220, 18, testLine),
            HudText(AcHudId.REVIEW_COUNT, 10, 122, 220, 18, reviewLine),
        )
    )
}

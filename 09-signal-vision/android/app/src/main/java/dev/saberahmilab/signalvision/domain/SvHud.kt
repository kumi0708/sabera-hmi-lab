package dev.saberahmilab.signalvision.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

object SvHudId {
    const val RESEARCH_LABEL = 1
    const val SOURCE_MODE = 2
    const val FRESHNESS = 3
    const val DATA_AGE = 4
    const val FAULT_STATUS = 5
}

/**
 * グラス HUD シーンを構築する。
 * 安全のため「RESEARCH / NOT FOR CROSSING」ラベルを常に表示する。
 * 行動指示（進め・渡れ等）は一切表示しない。
 */
fun buildSvHud(
    freshnessState: FreshnessState,
    sourceMode: SourceMode,
    ageMs: Long,
    faultKind: FaultKind,
): HudScene {
    val ageText = if (ageMs < 0) "データなし" else "${ageMs / 1000}秒前"
    val faultText = if (faultKind != FaultKind.NONE) "⚠ FAULT: ${faultKind.ja}" else ""

    return HudScene.of(listOf(
        HudText(SvHudId.RESEARCH_LABEL, 10, 10, 220, 20, "RESEARCH / NOT FOR CROSSING"),
        HudText(SvHudId.SOURCE_MODE, 10, 32, 220, 20, "ソース: ${sourceMode.ja}"),
        HudText(SvHudId.FRESHNESS, 10, 54, 220, 20, "鮮度: ${freshnessState.ja}"),
        HudText(SvHudId.DATA_AGE, 10, 76, 220, 20, ageText),
        HudText(SvHudId.FAULT_STATUS, 10, 98, 220, 20, faultText),
    ))
}

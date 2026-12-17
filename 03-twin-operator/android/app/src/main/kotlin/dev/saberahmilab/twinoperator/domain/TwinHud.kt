package dev.saberahmilab.twinoperator.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

/**
 * デジタルツイン状態を HudScene に変換する。Android 非依存。
 *
 * レイアウト（576×360 ピクセル）:
 *   ID 0  左上 — 対象 ID / モード（LIVE SIM / REPLAY / WHAT-IF）
 *   ID 1  右上 — シナリオ名
 *   ID 2  中央左 — 稼働率
 *   ID 3  中央右 — 待ち行列長
 *   ID 4  中央 — スループット
 *   ID 5  左下 — 電池 / 温度
 *   ID 6  右下 — 健全性
 */
object TwinHud {

    private const val W = 180
    private const val H = 36

    fun build(
        selected: EntityState?,
        scenario: ScenarioId,
        replayState: ReplayState,
        simTimeMs: Long,
    ): HudScene {
        val modeLabel = when (replayState) {
            ReplayState.LIVE     -> "LIVE SIM"
            ReplayState.PAUSED   -> "PAUSED"
            ReplayState.REPLAYING -> "REPLAY"
            ReplayState.WHAT_IF  -> "WHAT-IF"
        }
        val idLabel = selected?.let { "${it.entityId} ${modeLabel}" } ?: "--- ${modeLabel}"

        val utilizLabel = selected?.let { "USE ${it.metrics.utilizationPct.toInt()}%" } ?: "USE ---"
        val queueLabel  = selected?.let { "Q:${it.metrics.queueLength}" } ?: "Q:---"
        val tptLabel    = selected?.let { "%.1f/min".format(it.metrics.throughputPerMin) } ?: "---/min"

        val subLabel = selected?.let {
            when (it.entityType) {
                EntityType.AGV      -> it.metrics.batteryPct?.let { b -> "BAT ${b.toInt()}%" } ?: "BAT ---"
                EntityType.CONVEYOR -> it.metrics.temperatureDegC?.let { t -> "%.0f°C".format(t) } ?: "---°C"
                EntityType.CHARGER  -> it.metrics.batteryPct?.let { b -> "CHG ${b.toInt()}%" } ?: "CHG ---"
                EntityType.STORAGE  -> ""
            }
        } ?: ""

        val healthLabel = selected?.let { if (it.healthOk) "OK" else "FAULT" } ?: ""

        return HudScene.of(
            texts = listOf(
                HudText(id = 0, x = 8,   y = 8,   width = 360, height = H, text = idLabel),
                HudText(id = 1, x = 390, y = 8,   width = W,   height = H, text = scenario.id.uppercase()),
                HudText(id = 2, x = 8,   y = 160, width = W,   height = H, text = utilizLabel),
                HudText(id = 3, x = 390, y = 160, width = W,   height = H, text = queueLabel),
                HudText(id = 4, x = 180, y = 200, width = W,   height = H, text = tptLabel),
                HudText(id = 5, x = 8,   y = 318, width = W,   height = H, text = subLabel),
                HudText(id = 6, x = 390, y = 318, width = W,   height = H, text = healthLabel),
            ),
        )
    }
}

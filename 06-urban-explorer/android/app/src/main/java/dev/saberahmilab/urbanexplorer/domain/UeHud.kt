package dev.saberahmilab.urbanexplorer.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

object UeHudId {
    const val CATEGORY = 1
    const val NAME = 2
    const val DISTANCE = 3
    const val DATA_DATE = 4
    const val ACCURACY = 5
}

/** グラス HUD シーンを構築する。方位矢印は表示しない（絶対向き推定不可）。 */
fun buildUeHud(selection: PoiSelection?): HudScene {
    if (selection == null) {
        return HudScene.of(listOf(
            HudText(UeHudId.CATEGORY, 10, 10, 220, 24, ""),
            HudText(UeHudId.NAME, 10, 36, 220, 24, "位置情報待ち"),
            HudText(UeHudId.DISTANCE, 10, 62, 220, 20, ""),
            HudText(UeHudId.DATA_DATE, 10, 84, 220, 18, ""),
            HudText(UeHudId.ACCURACY, 10, 104, 220, 18, ""),
        ))
    }

    val poi = selection.poi
    val distText = if (selection.distanceM < 1000) {
        "直線 ${selection.distanceM.toInt()} m"
    } else {
        "直線 ${"%.1f".format(selection.distanceM / 1000)} km"
    }
    val accText = "GPS精度 ±${selection.positionAccuracyM.toInt()} m"

    return HudScene.of(listOf(
        HudText(UeHudId.CATEGORY, 10, 10, 220, 24, "${poi.category.icon} ${poi.category.ja}"),
        HudText(UeHudId.NAME, 10, 36, 220, 24, poi.name.take(20)),
        HudText(UeHudId.DISTANCE, 10, 62, 220, 20, distText),
        HudText(UeHudId.DATA_DATE, 10, 84, 220, 18, "データ: ${poi.datasetDate}"),
        HudText(UeHudId.ACCURACY, 10, 104, 220, 18, accText),
    ))
}

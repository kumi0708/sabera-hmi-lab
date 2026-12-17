package dev.saberahmilab.vjconductor.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

object HudId {
    const val STATUS = 0
    const val SCENE_NO = 1
    const val BPM = 2
    const val INTENSITY = 3
    const val SPEED = 4
    const val NEXT_SCENE = 5
    const val BEAT = 6
}

object VjHud {
    private const val W = 576
    private const val H = 360

    fun build(
        scene: VjScene,
        nextScene: VjScene,
        bpm: Float,
        params: VjParams,
        lock: InputLock,
        beatCount: Int,
    ): HudScene {
        val statusText = if (lock == InputLock.LOCKED) "LOCK" else "LIVE"
        val sceneNo = VjScene.entries.indexOf(scene) + 1
        val bpmStr = "${bpm.toInt()} BPM"
        val intensityBar = gaugeBar(params.intensity)
        val speedBar = gaugeBar(params.speed)
        val nextText = "NEXT: ${nextScene.ja}"
        val beatText = "$beatCount/4"

        return HudScene.of(listOf(
            HudText(HudId.STATUS, 10, 10, 120, 24, statusText),
            HudText(HudId.SCENE_NO, W / 2 - 30, H / 2 - 20, 60, 30, "SC$sceneNo"),
            HudText(HudId.BPM, W - 130, 10, 120, 24, bpmStr),
            HudText(HudId.INTENSITY, 10, H / 2 - 10, 160, 20, "INT $intensityBar"),
            HudText(HudId.SPEED, 10, H / 2 + 15, 160, 20, "SPD $speedBar"),
            HudText(HudId.NEXT_SCENE, 10, H - 30, 200, 20, nextText),
            HudText(HudId.BEAT, W - 80, H - 30, 70, 20, beatText),
        ))
    }

    fun idle(): HudScene = HudScene.of(listOf(
        HudText(HudId.STATUS, 10, 10, 120, 24, "--"),
        HudText(HudId.SCENE_NO, W / 2 - 30, H / 2 - 20, 60, 30, "--"),
        HudText(HudId.BPM, W - 130, 10, 120, 24, "--- BPM"),
        HudText(HudId.INTENSITY, 10, H / 2 - 10, 160, 20, "INT ---"),
        HudText(HudId.SPEED, 10, H / 2 + 15, 160, 20, "SPD ---"),
        HudText(HudId.NEXT_SCENE, 10, H - 30, 200, 20, "NEXT: ---"),
        HudText(HudId.BEAT, W - 80, H - 30, 70, 20, "-/-"),
    ))

    private fun gaugeBar(value: Float, len: Int = 8): String {
        val filled = (value * len).toInt().coerceIn(0, len)
        return "[" + "█".repeat(filled) + "░".repeat(len - filled) + "]"
    }
}

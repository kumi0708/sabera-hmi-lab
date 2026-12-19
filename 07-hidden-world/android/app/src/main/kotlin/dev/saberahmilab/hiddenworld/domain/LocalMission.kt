package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText
import kotlin.random.Random

/** PCなしの2人用。操作盤には問題と進捗だけを渡す。 */
class LocalMission(val minutes: Int, random: Random = Random.Default, val course: Course = Course.TOUCH) {
    enum class Course { TOUCH, VOICE }
    private val voice = course == Course.VOICE
    val size = when (minutes) { 10 -> 4; 8 -> 5; 6 -> 6; else -> error("難易度が不正です") }
    val codes = "ABCDEFGH".take(size).toList()
    private val keys = if (voice) "赤青白黄緑黒".take(size).toList() else codes
    private val wiring = keys.shuffled(random)
    private val targets = keys.shuffled(random)
    private val signals = (100..999).shuffled(random).take(size)
    private val channels = codes.shuffled(random).take(3)
    // 音声では右下から左上へ、タッチでは左上から右下へ進む。
    private val path = (List(size - 1) { 1 } + List(size - 1) { size })
        .shuffled(random).runningFold(0, Int::plus).let { if (voice) it.reversed() else it }

    enum class Stage(val label: String) {
        WIRE("01  配線"), GRID("02  通路"), RADIO("03  受信"), WIN("脱出成功"), LOSS("時間切れ")
    }

    data class Panel(
        val stage: Stage = Stage.WIRE, val step: Int = 0, val target: String = "",
        val position: Int = 0, val mistakes: Int = 0, val message: String = "",
    ) {
        val finished get() = stage == Stage.WIN || stage == Stage.LOSS
    }

    var panel = Panel(target = targets.first().toString())
        private set
    var remaining = minutes * 60_000L
        private set

    fun elapse(ms: Long) {
        if (panel.finished) return
        remaining = (remaining - ms.coerceAtLeast(0)).coerceAtLeast(0)
        if (remaining == 0L) panel = panel.copy(stage = Stage.LOSS, message = "")
    }

    fun enter(value: Int, source: Course = Course.TOUCH) {
        if (source != course) return
        val p = panel
        val next = p.step + 1
        val correct = when (p.stage) {
            Stage.WIRE -> value == wiring.indexOf(targets[p.step]) + 1
            Stage.GRID -> {
                val d = kotlin.math.abs(value % size - p.position % size) +
                    kotlin.math.abs(value / size - p.position / size)
                if (value !in 0 until size * size || d != 1) return
                value == path[next]
            }
            Stage.RADIO -> value == signals[codes.indexOf(channels[p.step])]
            else -> return
        }
        if (!correct) {
            panel = p.copy(mistakes = p.mistakes + 1, message = "誤操作  −10秒  ·  もう一度")
            elapse(10_000)
            return
        }
        panel = when (p.stage) {
            Stage.WIRE -> if (next == size) Panel(Stage.GRID, position = path.first(), mistakes = p.mistakes, message = "配線完了")
                else p.copy(step = next, target = targets[next].toString(), message = "接続成功")
            Stage.GRID -> if (next == path.lastIndex)
                Panel(Stage.RADIO, target = channels.first().toString(), mistakes = p.mistakes, message = "通路突破")
                else p.copy(step = next, position = value, message = "安全を確認")
            Stage.RADIO -> if (next == channels.size) Panel(Stage.WIN, mistakes = p.mistakes)
                else p.copy(step = next, target = channels[next].toString(), message = "受信成功")
            else -> p
        }
    }

    internal fun clues(): List<String> = when (panel.stage) {
        Stage.WIRE -> wiring.mapIndexed { i, c -> "$c : ${i + 1}" }
        Stage.GRID -> path.zipWithNext { a, b -> when (b - a) { 1 -> "右"; -1 -> "左"; size -> "下"; else -> "上" } }
            .drop(panel.step).chunked(4).map { it.joinToString("  ") }
        Stage.RADIO -> codes.mapIndexed { i, c -> "$c : ${signals[i]}" }
        else -> listOf("誤操作  ${panel.mistakes} 回")
    }

    fun hud(paused: Boolean): HudScene {
        val title = when {
            paused -> "一時停止"
            panel.stage == Stage.WIRE -> if (voice) "色と端子" else "記号と端子"
            panel.stage == Stage.GRID -> "残りの道順"
            panel.stage == Stage.RADIO -> if (voice) "暗証番号" else "周波数 MHz"
            else -> panel.stage.label
        }
        val rows = when {
            paused -> listOf("再開待ち")
            panel.stage == Stage.GRID || panel.finished -> clues()
            else -> clues().chunked(2).map { it.joinToString("     ") }
        }
        return compactHud(listOf("$title   ${HiddenHud.formatTime(remaining)}") + rows)
    }

    companion object {
        // 複数行の自動改行に依存せず、上下左右に余白を取る。
        fun compactHud(lines: List<String>): HudScene {
            require(lines.size in 1..4)
            return HudScene.of(lines.mapIndexed { id, text ->
                HudText(id, 80, 40 + id * 56, 416, 52, text)
            })
        }
    }
}

package dev.saberahmilab.hiddenworld.domain

import java.text.Normalizer
import dev.saberahmilab.hiddenworld.domain.LocalMission.Stage

/** 自由会話の一部を操作として拾わないよう、発話全体を照合する。 */
internal object VoiceCommands {
    sealed interface Command
    data class Choice(val value: Int, val label: String) : Command
    enum class Control : Command { CONFIRM, CANCEL, PAUSE, RESUME }

    private val spaces = Regex("[\\s、。！？!?]+")
    private val terminal = Regex("端子(?:番号)?([1-6])(?:番)?")
    private val radio = Regex("(?:暗証番号|コード)([1-9][0-9]{2})")
    private val resume = Regex("(?:(?:ゲームを?)?(?:再開|再会|さいかい|サイカイ|開始|スタート|すたーと|はじめる|始める|start)(?:して(?:ください)?)?){1,4}")

    fun parse(raw: String, panel: LocalMission.Panel, size: Int, paused: Boolean): Command? {
        if (panel.finished || size !in 4..6) return null
        val text = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase()
            .replace(spaces, "").map { ch ->
                val n = "〇一二三四五六七八九".indexOf(ch)
                if (n < 0) ch else '0' + n
            }.joinToString("")
        if (paused) return if (resume.matches(text)) Control.RESUME else null
        when (text) {
            "停止", "1時停止" -> return Control.PAUSE
            "決定" -> return Control.CONFIRM
            "取消", "取り消し", "取消し", "キャンセル" -> return Control.CANCEL
        }
        return when (panel.stage) {
            Stage.WIRE -> terminal.matchEntire(text)?.groupValues?.get(1)?.toInt()
                ?.takeIf { it <= size }?.let { Choice(it, "端子 $it") }
            Stage.GRID -> when (text) {
                "左", "ひだり" -> if (panel.position % size > 0) Choice(panel.position - 1, "左") else null
                "上", "うえ" -> if (panel.position / size > 0) Choice(panel.position - size, "上") else null
                else -> null
            }
            Stage.RADIO -> radio.matchEntire(text)?.groupValues?.get(1)?.toInt()?.let { Choice(it, "コード $it") }
            else -> null
        }
    }

    /** 外部PCM入力で確定通知が遅れるときだけ、変化が止まった候補を使う。 */
    class Interim(private val panel: LocalMission.Panel, private val size: Int, private val paused: Boolean) {
        var text = ""
            private set
        private var since = 0L

        fun update(raw: String, now: Long) {
            if (text == raw) return
            text = raw
            since = now
        }

        fun stable(now: Long): String? {
            val command = parse(text, panel, size, paused) ?: return null
            val wait = if (command == Control.RESUME) 500L else 1000L
            return text.takeIf { now - since >= wait }
        }
    }

    /** 候補を作ったときと問題・進捗が同じ場合だけ、一度だけ確定する。 */
    class Pending(val choice: Choice, private val panel: LocalMission.Panel, private val created: Long) {
        private var consumed = false
        fun confirm(current: LocalMission.Panel, now: Long): Int? {
            if (consumed || current != panel || now - created !in 0L until 12_000L) return null
            consumed = true
            return choice.value
        }
    }
}

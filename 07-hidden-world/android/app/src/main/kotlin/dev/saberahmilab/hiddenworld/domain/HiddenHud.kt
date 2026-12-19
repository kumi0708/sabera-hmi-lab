package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

/**
 * Decoder のグラス HUD（576×360・テキスト要素 0〜4）。
 *
 * PC の開発用 Decoder 画面（desktop/src/decoder-hud.ts）と同じ規則で組み立てる。両者の出力が一致することを
 * desktop/test/fixtures/hud-cases.json で確かめる（HiddenHudTest）。片方を変えたらもう片方も変え、フィクスチャを作り直す。
 *
 * 文字の実寸は未確認のため、推定プロファイル（全角 28px・半角 15px）で幅に収まるよう切り詰める。
 */
object HiddenHud {
    object Ids {
        const val TITLE = 0
        const val TIME = 1
        const val BODY = 2
        const val STATUS = 3
        const val HINT = 4
    }

    data class Slot(val x: Int, val y: Int, val width: Int, val height: Int)

    // 下端100pxを空ける。最大6×6の地図は全行を残すために左右に分ける。
    val TITLE = Slot(16, 16, 368, 36)
    val TIME = Slot(392, 16, 168, 36)
    val BODY = Slot(16, 52, 544, 132)
    val STATUS = Slot(16, 184, 544, 36)
    val HINT = Slot(16, 220, 544, 40)
    private val MAP_BODY = Slot(24, 16, 224, 244)
    private val MAP_TITLE = Slot(256, 16, 304, 40)
    private val MAP_TIME = Slot(256, 56, 304, 40)
    private val MAP_STATUS = Slot(256, 96, 304, 80)
    private val MAP_HINT = Slot(256, 176, 304, 84)

    const val EVENT_SHOW_MS = 8_000L
    const val HINT_GESTURES = "タップ:次 2回:前 長押し:合図"

    private const val NARROW_PX = 15
    private const val WIDE_PX = 28
    private const val FULL_DIGITS = "０１２３４５６７８９"
    private const val FULL_UPPER = "ＡＢＣＤＥＦＧＨ"

    /** 残り時間 mm:ss（秒は切り上げ）。 */
    fun formatTime(ms: Long): String {
        val total = ceilSec(ms)
        return "${(total / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"
    }

    private fun ceilSec(ms: Long): Long = if (ms <= 0) 0 else (ms + 999) / 1000

    private fun advance(cp: Int): Int = if (cp < 0x0100 || cp in 0xFF61..0xFF9F) NARROW_PX else WIDE_PX

    /** 推定プロファイルで幅に収まるよう末尾を「…」で切り詰める（「…」は全角扱い）。 */
    fun fitWidth(text: String, widthPx: Int): String {
        var w = 0
        text.codePoints().forEach { w += advance(it) }
        if (w <= widthPx) return text
        val budget = widthPx - WIDE_PX
        val sb = StringBuilder()
        w = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val a = advance(cp)
            if (w + a > budget) break
            sb.appendCodePoint(cp)
            w += a
            i += Character.charCount(cp)
        }
        return sb.toString().trimEnd() + "…"
    }

    private fun toFullDigit(n: Int): String = n.toString().map { FULL_DIGITS[it - '0'] }.joinToString("")

    /** ルートの秘密地図（全角で桁をそろえる。全角の等幅表示は実機で未確認）。 */
    fun routeMapLines(r: PuzzleSecret.Route): List<String> {
        val lines = mutableListOf("　" + FULL_UPPER.take(r.size))
        val hazards = r.hazards.toSet()
        for (row in 0 until r.size) {
            val sb = StringBuilder(toFullDigit(row + 1))
            for (col in 0 until r.size) {
                val name = "${'A' + col}${row + 1}"
                sb.append(
                    when (name) {
                        r.revealedPosition -> "◎"
                        r.start -> "Ｓ"
                        r.exit -> "Ｇ"
                        in hazards -> "×"
                        else -> "・"
                    },
                )
            }
            lines += sb.toString()
        }
        return lines
    }

    /** 秘密の 1 ページ分の本文（最大 7 行）。 */
    fun pageBody(secret: SecretState): String {
        val page = secret.hintPage
        val hints = secret.hints.map { "ヒント: $it" }
        var lines: List<String> = when (val p = secret.payload) {
            is PuzzleSecret.Wiring -> {
                val entries = p.entries.drop(page * 2).take(2)
                entries.map { e -> "盤 ${e.panelId}：${e.order.joinToString(" → ")}" }
            }
            is PuzzleSecret.Route -> if (page == 0) {
                routeMapLines(p)
            } else {
                listOf(
                    "開始 ${p.start} ／ 出口 ${p.exit}",
                    "× 危険 ${p.hazards.size} 区画",
                    p.revealedPosition?.let { "◎ 相手の位置 $it" } ?: "相手の位置は分からない",
                )
            }
            is PuzzleSecret.Frequency -> p.entries.drop(page * 3).take(3).map { "${it.lamps}：${it.low}〜${it.high}" }
        }
        val map = secret.payload is PuzzleSecret.Route && page == 0
        // 地図の位置と最短手数は右欄にまとめる。
        if (map) return lines.joinToString("\n")
        val room = 4 - lines.size
        if (room > 0 && hints.isNotEmpty()) {
            val withGap = room > hints.size // 区切りの空行を入れる余裕があるか
            val take = if (withGap) hints.size else room // 入りきらないときは新しいヒントを残す
            lines = lines + (if (withGap) listOf("") else emptyList()) + hints.takeLast(take)
        }
        return lines.joinToString("\n") { fitWidth(it, BODY.width) }
    }

    fun statusLine(pub: PublicState): String {
        if (pub.paused) {
            if (pub.resumeInMs != null) return "再開まで ${ceilSec(pub.resumeInMs)}"
            return "一時停止: ${pub.pauseReason ?: ""}"
        }
        val e = pub.lastEvent
        if (e != null && pub.serverMs - e.serverMs <= EVENT_SHOW_MS && e.kind != "info") {
            val prefix = when (e.kind) {
                "mistake" -> "× "
                "correct", "stage_clear" -> "○ "
                else -> ""
            }
            return prefix + e.text
        }
        pub.progress?.let { return "相手: ${it.text}" }
        return e?.text ?: ""
    }

    private fun text(id: Int, slot: Slot, body: String) = HudText(id, slot.x, slot.y, slot.width, slot.height, body)

    /** 公開状態（Decoder 向け）と秘密から HUD を作る。pub=null は PC 未接続。 */
    fun compose(pub: PublicState?, secret: SecretState?): HudScene = HudScene.of(composeTexts(pub, secret))

    fun composeTexts(pub: PublicState?, secret: SecretState?): List<HudText> {
        if (pub == null) {
            return listOf(text(Ids.TITLE, TITLE, "HIDDEN WORLD"), text(Ids.BODY, BODY, "PC に接続していません"), text(Ids.HINT, HINT, "スマホで接続してください"))
        }
        if (pub.phase == Phase.LOBBY) {
            return listOf(
                text(Ids.TITLE, TITLE, "HIDDEN WORLD 解析担当"),
                text(Ids.TIME, TIME, formatTime(pub.timeLimitMs)),
                text(Ids.BODY, BODY, "Operator の開始を待っています\n\n難易度: ${pub.difficulty.ja}\nチュートリアル: ${if (pub.tutorial) "あり" else "なし"}"),
                text(Ids.STATUS, STATUS, if (pub.operatorConnected) "Operator 接続中" else "Operator 未接続"),
            )
        }
        val r = pub.result
        if (pub.phase == Phase.RESULT && r != null) {
            val head = when (r.outcome) {
                "escaped" -> "脱出成功"
                "timeout" -> "時間切れ"
                else -> "中断"
            }
            return listOf(
                text(Ids.TITLE, TITLE, "結果: $head"),
                text(Ids.TIME, TIME, "RANK ${r.rank}"),
                text(Ids.BODY, BODY, "スコア ${r.score}\n達成 ${r.stagesCleared}/${pub.stageCount}\n残り ${formatTime(r.remainingMs)}\n誤操作 ${r.mistakes}　ヒント ${r.hintsUsed}"),
                text(Ids.HINT, HINT, "再挑戦は PC で選びます"),
            )
        }

        val kindLabel = pub.kind?.ja ?: ""
        val title = (if (pub.stage == 0) "練習 $kindLabel" else "STAGE ${pub.stage}/${pub.stageCount} $kindLabel").trim()
        val time = when {
            pub.paused -> "停止中"
            pub.stage == 0 -> "練習"
            else -> "残 ${formatTime(pub.remainingMs)}"
        }
        if (pub.phase == Phase.STAGE_CLEAR) {
            return listOf(
                text(Ids.TITLE, TITLE, title),
                text(Ids.TIME, TIME, time),
                text(Ids.BODY, BODY, if (pub.stage == 0) "練習 完了\n\n本編を始めます" else "STAGE ${pub.stage} 達成\n\n次の区画へ"),
                text(Ids.STATUS, STATUS, fitWidth(statusLine(pub), STATUS.width)),
            )
        }
        val out = mutableListOf(text(Ids.TITLE, TITLE, title), text(Ids.TIME, TIME, time))
        if (secret != null && secret.puzzleId == pub.puzzleId) {
            if (secret.payload is PuzzleSecret.Route && secret.hintPage == 0) {
                val position = secret.payload.revealedPosition
                val status = fitWidth(statusLine(pub), MAP_STATUS.width)
                val distance = secret.hints.getOrNull(1)?.removePrefix("出口まで")
                val info = listOfNotNull(position?.let { "◎ $it" }, distance).joinToString("  ")
                val detail = listOf(status, fitWidth(info, MAP_STATUS.width)).filter { it.isNotEmpty() }
                return listOfNotNull(
                    text(Ids.TITLE, MAP_TITLE, title),
                    text(Ids.TIME, MAP_TIME, time),
                    text(Ids.BODY, MAP_BODY, pageBody(secret)),
                    if (detail.isEmpty()) null else text(Ids.STATUS, MAP_STATUS, detail.joinToString("\n")),
                    text(Ids.HINT, MAP_HINT, "P1/${secret.pageCount} タップ:次\n2回:前 長押し:合図"),
                )
            }
            out += text(Ids.BODY, BODY, pageBody(secret))
            out += text(Ids.HINT, HINT, "P${secret.hintPage + 1}/${secret.pageCount} $HINT_GESTURES")
        } else {
            out += text(Ids.BODY, BODY, "問題を受信しています")
        }
        val status = statusLine(pub)
        if (status.isNotEmpty()) out += text(Ids.STATUS, STATUS, fitWidth(status, STATUS.width))
        return out.sortedBy { it.id }
    }
}

/** グラス入力の意味。ヒントは得点が減るためグラスからは使わず、スマホの確認を経る。 */
enum class GlassIntent { NEXT_PAGE, PREVIOUS_PAGE, PING }

object GlassControls {
    fun intentFor(kind: GestureKind): GlassIntent = when (kind) {
        GestureKind.TAP -> GlassIntent.NEXT_PAGE
        GestureKind.DOUBLE_TAP -> GlassIntent.PREVIOUS_PAGE
        GestureKind.HOLD -> GlassIntent.PING
    }
}

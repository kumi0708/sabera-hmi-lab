package dev.saberahmilab.projectiondirector.domain

import dev.saberahmilab.core.hud.HudImage
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** HUD を組み立てるのに必要な、PC 状態以外の端末側の事情。 */
data class HudContext(
    /** PC と調整できる状態でつながっているか。 */
    val pcReady: Boolean,
    /** 頭の向きで調整する状態（長押しで入る）。 */
    val headArmed: Boolean,
    /** 直近の拒否・注意（短い文）。 */
    val notice: String?,
)

/**
 * グラスの HUD（SPEC: 上段 PROJECTOR / EDIT・LOCK / 接続、中央に四角形の略図と選択頂点・X/Y・増分、下段に操作の案内）。
 * 略図は座標の文字を入れない相対図。文字は HudText、略図は 1 枚の HudImage にする。
 * 純粋関数（同じ入力なら同じ出力）なので JVM でテストできる。
 */
object ProjectionHud {
    // 576×360 のキャンバス。安全余白 16px の内側に置く
    const val THUMB_X = 16
    const val THUMB_Y = 60
    const val THUMB_W = 240
    const val THUMB_H = 150

    /** 略図で枠の外へ張り出す余地（PC は出力の 25% までの張り出しを許す）。 */
    private const val OVERHANG = 0.15

    fun compose(s: ProjectionState?, ctx: HudContext): HudScene {
        val texts = mutableListOf<HudText>()
        val link = if (ctx.pcReady) "PC:OK" else "PC:--"
        if (s == null) {
            texts += HudText(0, 16, 16, 544, 36, "PROJECTOR  ----  $link")
            texts += HudText(4, 272, 104, 288, 40, if (ctx.pcReady) "状態を待っています" else "PC 未接続")
            texts += HudText(5, 16, 300, 544, 44, "スマホで PC に接続してください")
            return HudScene.of(texts)
        }
        val mode = if (s.locked) "LOCK" else "EDIT"
        val dark = if (s.blackout) "  暗転" else ""
        texts += HudText(0, 16, 16, 544, 36, "PROJECTOR  $mode$dark  $link")
        val c = s.selectedCorner
        val p = s.corners[c]
        texts += HudText(1, 272, 60, 288, 40, "頂点 ${c + 1} ${PdProtocol.CORNER_LABELS[c]}")
        texts += HudText(2, 272, 104, 288, 40, "X ${p.x}  Y ${p.y}")
        texts += HudText(3, 272, 148, 288, 40, "増分 ${s.stepMode.ja} ${s.stepPx}px")
        val status = when {
            !ctx.pcReady -> "PC 未接続: 調整停止"
            s.locked -> "編集ロック中"
            ctx.headArmed -> "頭の向きで移動中"
            else -> ctx.notice
        }
        if (!status.isNullOrBlank()) texts += HudText(4, 272, 192, 288, 40, shortStatus(status))
        val hint = when {
            !ctx.pcReady -> "再接続を待っています"
            s.locked -> "スマホでロックを解除"
            ctx.headArmed -> "長押し:確定  タップ:次の頂点"
            else -> "タップ:次の頂点 ダブル:粗/細 長押し:頭で移動"
        }
        texts += HudText(5, 16, 300, 544, 44, hint)
        return HudScene.of(texts, listOf(thumbnail(s, ctx)))
    }

    private const val MAX_STATUS_CHARS = 16

    /** グラスには理由の最初の一文だけを出す（詳細はスマホと PC に出る）。 */
    fun shortStatus(text: String): String =
        text.substringBefore("（").substringBefore("。").trim().ifEmpty { text }.take(MAX_STATUS_CHARS)

    /**
     * 四角形の略図（グレースケール、0=黒=非表示）。出力の枠は暗い点線、四角形は明るい線、選択中の頂点は白の四角。
     * PC から切れているときは全体を暗くし、調整が止まっていることを示す。
     */
    fun thumbnail(s: ProjectionState, ctx: HudContext): HudImage {
        val w = THUMB_W
        val h = THUMB_H
        val px = ByteArray(w * h)
        val dim = !ctx.pcReady || s.locked
        // 出力の縦横比を保って、張り出し分の余白を含めて収める
        val spanX = 1 + 2 * OVERHANG
        val spanY = 1 + 2 * OVERHANG
        val aspect = s.outputWidth.toDouble() / s.outputHeight
        val scale = min((w - 4) / (spanX * aspect), (h - 4) / spanY)
        val ox = (w - spanX * aspect * scale) / 2 + OVERHANG * aspect * scale
        val oy = (h - spanY * scale) / 2 + OVERHANG * scale
        fun map(p: NormPt): Pair<Int, Int> = Pair(
            (ox + p.x * aspect * scale).roundToInt().coerceIn(0, w - 1),
            (oy + p.y * scale).roundToInt().coerceIn(0, h - 1),
        )
        // 出力の枠（点線）
        val frame = listOf(NormPt(0.0, 0.0), NormPt(1.0, 0.0), NormPt(1.0, 1.0), NormPt(0.0, 1.0)).map(::map)
        for (i in 0 until 4) line(px, w, h, frame[i], frame[(i + 1) % 4], if (dim) 40 else 70, dashed = true, thick = 1)
        // 四角形
        val q = s.cornersNorm.map(::map)
        val lineLevel = if (dim) 110 else 210
        for (i in 0 until 4) line(px, w, h, q[i], q[(i + 1) % 4], lineLevel, dashed = false, thick = 2)
        // 頂点。選択中は大きな白い四角（頭で移動中は中抜き枠を足して区別）
        q.forEachIndexed { i, (x, y) ->
            if (i == s.selectedCorner) {
                fillRect(px, w, h, x - 5, y - 5, 11, 11, if (dim) 140 else 255)
                if (ctx.headArmed && !dim) strokeRect(px, w, h, x - 9, y - 9, 19, 19, 255)
            } else {
                fillRect(px, w, h, x - 2, y - 2, 5, 5, if (dim) 90 else 170)
            }
        }
        val key = buildString {
            append("${s.outputWidth}x${s.outputHeight}|")
            s.corners.forEach { append("${it.x},${it.y};") }
            append("|${s.selectedCorner}|$dim|${ctx.headArmed}")
        }
        return HudImage(0, THUMB_X, THUMB_Y, w, h, px, key)
    }

    private fun set(px: ByteArray, w: Int, h: Int, x: Int, y: Int, v: Int) {
        if (x !in 0 until w || y !in 0 until h) return
        val i = y * w + x
        // 重なったら明るい方を残す
        if ((px[i].toInt() and 0xFF) < v) px[i] = v.toByte()
    }

    private fun line(px: ByteArray, w: Int, h: Int, a: Pair<Int, Int>, b: Pair<Int, Int>, v: Int, dashed: Boolean, thick: Int) {
        var x0 = a.first
        var y0 = a.second
        val x1 = b.first
        val y1 = b.second
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        var n = 0
        while (true) {
            if (!dashed || (n / 4) % 2 == 0) {
                for (t in 0 until thick) {
                    set(px, w, h, x0 + t, y0, v)
                    set(px, w, h, x0, y0 + t, v)
                }
            }
            n++
            if (x0 == x1 && y0 == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x0 += sx }
            if (e2 <= dx) { err += dx; y0 += sy }
        }
    }

    private fun fillRect(px: ByteArray, w: Int, h: Int, x: Int, y: Int, rw: Int, rh: Int, v: Int) {
        for (yy in max(0, y) until min(h, y + rh)) for (xx in max(0, x) until min(w, x + rw)) set(px, w, h, xx, yy, v)
    }

    private fun strokeRect(px: ByteArray, w: Int, h: Int, x: Int, y: Int, rw: Int, rh: Int, v: Int) {
        for (xx in x until x + rw) { set(px, w, h, xx, y, v); set(px, w, h, xx, y + rh - 1, v) }
        for (yy in y until y + rh) { set(px, w, h, x, yy, v); set(px, w, h, x + rw - 1, yy, v) }
    }
}

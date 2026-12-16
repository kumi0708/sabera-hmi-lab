package dev.saberahmilab.core.hud

/**
 * 576×360 論理キャンバスの共通グリッド（MASTER_SPEC 6章の3階層: 見出し・主情報・状態/操作案内）。
 * 座標は設計値で、実機で調整する。アプリは独自配置にしてよいが、安全余白は守る。
 */
object HudGrid {
    const val MARGIN = CanvasLimits.SAFE_MARGIN
    const val CONTENT_WIDTH = CanvasLimits.WIDTH - MARGIN * 2

    /** 上段（見出し・モード表示）y=16–50。 */
    val header = HudRect(MARGIN, 16, CONTENT_WIDTH, 34)

    /** 中段（主情報）y=64–240。 */
    val main = HudRect(MARGIN, 64, CONTENT_WIDTH, 176)

    /** 下段（状態・操作案内）y=260–344。 */
    val footer = HudRect(MARGIN, 260, CONTENT_WIDTH, 84)
}

data class HudRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height

    /** 左から比率 [from, to) の範囲を切り出す。 */
    fun columns(from: Float, to: Float): HudRect {
        val x0 = x + (width * from).toInt()
        val x1 = x + (width * to).toInt()
        return HudRect(x0, y, x1 - x0, height)
    }

    fun rows(fromPx: Int, heightPx: Int): HudRect = HudRect(x, y + fromPx, width, heightPx)

    fun text(id: Int, body: String): HudText = HudText(id, x, y, width, height, Utf8Text.fit(body))
}

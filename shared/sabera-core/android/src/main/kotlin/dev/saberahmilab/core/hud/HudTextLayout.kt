package dev.saberahmilab.core.hud

/**
 * グラスのキャンバス文字の寸法プロファイル。
 *
 * SDK にはキャンバス文字のサイズ指定が無く、公式資料にも実寸の記載が無い（**未確認**）。
 * [ASSUMED] は実機より大きめに見積もった推定値で、これで収まるレイアウトなら実機でもはみ出しにくい。
 * 実機入手後に `tools/hud-calibration` の手順で測り、[measured] を作って置き換える。
 */
data class GlassFontProfile(
    val name: String,
    val lineHeightPx: Int,
    /** 全角（CJK・かな・全角記号）1文字の送り幅。 */
    val wideAdvancePx: Int,
    /** 半角（ASCII）1文字の送り幅。 */
    val narrowAdvancePx: Int,
    val isMeasured: Boolean,
) {
    companion object {
        val ASSUMED = GlassFontProfile("推定（未校正）", lineHeightPx = 32, wideAdvancePx = 28, narrowAdvancePx = 15, isMeasured = false)

        fun measured(lineHeightPx: Int, wideAdvancePx: Int, narrowAdvancePx: Int) =
            GlassFontProfile("実測", lineHeightPx, wideAdvancePx, narrowAdvancePx, isMeasured = true)
    }

    fun advanceOf(codePoint: Int): Int = if (isNarrow(codePoint)) narrowAdvancePx else wideAdvancePx

    /** 必要な高さ（行数 × 行高）。 */
    fun heightFor(lines: Int): Int = lines * lineHeightPx

    private fun isNarrow(cp: Int): Boolean = cp < 0x0100 || cp in 0xFF61..0xFF9F
}

data class LaidOutText(
    val lines: List<String>,
    /** 矩形に入る行数。 */
    val visibleLines: Int,
    /** 高さ方向にはみ出している（グラスでは表示されない部分がある）。 */
    val overflow: Boolean,
    /** 最も長い行の幅 px。 */
    val maxLineWidthPx: Int,
)

/**
 * 左揃え・矩形内折り返し・はみ出し非表示（公式資料の記述）をプロファイルで近似する。
 * 折り返し規則（単語単位か文字単位か）は**未確認**のため、英数字は単語単位（行数が多くなる側）で見積もる。
 */
object HudTextLayout {

    fun layout(text: String, widthPx: Int, heightPx: Int, profile: GlassFontProfile = GlassFontProfile.ASSUMED): LaidOutText {
        val lines = mutableListOf<String>()
        text.split('\n').forEach { paragraph -> wrapParagraph(paragraph, widthPx, profile, lines) }
        val visible = (heightPx / profile.lineHeightPx).coerceAtLeast(0)
        val maxW = lines.maxOfOrNull { widthOf(it, profile) } ?: 0
        return LaidOutText(lines, visible, lines.size > visible, maxW)
    }

    fun widthOf(s: String, profile: GlassFontProfile): Int {
        var w = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            w += profile.advanceOf(cp)
            i += Character.charCount(cp)
        }
        return w
    }

    /** 1行で収まる最大幅のテキストか（数値表示などの設計時チェック用）。 */
    fun fitsOneLine(text: String, widthPx: Int, profile: GlassFontProfile = GlassFontProfile.ASSUMED): Boolean =
        !text.contains('\n') && widthOf(text, profile) <= widthPx

    private fun wrapParagraph(p: String, width: Int, profile: GlassFontProfile, out: MutableList<String>) {
        if (p.isEmpty()) {
            out += ""
            return
        }
        val tokens = tokenize(p)
        val line = StringBuilder()
        var lineW = 0
        for (tok in tokens) {
            val tw = widthOf(tok, profile)
            if (lineW + tw <= width) {
                line.append(tok); lineW += tw
                continue
            }
            if (tok.isBlank()) {
                // 行末の空白は次の行に持ち越さない
                if (line.isNotEmpty()) { out += line.toString().trimEnd(); line.clear(); lineW = 0 }
                continue
            }
            if (line.isNotEmpty() && tw <= width) {
                out += line.toString().trimEnd(); line.clear(); lineW = 0
                line.append(tok); lineW = tw
                continue
            }
            // トークン自体が1行より長い（または全角1文字）: 文字単位で割る
            var i = 0
            while (i < tok.length) {
                val cp = tok.codePointAt(i)
                val cw = profile.advanceOf(cp)
                if (lineW + cw > width && line.isNotEmpty()) {
                    out += line.toString().trimEnd(); line.clear(); lineW = 0
                }
                line.appendCodePoint(cp); lineW += cw
                i += Character.charCount(cp)
            }
        }
        if (line.isNotEmpty()) out += line.toString().trimEnd()
    }

    /** 英数字の連続は1語、空白は区切り、全角文字は1文字ずつのトークンにする。 */
    private fun tokenize(p: String): List<String> {
        val tokens = mutableListOf<String>()
        val word = StringBuilder()
        var i = 0
        fun flush() { if (word.isNotEmpty()) { tokens += word.toString(); word.clear() } }
        while (i < p.length) {
            val cp = p.codePointAt(i)
            when {
                cp == ' '.code -> { flush(); tokens += " " }
                cp < 0x0100 -> word.appendCodePoint(cp)
                else -> { flush(); tokens += String(Character.toChars(cp)) }
            }
            i += Character.charCount(cp)
        }
        flush()
        return tokens
    }
}

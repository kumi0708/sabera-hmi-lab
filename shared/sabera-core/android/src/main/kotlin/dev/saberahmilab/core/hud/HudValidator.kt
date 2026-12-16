package dev.saberahmilab.core.hud

enum class HudIssueSeverity { ERROR, WARNING }

data class HudIssue(
    val severity: HudIssueSeverity,
    val code: String,
    val message: String,
    val elementId: Int? = null,
)

/**
 * HudScene をキャンバス制約に照らして検査する。ERROR があるシーンは送信しない。
 */
object HudValidator {

    fun validate(scene: HudScene): List<HudIssue> {
        val issues = mutableListOf<HudIssue>()
        scene.texts.values.forEach { t ->
            checkRect(issues, "TEXT", t.id, t.x, t.y, t.width, t.height)
            if (t.bodyBytes > CanvasLimits.MAX_TEXT_BODY_BYTES) {
                issues += HudIssue(
                    HudIssueSeverity.ERROR, "TEXT_TOO_LONG",
                    "テキスト ${t.id} の本文が ${t.bodyBytes} バイトです（上限 ${CanvasLimits.MAX_TEXT_BODY_BYTES}）", t.id,
                )
            }
            if (t.text.isEmpty()) {
                issues += HudIssue(HudIssueSeverity.ERROR, "TEXT_EMPTY", "空のテキストは削除を意味します。シーンから外してください", t.id)
            }
        }
        scene.images.values.forEach { img ->
            checkRect(issues, "IMAGE", img.id, img.x, img.y, img.width, img.height)
            if (img.pixels.size < img.width * img.height) {
                issues += HudIssue(HudIssueSeverity.ERROR, "IMAGE_DATA_SHORT", "画像 ${img.id} の画素数が不足しています", img.id)
            }
        }
        val buffer = scene.images.values.sumOf { it.bufferBytes }
        if (buffer > CanvasLimits.IMAGE_BUFFER_LIMIT) {
            issues += HudIssue(
                HudIssueSeverity.ERROR, "IMAGE_BUFFER",
                "画像バッファ ${buffer} バイトが上限 ${CanvasLimits.IMAGE_BUFFER_LIMIT} を超えます",
            )
        }
        return issues
    }

    fun hasErrors(scene: HudScene): Boolean = validate(scene).any { it.severity == HudIssueSeverity.ERROR }

    private fun checkRect(issues: MutableList<HudIssue>, kind: String, id: Int, x: Int, y: Int, w: Int, h: Int) {
        if (id !in 0..CanvasLimits.MAX_ID) {
            issues += HudIssue(HudIssueSeverity.ERROR, "${kind}_ID_RANGE", "$kind id $id は 0〜${CanvasLimits.MAX_ID} の範囲外です", id)
        }
        if (w < 1 || h < 1) {
            issues += HudIssue(HudIssueSeverity.ERROR, "${kind}_SIZE", "$kind $id の幅と高さは 1 以上が必要です", id)
        }
        if (x < 0 || y < 0 || x + w > CanvasLimits.WIDTH || y + h > CanvasLimits.HEIGHT) {
            issues += HudIssue(HudIssueSeverity.ERROR, "${kind}_OUT_OF_CANVAS", "$kind $id が 576×360 の外にはみ出します", id)
        }
        val m = CanvasLimits.SAFE_MARGIN
        if (x < m || y < m || x + w > CanvasLimits.WIDTH - m || y + h > CanvasLimits.HEIGHT - m) {
            issues += HudIssue(HudIssueSeverity.WARNING, "${kind}_OUTSIDE_SAFE_AREA", "$kind $id が安全余白 ${m}px に入っています", id)
        }
    }
}

/** UTF-8 のバイト数で本文を切り詰める（文字の途中で切らない）。切った場合は末尾に「…」を付ける。 */
object Utf8Text {
    private const val ELLIPSIS = "…"

    fun fit(text: String, maxBytes: Int = CanvasLimits.MAX_TEXT_BODY_BYTES): String {
        if (text.encodeToByteArray().size <= maxBytes) return text
        val budget = maxBytes - ELLIPSIS.encodeToByteArray().size
        val sb = StringBuilder()
        var used = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val chunk = String(Character.toChars(cp))
            val bytes = chunk.encodeToByteArray().size
            if (used + bytes > budget) break
            sb.append(chunk)
            used += bytes
            i += Character.charCount(cp)
        }
        return sb.append(ELLIPSIS).toString()
    }
}

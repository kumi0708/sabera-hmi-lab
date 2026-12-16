package dev.saberahmilab.core.hud

/**
 * SDK に渡し終えたキャンバスの状態（グラスが実際に表示したかは SDK から分からない）。
 * null は「不明」（接続直後・再接続後など）で、次回は全体再描画になる。
 */
data class SentCanvasState(
    val texts: Map<Int, HudText>,
    val images: Map<Int, HudImage>,
) {
    /** op を SDK に渡した後の状態。 */
    fun after(op: CanvasOp): SentCanvasState = when (op) {
        is CanvasOp.ReplaceTexts -> SentCanvasState(op.texts.associateBy { it.id }, emptyMap())
        is CanvasOp.UpdateTexts -> {
            val next = texts.toMutableMap()
            op.texts.forEach { t -> if (t.text.isEmpty()) next.remove(t.id) else next[t.id] = t }
            copy(texts = next)
        }
        is CanvasOp.PutImage -> copy(images = images + (op.image.id to op.image))
        is CanvasOp.RemoveImage -> copy(images = images - op.id)
        CanvasOp.Clear -> SentCanvasState(emptyMap(), emptyMap())
        CanvasOp.Close, CanvasOp.Home -> SentCanvasState(emptyMap(), emptyMap())
    }

    companion object {
        val Blank = SentCanvasState(emptyMap(), emptyMap())
    }
}

/**
 * 前回送信状態と目標シーンの差分から、SDK 呼び出しの列を作る。
 *
 * - テキストは 1 パケット 190 バイト以内に詰めて分割する（SDK はテキストを1パケットで送るため）。
 * - 変化のない要素は送らない。
 * - 画像はテキストの後。削除を先に行いバッファを空けてから置く。
 */
object CanvasPacketPlanner {

    fun plan(sent: SentCanvasState?, target: HudScene): List<CanvasOp> {
        val ops = mutableListOf<CanvasOp>()
        val orderedTexts = target.texts.values.sortedBy { it.id }

        if (sent == null) {
            // 全体再描画: 1つ目のパケットは sendCanvas（全消去込み）、残りは部分更新で追加する。
            val batches = pack(orderedTexts, firstLimit = CanvasLimits.TEXT_PAYLOAD_LIMIT - CanvasLimits.CLEAR_TLV_SIZE)
            ops += CanvasOp.ReplaceTexts(batches.firstOrNull() ?: emptyList())
            batches.drop(1).forEach { ops += CanvasOp.UpdateTexts(it) }
            target.images.values.sortedBy { it.id }.forEach { ops += CanvasOp.PutImage(it) }
            return ops
        }

        val textChanges = mutableListOf<HudText>()
        // 消えた要素は空本文で消す（12 バイト）。
        sent.texts.values.filter { it.id !in target.texts }.sortedBy { it.id }.forEach { old ->
            textChanges += old.copy(text = "")
        }
        orderedTexts.filter { sent.texts[it.id] != it }.forEach { textChanges += it }
        pack(textChanges, firstLimit = CanvasLimits.TEXT_PAYLOAD_LIMIT).forEach { ops += CanvasOp.UpdateTexts(it) }

        sent.images.keys.filter { it !in target.images }.sorted().forEach { ops += CanvasOp.RemoveImage(it) }
        target.images.values.sortedBy { it.id }.filter { !it.sameAs(sent.images[it.id]) }.forEach { ops += CanvasOp.PutImage(it) }
        return ops
    }

    /** テキストを先頭から順に、上限を超えないパケットへ詰める。 */
    fun pack(texts: List<HudText>, firstLimit: Int, limit: Int = CanvasLimits.TEXT_PAYLOAD_LIMIT): List<List<HudText>> {
        val result = mutableListOf<List<HudText>>()
        var current = mutableListOf<HudText>()
        var used = 0
        var currentLimit = firstLimit
        for (t in texts) {
            // firstLimit <= limit なので、firstLimit に収まればどのパケットにも単独で収まる。
            require(t.packetBytes <= minOf(firstLimit, limit)) {
                "テキスト ${t.id} が 1 パケットに収まりません（${t.packetBytes} バイト）"
            }
            if (used + t.packetBytes > currentLimit && current.isNotEmpty()) {
                result += current
                current = mutableListOf()
                used = 0
                currentLimit = limit
            }
            current += t
            used += t.packetBytes
        }
        if (current.isNotEmpty()) result += current
        return result
    }
}

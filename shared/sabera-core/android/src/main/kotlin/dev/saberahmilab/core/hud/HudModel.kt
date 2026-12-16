package dev.saberahmilab.core.hud

/**
 * 自由配置キャンバスの制約。値は公式 Bluetooth コマンド資料（0x1B キャンバス）による。
 */
object CanvasLimits {
    const val WIDTH = 576
    const val HEIGHT = 360
    const val MAX_ID = 7

    /** 表示制御とテキスト要素のペイロード合計上限（バイト）。 */
    const val TEXT_PAYLOAD_LIMIT = 190

    /** テキスト要素1つの固定部（Type 1 + Length 2 + id/x/y/幅/高さ 9）。 */
    const val TEXT_ELEMENT_OVERHEAD = 12

    /** 全消去 TLV（Type 1 + Length 2 + Value 2）。sendCanvas は全消去を伴う。 */
    const val CLEAR_TLV_SIZE = 5

    /** 1要素だけ送る場合の本文上限（190 - 12 - 全消去 5）。安全側で全消去込みの値を使う。 */
    const val MAX_TEXT_BODY_BYTES = TEXT_PAYLOAD_LIMIT - TEXT_ELEMENT_OVERHEAD - CLEAR_TLV_SIZE

    /** 画像バッファ上限: 配置済み画像の 幅×高さ×2 の合計 + 受信中データ。 */
    const val IMAGE_BUFFER_LIMIT = 380_000

    /** 設計上の安全余白（MASTER_SPEC 6章の初期値。実機で調整）。 */
    const val SAFE_MARGIN = 16
}

/** キャンバス上のテキスト要素。id は 0〜7。 */
data class HudText(
    val id: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val text: String,
) {
    val bodyBytes: Int get() = text.encodeToByteArray().size
    val packetBytes: Int get() = CanvasLimits.TEXT_ELEMENT_OVERHEAD + bodyBytes
}

/**
 * キャンバス上の画像。pixels は 1画素1バイトのグレースケール（0=黒, 255=白）、行優先。
 * contentKey は内容の同一性判定に使う（巨大な配列比較を避けるため）。同じ内容なら同じキーを渡す。
 */
class HudImage(
    val id: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
    val contentKey: String,
) {
    /** グラス側バッファ消費量（資料の式 幅×高さ×2）。 */
    val bufferBytes: Int get() = width * height * 2

    fun sameAs(other: HudImage?): Boolean =
        other != null && other.id == id && other.x == x && other.y == y &&
            other.width == width && other.height == height && other.contentKey == contentKey

    override fun equals(other: Any?): Boolean = other is HudImage && sameAs(other)
    override fun hashCode(): Int = listOf(id, x, y, width, height, contentKey).hashCode()
    override fun toString(): String = "HudImage(id=$id, $x,$y ${width}x$height, key=$contentKey)"
}

/**
 * 「グラスに表示したい最終状態」。アプリはこれを HudScheduler に渡すだけにする。
 */
data class HudScene(
    val texts: Map<Int, HudText> = emptyMap(),
    val images: Map<Int, HudImage> = emptyMap(),
) {
    companion object {
        val Empty = HudScene()

        fun of(texts: List<HudText>, images: List<HudImage> = emptyList()): HudScene {
            require(texts.map { it.id }.toSet().size == texts.size) { "テキスト id が重複しています" }
            require(images.map { it.id }.toSet().size == images.size) { "画像 id が重複しています" }
            return HudScene(texts.associateBy { it.id }, images.associateBy { it.id })
        }
    }
}

/** SDK の CommandManager 呼び出しに 1対1 で対応する操作。 */
sealed interface CanvasOp {
    /** sendCanvas: キャンバスを開き、画像とテキストを消してから配置。 */
    data class ReplaceTexts(val texts: List<HudText>) : CanvasOp

    /** sendCanvasElements: 部分更新。本文が空の要素はその id を消す。 */
    data class UpdateTexts(val texts: List<HudText>) : CanvasOp

    /** sendCanvasImage */
    data class PutImage(val image: HudImage) : CanvasOp

    /** removeCanvasImage */
    data class RemoveImage(val id: Int) : CanvasOp

    /** clearCanvas */
    data object Clear : CanvasOp

    /** closeCanvas */
    data object Close : CanvasOp

    /** enterHomePage: 表示を終えるとき。 */
    data object Home : CanvasOp

    /** パケット上限の算出に使うテキストペイロード長（テキスト以外は 0）。 */
    fun textPayloadBytes(): Int = when (this) {
        is ReplaceTexts -> CanvasLimits.CLEAR_TLV_SIZE + texts.sumOf { it.packetBytes }
        is UpdateTexts -> texts.sumOf { it.packetBytes }
        else -> 0
    }
}

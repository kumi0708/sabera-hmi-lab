package dev.saberahmilab.projectiondirector.domain

import dev.saberahmilab.comm.bool
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.obj
import dev.saberahmilab.comm.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// Projection Director のアプリ固有メッセージ（SPEC.md 通信の章）。PC 側の定義は desktop/server/protocol.ts。
// 両者の値を変えるときは必ず同時に変え、契約テスト（ProjectionProtocolTest）を更新する。

object PdProtocol {
    const val APP_ID = "projectiondirector"
    const val ROLE_DIRECTOR = "director"

    const val T_STATE = "projection.state"
    const val T_ADJUST = "projection.adjust"
    const val T_ACTION = "projection.action"
    const val T_RESULT = "projection.result"

    /** 既定の接続先（USB 接続して adb reverse tcp:8703 tcp:8703）。 */
    const val DEFAULT_PORT = 8703
    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"

    /** 頂点の並び（PC の CORNER_LABELS と同じ）。 */
    val CORNER_LABELS = listOf("左上", "右上", "右下", "左下")
}

enum class StepMode(val wire: String, val ja: String) {
    COARSE("coarse", "粗"),
    FINE("fine", "細"),
    ;

    companion object {
        fun fromWire(s: String?): StepMode? = entries.firstOrNull { it.wire == s }
    }
}

enum class Scene(val wire: String, val ja: String) {
    GRID("grid", "テスト格子"),
    BARS("bars", "色バー"),
    VISUAL("visual", "映像"),
    PHYSICS("physics", "物理演算"),
    ;

    companion object {
        fun fromWire(s: String?): Scene? = entries.firstOrNull { it.wire == s }
    }
}

/** 映像パラメータの範囲（PC の PARAM_RANGES と同じ。範囲の判定は PC が行う）。 */
enum class ParamKey(val wire: String, val ja: String, val min: Double, val max: Double, val step: Double, val unit: String) {
    PARTICLES("particles", "粒子量", 0.0, 2000.0, 50.0, "個"),
    GRAVITY("gravity", "重力", -5.0, 20.0, 0.5, "m/s²"),
    HUE("hue", "色相", 0.0, 359.0, 1.0, "°"),
    BRIGHTNESS("brightness", "明るさ", 0.0, 0.8, 0.05, ""),
}

/** 拒否理由（PC の REJECT_REASONS と同じ）。表示は PC が送る reasonText を優先する。 */
enum class RejectReason(val ja: String) {
    INVALID_SHAPE("四角形が不正です（交差・凹み・小さすぎる・範囲外）。直前の形を保ちます"),
    REVISION_MISMATCH("状態が更新されています。最新の状態で操作してください"),
    LOCKED("編集ロック中です"),
    NOTHING_TO_UNDO("取り消せる変更がありません"),
    NOTHING_TO_REDO("やり直せる変更がありません"),
    RESOLUTION_MISMATCH("解像度が違うプリセットは適用できません"),
    NOT_FOUND("プリセットが見つかりません"),
    OUT_OF_RANGE("値が範囲外です"),
    ROLE_DENIED("この役割では実行できない操作です"),
    SCHEMA("形式が不正です"),
    ;

    companion object {
        fun fromWire(s: String?): RejectReason? = entries.firstOrNull { it.name == s }
    }
}

data class Pt(val x: Int, val y: Int)

/** 正規化座標（0..1、範囲外への張り出しもあり得る）。 */
data class NormPt(val x: Double, val y: Double)

data class PresetSummary(val id: String, val name: String, val width: Int, val height: Int, val scene: Scene?)

/** PC が配信する投影状態（PC が唯一の権威。端末で書き換えない）。 */
data class ProjectionState(
    val revision: Long,
    val outputWidth: Int,
    val outputHeight: Int,
    val corners: List<Pt>,
    val cornersNorm: List<NormPt>,
    val selectedCorner: Int,
    val stepMode: StepMode,
    val stepPx: Int,
    val coarsePx: Int,
    val finePx: Int,
    val locked: Boolean,
    val blackout: Boolean,
    val scene: Scene,
    val params: Map<ParamKey, Double>,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val historySize: Int,
    val presets: List<PresetSummary>,
    val directorConnected: Boolean,
    val lastRejectText: String?,
) {
    /** 今の出力解像度で適用できるプリセット（SPEC: 解像度違いは適用しない）。 */
    val applicablePresets: List<PresetSummary> get() = presets.filter { it.width == outputWidth && it.height == outputHeight }
}

data class AdjustResult(
    val commandId: String,
    val accepted: Boolean,
    val reason: RejectReason?,
    val reasonCode: String?,
    val reasonText: String?,
    val revision: Long?,
)

/** payload と型の相互変換。形式が合わないものは null（受け取らない）。 */
object PdCodec {
    fun parseState(p: JsonObject): ProjectionState? {
        val w = p.long("outputWidth")?.toInt() ?: return null
        val h = p.long("outputHeight")?.toInt() ?: return null
        if (w <= 0 || h <= 0) return null
        val corners = p.arr("corners")?.map { el ->
            val o = el as? JsonObject ?: return null
            Pt(o.long("x")?.toInt() ?: return null, o.long("y")?.toInt() ?: return null)
        } ?: return null
        val norm = p.arr("cornersNorm")?.map { el ->
            val o = el as? JsonObject ?: return null
            NormPt(o.num("x") ?: return null, o.num("y") ?: return null)
        } ?: return null
        if (corners.size != 4 || norm.size != 4) return null
        val selected = p.long("selectedCorner")?.toInt() ?: return null
        if (selected !in 0..3) return null
        val params = p.obj("params")?.let { o -> ParamKey.entries.mapNotNull { k -> o.num(k.wire)?.let { k to it } }.toMap() } ?: emptyMap()
        return ProjectionState(
            revision = p.long("revision") ?: return null,
            outputWidth = w,
            outputHeight = h,
            corners = corners,
            cornersNorm = norm,
            selectedCorner = selected,
            stepMode = StepMode.fromWire(p.str("stepMode")) ?: return null,
            stepPx = p.long("stepPx")?.toInt() ?: return null,
            coarsePx = p.long("coarsePx")?.toInt() ?: return null,
            finePx = p.long("finePx")?.toInt() ?: 1,
            locked = p.bool("locked") ?: return null,
            blackout = p.bool("blackout") ?: return null,
            scene = Scene.fromWire(p.str("scene")) ?: return null,
            params = params,
            canUndo = p.bool("canUndo") ?: false,
            canRedo = p.bool("canRedo") ?: false,
            historySize = p.long("historySize")?.toInt() ?: 0,
            presets = p.arr("presets")?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                PresetSummary(
                    id = o.str("id") ?: return@mapNotNull null,
                    name = o.str("name") ?: return@mapNotNull null,
                    width = o.long("width")?.toInt() ?: return@mapNotNull null,
                    height = o.long("height")?.toInt() ?: return@mapNotNull null,
                    scene = Scene.fromWire(o.str("scene")),
                )
            } ?: emptyList(),
            directorConnected = p.bool("directorConnected") ?: false,
            lastRejectText = p.obj("lastReject")?.str("text"),
        )
    }

    fun parseResult(p: JsonObject): AdjustResult? {
        val code = p.str("reason")
        return AdjustResult(
            commandId = p.str("commandId") ?: return null,
            accepted = p.bool("accepted") ?: return null,
            reason = RejectReason.fromWire(code),
            reasonCode = code,
            reasonText = p.str("reasonText"),
            revision = p.long("revision"),
        )
    }

    /** 頂点の移動。PC は整数 px だけ受け付け、expectedRevision が古ければ拒否する。 */
    fun adjustPayload(commandId: String, corner: Int, dx: Int, dy: Int, expectedRevision: Long): JsonObject =
        jsonObj("commandId" to commandId, "cornerIndex" to corner, "dxPx" to dx, "dyPx" to dy, "expectedRevision" to expectedRevision)

    /** 操作（undo / redo / select / step / blackout / lock / scene / param / save / load）。null の項目は送らない。 */
    fun actionPayload(commandId: String, action: String, vararg extra: Pair<String, Any?>): JsonObject =
        jsonObj("commandId" to commandId, "action" to action, *extra.filter { it.second != null }.toTypedArray())

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
}

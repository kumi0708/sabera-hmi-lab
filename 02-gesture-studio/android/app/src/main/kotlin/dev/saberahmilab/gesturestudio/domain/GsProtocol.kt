package dev.saberahmilab.gesturestudio.domain

import dev.saberahmilab.comm.Envelope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

// Gesture Studio のアプリ固有プロトコル。PC 側 protocol.ts と値を合わせる。

object GsProtocol {
    const val APP_ID = "gesturestudio"
    const val ROLE_TRAINER = "trainer"  // Android：ジェスチャー訓練担当
    const val ROLE_CONSOLE = "console"  // PC ブラウザ
    const val DEFAULT_PORT = 8704

    // --- メッセージ型 ---
    const val T_STATE    = "gesture.state"    // サーバー → 全員: エンジン状態スナップショット
    const val T_DETECTED = "gesture.detected" // Android → サーバー → コンソール: 認識結果
    const val T_MAPPING  = "mapping.event"    // サーバー → コンソール: マッピング発火
    const val T_TRAIN    = "gesture.train"    // Android → サーバー: 訓練操作
    const val T_RESULT   = "gesture.result"   // サーバー → Android: 操作受理/拒否

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

// --- プリセット ---

/** プリセット動作の種別。認識ロジックは GestureEngine に実装する。 */
enum class PresetKind(val id: String, val ja: String) {
    NOD("nod", "うなずき"),
    SHAKE("shake", "首振り"),
    TILT_LEFT("tilt_left", "左傾き"),
    TILT_RIGHT("tilt_right", "右傾き"),
    TILT_FORWARD("tilt_forward", "前傾き"),
    STATIC_HOLD("static_hold", "静止保持"),
}

// --- マッピングターゲット ---

/** ジェスチャーの出力先種別。 */
enum class MappingTarget(val id: String, val ja: String) {
    PC_KEY("pc_key",   "PC キー（デモ内）"),
    LOCAL("local",     "Android 内アクション"),
    OSC("osc",         "OSC（ローカルブリッジ）"),
    NONE("none",       "なし"),
}

data class MappingBinding(
    val gestureId: String,
    val target: MappingTarget,
    /** PC_KEY の場合の仮想キー名（Arrow keys, Space など）。 */
    val action: String = "",
    val enabled: Boolean = true,
)

// --- 訓練操作 ---

enum class TrainOp(val id: String) {
    START_CALIBRATE("start_calibrate"),
    START_RECORD("start_record"),    // 新規ジェスチャー名を action に乗せる
    STOP_RECORD("stop_record"),
    SAVE_GESTURE("save_gesture"),
    DELETE_GESTURE("delete_gesture"),
    SET_MAPPING("set_mapping"),
    ARM("arm"),
    DISARM("disarm"),
    PAUSE("pause"),
    RESUME("resume"),
}

// --- 状態スナップショット ---

data class GestureEntry(
    val id: String,
    val name: String,
    val sampleCount: Int,
    val isPreset: Boolean,
    val enabled: Boolean,
)

data class GsState(
    val revision: Long,
    val engineState: String,          // CALIBRATING / RECORDING / VALIDATING / READY / ARMED / PAUSED
    val recordingGestureId: String?,
    val gestures: List<GestureEntry>,
    val bindings: List<MappingBinding>,
    val calibrationProgress: Float,   // 0.0–1.0（校正中のみ意味を持つ）
    val lastDetected: LastDetected?,
)

data class LastDetected(
    val gestureId: String,
    val score: Float,                 // DTW 距離の正規化値（小さいほど良い）
    val durationMs: Long,
    val calibrationId: String,
)

// --- codec ---

object GsCodec {
    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content
    private fun JsonObject.lng(k: String) = this[k]?.jsonPrimitive?.long ?: 0L
    private fun JsonObject.dbl(k: String) = this[k]?.jsonPrimitive?.double ?: 0.0

    fun parseState(env: Envelope): GsState? {
        if (env.type != GsProtocol.T_STATE) return null
        val p = env.payload
        val engineState = p.str("engineState") ?: "READY"
        val rev = p.lng("revision")
        val recId = p.str("recordingGestureId")
        val calibProg = p.dbl("calibrationProgress").toFloat()
        // 簡略パース: 実運用では全フィールドを読む
        return GsState(
            revision = rev,
            engineState = engineState,
            recordingGestureId = recId,
            gestures = emptyList(),
            bindings = emptyList(),
            calibrationProgress = calibProg,
            lastDetected = null,
        )
    }

    fun parseDetected(env: Envelope): LastDetected? {
        if (env.type != GsProtocol.T_DETECTED) return null
        val p = env.payload
        return LastDetected(
            gestureId = p.str("gestureId") ?: return null,
            score = p.dbl("score").toFloat(),
            durationMs = p.lng("durationMs"),
            calibrationId = p.str("calibrationId") ?: "",
        )
    }

    fun trainPayload(op: TrainOp, action: String = "", gestureId: String = ""): JsonObject =
        buildJsonObject {
            put("op", op.id)
            if (action.isNotEmpty()) put("action", action)
            if (gestureId.isNotEmpty()) put("gestureId", gestureId)
        }

    fun detectedPayload(detected: LastDetected): JsonObject =
        buildJsonObject {
            put("gestureId", detected.gestureId)
            put("score", detected.score.toDouble())
            put("durationMs", detected.durationMs)
            put("calibrationId", detected.calibrationId)
        }
}

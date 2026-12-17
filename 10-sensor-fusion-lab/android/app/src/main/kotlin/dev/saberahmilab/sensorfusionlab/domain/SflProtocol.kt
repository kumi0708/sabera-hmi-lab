package dev.saberahmilab.sensorfusionlab.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object SflProtocol {
    const val APP_ID = "sensorfusionlab"
    const val ROLE_VIEWER = "viewer"
    const val ROLE_RECORDER = "recorder"
    const val DEFAULT_PORT = 8705

    // メッセージタイプ
    const val T_STATUS  = "sfl.status"   // エンジン状態を定期送信
    const val T_SAMPLE  = "sfl.sample"   // ImuSample の生値を PC へ転送
    const val T_POSE    = "sfl.pose"     // 推定姿勢を PC へ転送
    const val T_RECORD  = "sfl.record"   // 記録開始/停止
    const val T_REPLAY  = "sfl.replay"   // 再生コマンド

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** IMU ソース種別。 */
enum class SourceKind(val id: String, val ja: String) {
    GLASS("glass", "SABERA グラス"),
    SIMULATOR("simulator", "シミュレーター"),
    PHONE("phone", "スマートフォン IMU（未実装）"),
    REPLAY("replay", "記録再生"),
}

/** エンジン状態。 */
enum class SflState { IDLE, CALIBRATING, LIVE, RECORDING, REVIEWING }

/** IMU 1 サンプルの記録行。 */
data class ImuRecord(
    val sourceKind: String,
    val deviceTimestampMs: Long,
    val receivedAtMs: Long,
    val accelXmg: Int,
    val accelYmg: Int,
    val accelZmg: Int,
    val gyroXdps: Float,
    val gyroYdps: Float,
    val gyroZdps: Float,
    val pitchDeg: Float,
    val yawDeg: Float,
)

/** 姿勢推定 1 フレームの記録行。 */
data class PoseRecord(
    val deviceTimestampMs: Long,
    val receivedAtMs: Long,
    val relYawDeg: Float,
    val relPitchDeg: Float,
    val rawYawDeg: Float,
    val rawPitchDeg: Float,
    val gyroXdps: Float,
    val gyroYdps: Float,
    val gyroZdps: Float,
    val stationary: Boolean,
    val estimatedHz: Float?,
)

/** 記録セッションのメタデータ。 */
data class RecordMeta(
    val sessionId: String,
    val sourceKind: String,
    val startMonoMs: Long,
    val endMonoMs: Long?,
    val sampleCount: Int,
    val calibrationId: String,
    val schemaVersion: Int = 1,
)

object SflCodec {
    fun statusPayload(status: SflEngineStatus): JsonObject = buildJsonObject {
        put("state", status.state.name)
        put("sourceKind", status.sourceKind?.id ?: "none")
        put("calibrationId", status.calibrationId ?: "none")
        put("estimatedHz", status.streamStats.estimatedIntervalMs?.let { 1000f / it } ?: -1f)
        put("recordCount", status.recordCount)
    }

    fun samplePayload(r: ImuRecord): JsonObject = buildJsonObject {
        put("source", r.sourceKind)
        put("deviceMs", r.deviceTimestampMs)
        put("receivedMs", r.receivedAtMs)
        put("ax", r.accelXmg)
        put("ay", r.accelYmg)
        put("az", r.accelZmg)
        put("gx", r.gyroXdps)
        put("gy", r.gyroYdps)
        put("gz", r.gyroZdps)
        put("pitch", r.pitchDeg)
        put("yaw", r.yawDeg)
    }

    fun posePayload(r: PoseRecord): JsonObject = buildJsonObject {
        put("deviceMs", r.deviceTimestampMs)
        put("receivedMs", r.receivedAtMs)
        put("relYaw", r.relYawDeg)
        put("relPitch", r.relPitchDeg)
        put("rawYaw", r.rawYawDeg)
        put("rawPitch", r.rawPitchDeg)
        put("stationary", r.stationary)
    }
}

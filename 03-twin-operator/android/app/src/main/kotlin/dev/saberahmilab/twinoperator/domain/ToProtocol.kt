package dev.saberahmilab.twinoperator.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object ToProtocol {
    const val APP_ID = "twinoperator"
    const val ROLE_VIEWER = "viewer"

    const val DEFAULT_PORT = 8706

    // メッセージタイプ
    const val T_ENTITY   = "twin.entity"    // エンティティ状態（PC→グラス/スマホ）
    const val T_SELECT   = "twin.select"    // エンティティ選択（グラス/スマホ→PC）
    const val T_SCENARIO = "twin.scenario"  // シナリオ切替（スマホ→PC）
    const val T_COMPARE  = "twin.compare"   // 比較結果（PC→スマホ）
    const val T_REPLAY   = "twin.replay"    // 再生状態（PC→スマホ）

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** エンティティ種別 */
enum class EntityType(val id: String, val ja: String) {
    AGV("agv", "AGV"),
    STORAGE("storage", "蓄積エリア"),
    CHARGER("charger", "充電器"),
    CONVEYOR("conveyor", "コンベア"),
}

/** シナリオ ID */
enum class ScenarioId(val id: String, val ja: String) {
    NORMAL("normal", "正常"),
    TRANSPORT_DELAY("transport_delay", "搬送遅延"),
    EQUIPMENT_FAILURE("equipment_failure", "設備故障"),
    DEMAND_INCREASE("demand_increase", "需要増"),
}

/** 再生状態 */
enum class ReplayState { LIVE, PAUSED, REPLAYING, WHAT_IF }

/** エンティティ指標 */
data class EntityMetrics(
    val utilizationPct: Float,       // 稼働率 0–100
    val queueLength: Int,            // 待ち行列長
    val batteryPct: Float?,          // 電池残量 0–100（AGV・充電器のみ）
    val temperatureDegC: Float?,     // 温度（コンベアのみ）
    val throughputPerMin: Float,     // スループット
)

/** エンティティ状態スナップショット */
data class EntityState(
    val entityId: String,
    val entityType: EntityType,
    val revision: Long,
    val posX: Float,                 // 仮想座標 (0–100)
    val posY: Float,
    val metrics: EntityMetrics,
    val healthOk: Boolean,
    val simTimeMs: Long,
    val dataOrigin: String,          // "sim" or "real"
)

/** 比較メトリクス差分 */
data class MetricsDelta(
    val utilizationDiff: Float,
    val queueDiff: Float,
    val throughputDiff: Float,
)

/** ペイロードエンコーダ */
object ToCodec {

    fun selectPayload(entityId: String): JsonObject = buildJsonObject {
        put("entityId", entityId)
    }

    fun scenarioPayload(scenarioId: ScenarioId, seed: Long, params: Map<String, Float>): JsonObject =
        buildJsonObject {
            put("scenarioId", scenarioId.id)
            put("seed", seed)
            put("params", buildJsonObject { params.forEach { (k, v) -> put(k, v) } })
        }

    fun replayPayload(state: ReplayState, cursorMs: Long): JsonObject = buildJsonObject {
        put("state", state.name)
        put("cursorMs", cursorMs)
    }

    fun entityPayload(e: EntityState): JsonObject = buildJsonObject {
        put("entityId", e.entityId)
        put("entityType", e.entityType.id)
        put("revision", e.revision)
        put("posX", e.posX)
        put("posY", e.posY)
        put("utilizationPct", e.metrics.utilizationPct)
        put("queueLength", e.metrics.queueLength)
        e.metrics.batteryPct?.let { put("batteryPct", it) }
        e.metrics.temperatureDegC?.let { put("temperatureDegC", it) }
        put("throughputPerMin", e.metrics.throughputPerMin)
        put("healthOk", e.healthOk)
        put("simTimeMs", e.simTimeMs)
        put("dataOrigin", e.dataOrigin)
    }
}

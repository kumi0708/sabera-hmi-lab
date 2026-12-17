package dev.saberahmilab.twinoperator.domain

import kotlin.math.max
import kotlin.math.min

/**
 * 決定的離散イベントシミュレータ。
 * 同一 seed・同一シナリオで再実行しても KPI が一致することを保証する。
 *
 * 設備:
 *   AGV ×3 (agv_01〜agv_03)
 *   蓄積エリア ×2 (storage_01〜storage_02)
 *   充電器 ×1 (charger_01)
 *   コンベア ×2 (conveyor_01〜conveyor_02)
 * 合計 8 対象。
 */
class TwinSimulator(
    private val seed: Long = 42L,
    private val scenarioId: ScenarioId = ScenarioId.NORMAL,
    private val params: Map<String, Float> = emptyMap(),
) {
    // 仮想時刻（ms）
    private var simTimeMs: Long = 0L

    // 決定的 LCG 乱数生成器（seed から分岐しない）
    private var rng: Long = seed

    // エンティティ可変状態
    private val states: MutableMap<String, MutableEntityState> = mutableMapOf()

    // イベントジャーナル（タイムトラベル用）
    private val journal: MutableList<JournalEntry> = mutableListOf()

    // スナップショット（シーク後の状態復元用）
    private val snapshots: MutableList<Snapshot> = mutableListOf()

    init {
        initEntities()
    }

    // ----- 初期化 -----

    private fun initEntities() {
        states.clear()
        rng = seed

        // AGV ×3
        listOf("agv_01" to Pair(20f, 30f), "agv_02" to Pair(50f, 30f), "agv_03" to Pair(80f, 30f)).forEach { (id, pos) ->
            states[id] = MutableEntityState(
                entityId = id, entityType = EntityType.AGV,
                posX = pos.first, posY = pos.second,
                utilizationPct = 70f + nextRandFloat() * 20f,
                queueLength = 0, batteryPct = 80f + nextRandFloat() * 20f,
                temperatureDegC = null, throughputPerMin = 3f + nextRandFloat() * 2f,
                healthOk = true, revision = 0L,
            )
        }
        // 蓄積エリア ×2
        listOf("storage_01" to Pair(30f, 70f), "storage_02" to Pair(70f, 70f)).forEach { (id, pos) ->
            states[id] = MutableEntityState(
                entityId = id, entityType = EntityType.STORAGE,
                posX = pos.first, posY = pos.second,
                utilizationPct = 40f + nextRandFloat() * 40f,
                queueLength = (nextRandFloat() * 10).toInt(), batteryPct = null,
                temperatureDegC = null, throughputPerMin = 5f + nextRandFloat() * 3f,
                healthOk = true, revision = 0L,
            )
        }
        // 充電器 ×1
        states["charger_01"] = MutableEntityState(
            entityId = "charger_01", entityType = EntityType.CHARGER,
            posX = 10f, posY = 10f,
            utilizationPct = 50f + nextRandFloat() * 30f,
            queueLength = 0, batteryPct = 100f,
            temperatureDegC = null, throughputPerMin = 1f,
            healthOk = true, revision = 0L,
        )
        // コンベア ×2
        listOf("conveyor_01" to Pair(50f, 50f), "conveyor_02" to Pair(50f, 80f)).forEach { (id, pos) ->
            states[id] = MutableEntityState(
                entityId = id, entityType = EntityType.CONVEYOR,
                posX = pos.first, posY = pos.second,
                utilizationPct = 60f + nextRandFloat() * 30f,
                queueLength = (nextRandFloat() * 5).toInt(), batteryPct = null,
                temperatureDegC = 25f + nextRandFloat() * 15f,
                throughputPerMin = 8f + nextRandFloat() * 4f,
                healthOk = true, revision = 0L,
            )
        }
    }

    // ----- 時刻進行 -----

    /**
     * [tickMs] ミリ秒進める。内部状態を更新し、スナップショットを定期保存する。
     */
    fun tick(tickMs: Long = TICK_MS) {
        simTimeMs += tickMs
        applyScenarioEffects(tickMs)
        updateMetrics(tickMs)
        recordJournal()
        if (simTimeMs % SNAPSHOT_INTERVAL_MS == 0L) saveSnapshot()
    }

    /** 現在のエンティティ全スナップショットを返す */
    fun snapshot(): List<EntityState> = states.values.map { it.toState(simTimeMs) }

    /** 現在の仮想時刻 */
    fun currentSimTimeMs(): Long = simTimeMs

    // ----- タイムトラベル -----

    /**
     * 指定時刻にシークする。最近傍スナップショットから再生する。
     * 戻り値は実際にシークした時刻。
     */
    fun seekTo(targetMs: Long): Long {
        val snap = snapshots.lastOrNull { it.simTimeMs <= targetMs }
        if (snap != null) {
            restoreSnapshot(snap)
        } else {
            // スナップショットがない場合は最初から再生
            reset()
        }
        // ターゲットまで進める
        while (simTimeMs < targetMs) tick(TICK_MS)
        return simTimeMs
    }

    fun reset() {
        simTimeMs = 0L
        journal.clear()
        // スナップショットはそのまま保持
        initEntities()
    }

    fun saveSnapshot(): Snapshot {
        val snap = Snapshot(
            simTimeMs = simTimeMs,
            rng = rng,
            states = states.mapValues { it.value.copy() },
        )
        // 最大 100 スナップショット
        if (snapshots.size >= 100) snapshots.removeAt(0)
        snapshots.add(snap)
        return snap
    }

    fun journalSize(): Int = journal.size

    // ----- KPI -----

    data class Kpi(
        val avgUtilization: Float,
        val totalThroughput: Float,
        val avgQueueLength: Float,
        val healthyCount: Int,
    )

    fun kpi(): Kpi {
        val all = states.values.toList()
        return Kpi(
            avgUtilization = all.map { it.utilizationPct }.average().toFloat(),
            totalThroughput = all.sumOf { it.throughputPerMin.toDouble() }.toFloat(),
            avgQueueLength = all.map { it.queueLength.toFloat() }.average().toFloat(),
            healthyCount = all.count { it.healthOk },
        )
    }

    // ----- シナリオ効果 -----

    private fun applyScenarioEffects(tickMs: Long) {
        val speedMod = params["speedMod"] ?: 1f
        when (scenarioId) {
            ScenarioId.NORMAL -> { /* 基準 */ }
            ScenarioId.TRANSPORT_DELAY -> {
                // AGV のスループットを低下、待ち行列増加
                states.values.filter { it.entityType == EntityType.AGV }.forEach { e ->
                    e.throughputPerMin = max(0.5f, e.throughputPerMin * (1f - 0.3f * speedMod))
                    e.queueLength = min(20, e.queueLength + 1)
                }
            }
            ScenarioId.EQUIPMENT_FAILURE -> {
                // conveyor_01 を故障させる
                states["conveyor_01"]?.let { e ->
                    e.healthOk = false
                    e.utilizationPct = 0f
                    e.throughputPerMin = 0f
                    e.temperatureDegC = e.temperatureDegC?.let { min(it + 2f, 90f) }
                }
            }
            ScenarioId.DEMAND_INCREASE -> {
                // 全体のスループット要求を増加させ稼働率・待ち行列を上げる
                states.values.forEach { e ->
                    e.utilizationPct = min(100f, e.utilizationPct * (1f + 0.1f * speedMod))
                    if (nextRandFloat() < 0.3f) e.queueLength = min(30, e.queueLength + 1)
                }
            }
        }
    }

    private fun updateMetrics(tickMs: Long) {
        val dtMin = tickMs / 60_000f
        states.values.forEach { e ->
            // 稼働率ドリフト（正常範囲内で揺らぐ）
            e.utilizationPct = clamp(e.utilizationPct + (nextRandFloat() - 0.5f) * 2f, 0f, 100f)
            // 待ち行列（健全なら減少傾向）
            if (e.healthOk && e.queueLength > 0 && nextRandFloat() < 0.4f) e.queueLength--
            // AGV 電池消耗
            if (e.entityType == EntityType.AGV) {
                e.batteryPct = e.batteryPct?.let { clamp(it - 0.5f * dtMin * 60f, 0f, 100f) }
                // 充電器に戻ったら充電
                if ((e.batteryPct ?: 100f) < 20f) {
                    e.batteryPct = e.batteryPct?.let { min(it + 2f, 100f) }
                    // 充電器稼働率を上げる
                    states["charger_01"]?.let { c -> c.utilizationPct = clamp(c.utilizationPct + 5f, 0f, 100f) }
                }
            }
            // コンベア温度
            if (e.entityType == EntityType.CONVEYOR && e.healthOk) {
                e.temperatureDegC = e.temperatureDegC?.let { clamp(it + (nextRandFloat() - 0.5f) * 1f, 20f, 60f) }
            }
            e.revision++
        }
    }

    // ----- ジャーナル -----

    private fun recordJournal() {
        // 状態変化のあったエンティティだけ記録（revision が偶数のものはサンプル）
        states.values.filter { it.revision % 10L == 0L }.forEach { e ->
            if (journal.size >= MAX_JOURNAL) journal.removeAt(0)
            journal.add(JournalEntry(simTimeMs, e.entityId, e.utilizationPct, e.queueLength, e.healthOk))
        }
    }

    // ----- スナップショット復元 -----

    private fun restoreSnapshot(snap: Snapshot) {
        simTimeMs = snap.simTimeMs
        rng = snap.rng
        states.clear()
        snap.states.forEach { (k, v) -> states[k] = v.copy() }
    }

    // ----- 決定的乱数（LCG: Park-Miller） -----

    private fun nextRandFloat(): Float {
        rng = (rng * 6_364_136_223_846_793_005L + 1_442_695_040_888_963_407L) ushr 1
        return (rng and 0x7FFFFFFFL).toFloat() / 0x7FFFFFFFL.toFloat()
    }

    // ----- 補助 -----

    private fun clamp(v: Float, lo: Float, hi: Float) = max(lo, min(hi, v))

    // ----- 内部型 -----

    data class MutableEntityState(
        val entityId: String,
        val entityType: EntityType,
        val posX: Float,
        val posY: Float,
        var utilizationPct: Float,
        var queueLength: Int,
        var batteryPct: Float?,
        var temperatureDegC: Float?,
        var throughputPerMin: Float,
        var healthOk: Boolean,
        var revision: Long,
    ) {
        fun toState(simTimeMs: Long) = EntityState(
            entityId = entityId,
            entityType = entityType,
            revision = revision,
            posX = posX,
            posY = posY,
            metrics = EntityMetrics(
                utilizationPct = utilizationPct,
                queueLength = queueLength,
                batteryPct = batteryPct,
                temperatureDegC = temperatureDegC,
                throughputPerMin = throughputPerMin,
            ),
            healthOk = healthOk,
            simTimeMs = simTimeMs,
            dataOrigin = "sim",
        )
    }

    data class JournalEntry(
        val simTimeMs: Long,
        val entityId: String,
        val utilizationPct: Float,
        val queueLength: Int,
        val healthOk: Boolean,
    )

    data class Snapshot(
        val simTimeMs: Long,
        val rng: Long,
        val states: Map<String, MutableEntityState>,
    )

    companion object {
        const val TICK_MS = 1_000L                // 1 秒 tick
        const val SNAPSHOT_INTERVAL_MS = 10_000L  // 10 秒ごとにスナップショット
        const val MAX_JOURNAL = 5_000
        const val ENTITY_COUNT = 8
    }
}

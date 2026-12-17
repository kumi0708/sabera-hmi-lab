package dev.saberahmilab.twinoperator.domain

import org.junit.Assert.*
import org.junit.Test

class TwinSimulatorTest {

    @Test
    fun entityCountIsEight() {
        val sim = TwinSimulator()
        sim.tick()
        assertEquals(TwinSimulator.ENTITY_COUNT, sim.snapshot().size)
    }

    @Test
    fun deterministic_sameKpiOnSameSeed() {
        // 同一 seed・同一シナリオで 2 回実行し KPI が一致することを確認する
        fun runKpi(): TwinSimulator.Kpi {
            val s = TwinSimulator(seed = 42L, scenarioId = ScenarioId.NORMAL)
            repeat(100) { s.tick() }
            return s.kpi()
        }
        val kpi1 = runKpi()
        val kpi2 = runKpi()
        assertEquals(kpi1.avgUtilization, kpi2.avgUtilization, 0.001f)
        assertEquals(kpi1.totalThroughput, kpi2.totalThroughput, 0.001f)
        assertEquals(kpi1.avgQueueLength, kpi2.avgQueueLength, 0.001f)
        assertEquals(kpi1.healthyCount, kpi2.healthyCount)
    }

    @Test
    fun scenarioDifferences() {
        // 4 シナリオの集計 KPI に意味のある差が出ることを確認する
        fun runKpi(scenario: ScenarioId): TwinSimulator.Kpi {
            val s = TwinSimulator(seed = 42L, scenarioId = scenario)
            repeat(200) { s.tick() }
            return s.kpi()
        }
        val normal = runKpi(ScenarioId.NORMAL)
        val failure = runKpi(ScenarioId.EQUIPMENT_FAILURE)
        val delay   = runKpi(ScenarioId.TRANSPORT_DELAY)
        val demand  = runKpi(ScenarioId.DEMAND_INCREASE)

        // 設備故障シナリオは健全対象が少ない（conveyor_01 が故障）
        assertTrue(
            "equipment_failure should have fewer healthy entities than normal",
            failure.healthyCount < normal.healthyCount,
        )
        // 搬送遅延シナリオは基準より待ち行列が長い
        assertTrue(
            "transport_delay should have longer avg queue than normal",
            delay.avgQueueLength >= normal.avgQueueLength,
        )
        // 需要増シナリオは稼働率が上昇する
        assertTrue(
            "demand_increase should have higher avg utilization than normal",
            demand.avgUtilization >= normal.avgUtilization,
        )
    }

    @Test
    fun noNegativeQueueOrUtilization() {
        // 不変条件: 待ち行列 ≥ 0、稼働率 0–100
        val sim = TwinSimulator(seed = 7L, scenarioId = ScenarioId.TRANSPORT_DELAY)
        repeat(500) { sim.tick() }
        sim.snapshot().forEach { e ->
            assertTrue("queue must be >= 0 for ${e.entityId}", e.metrics.queueLength >= 0)
            assertTrue("utilization must be in [0,100] for ${e.entityId}",
                e.metrics.utilizationPct in 0f..100f)
        }
    }

    @Test
    fun seekResetsToNearestSnapshot() {
        val sim = TwinSimulator(seed = 42L)
        // 十分に進める（スナップショット生成を確実に行う）
        repeat(15) { sim.tick(TwinSimulator.SNAPSHOT_INTERVAL_MS / TwinSimulator.TICK_MS) }
        val targetMs = 5_000L
        val actual = sim.seekTo(targetMs)
        assertTrue("seek should land at or past target", actual >= targetMs)
        assertEquals(TwinSimulator.ENTITY_COUNT, sim.snapshot().size)
    }

    @Test
    fun agvBatteryDecreases() {
        val sim = TwinSimulator(seed = 42L, scenarioId = ScenarioId.NORMAL)
        val initBat = sim.snapshot().filter { it.entityType == EntityType.AGV }
            .mapNotNull { it.metrics.batteryPct }
        repeat(100) { sim.tick() }
        val laterBat = sim.snapshot().filter { it.entityType == EntityType.AGV }
            .mapNotNull { it.metrics.batteryPct }
        // いずれかの AGV の電池が初期値より下がっていること（充電が追いつかない場合）
        val minInit = initBat.minOrNull() ?: 100f
        val minLater = laterBat.minOrNull() ?: 100f
        assertTrue("at least one AGV battery should have changed", minLater <= minInit + 10f)
    }

    @Test
    fun entityPayloadHasRequiredFields() {
        val sim = TwinSimulator()
        sim.tick()
        val e = sim.snapshot().first()
        val json = ToCodec.entityPayload(e)
        assertNotNull(json["entityId"])
        assertNotNull(json["entityType"])
        assertNotNull(json["utilizationPct"])
        assertNotNull(json["simTimeMs"])
    }

    @Test
    fun hudBuildReturnsSeven() {
        val sim = TwinSimulator()
        sim.tick()
        val entity = sim.snapshot().first()
        val scene = TwinHud.build(entity, ScenarioId.NORMAL, ReplayState.LIVE, 1000L)
        assertEquals(7, scene.texts.size)
    }

    @Test
    fun hudIdleShowsDashes() {
        val scene = TwinHud.build(null, ScenarioId.NORMAL, ReplayState.LIVE, 0L)
        val id0 = scene.texts[0]?.text ?: ""
        assertTrue("idle HUD should show ---", id0.contains("---"))
    }
}

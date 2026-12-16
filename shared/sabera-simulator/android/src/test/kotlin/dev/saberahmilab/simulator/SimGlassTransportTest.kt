package dev.saberahmilab.simulator

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassGesture
import dev.saberahmilab.core.glass.LinkIssue
import dev.saberahmilab.core.glass.LinkPhase
import dev.saberahmilab.core.hud.CanvasOp
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.hud.HudText
import dev.saberahmilab.fusion.HeadGestureDetector
import dev.saberahmilab.fusion.HeadGestureKind
import dev.saberahmilab.fusion.ImuTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SimGlassTransportTest {

    @Test
    fun `接続前は送れず 接続後は遅延の後に表示へ反映する`() = runTest {
        val sim = SimGlassTransport(backgroundScope, { testScheduler.currentTime })
        assertFalse(sim.execute(CanvasOp.Clear))
        sim.faults.value = SimFaults(latencyMs = 100, jitterMs = 0, perOpTransferMs = 10)
        sim.connect(delayMs = 50)
        advanceTimeBy(60)
        assertEquals(LinkPhase.READY, sim.link.value.phase)

        assertTrue(sim.execute(CanvasOp.ReplaceTexts(listOf(HudText(0, 16, 16, 200, 30, "HELLO")))))
        advanceTimeBy(50)
        assertTrue(sim.canvas.value.texts.isEmpty())
        advanceTimeBy(60)
        assertEquals("HELLO", sim.canvas.value.texts[0]?.text)
        assertEquals(100L, sim.stats.value.lastApplyLatencyMs)
    }

    @Test
    fun `通信断の注入で表示が消え 原因が LINK_LOST になる`() = runTest {
        val sim = SimGlassTransport(backgroundScope, { testScheduler.currentTime })
        sim.connect(0)
        advanceTimeBy(10)
        sim.execute(CanvasOp.ReplaceTexts(listOf(HudText(0, 16, 16, 200, 30, "A"))))
        advanceTimeBy(500)
        sim.injectLinkLoss()
        assertEquals(LinkIssue.LINK_LOST, sim.link.value.issue)
        assertFalse(sim.canvas.value.open)
        assertFalse(sim.execute(CanvasOp.Clear))
    }

    @Test
    fun `欠落率 100 パーセントなら何も表示されない`() = runTest {
        val sim = SimGlassTransport(backgroundScope, { testScheduler.currentTime })
        sim.faults.value = SimFaults(dropRate = 1f)
        sim.connect(0)
        advanceTimeBy(10)
        repeat(5) { sim.execute(CanvasOp.ReplaceTexts(listOf(HudText(0, 16, 16, 200, 30, "x$it")))) }
        advanceTimeBy(5_000)
        assertTrue(sim.canvas.value.texts.isEmpty())
        assertEquals(5, sim.stats.value.opsDropped)
    }

    @Test
    fun `スケジューラ経由で切断と再接続を挟んでも最新シーンに収束する`() = runTest {
        val clock = { testScheduler.currentTime }
        val sim = SimGlassTransport(backgroundScope, clock)
        val hud = HudScheduler(sim, backgroundScope, clock).also { it.start() }
        sim.connect(0)
        advanceTimeBy(10)
        hud.submit(HudScene.of(listOf(HudText(0, 16, 16, 300, 30, "v1"))))
        advanceTimeBy(1_000)
        sim.injectLinkLoss()
        hud.submit(HudScene.of(listOf(HudText(0, 16, 16, 300, 30, "v2"), HudText(1, 16, 60, 300, 30, "extra"))))
        advanceTimeBy(1_000)
        sim.connect(0)
        advanceTimeBy(2_000)
        assertEquals(mapOf(0 to "v2", 1 to "extra"), sim.canvas.value.texts.mapValues { it.value.text })
    }

    @Test
    fun `未接続のタッチは届かず 接続中のタッチは SIM 入力として届く`() = runTest {
        val sim = SimGlassTransport(backgroundScope, { testScheduler.currentTime })
        val got = mutableListOf<GlassGesture>()
        backgroundScope.launch { sim.gestures.collect { got += it } }
        runCurrent()
        sim.gesture(GestureKind.TAP)
        sim.connect(0)
        advanceTimeBy(10)
        sim.gesture(GestureKind.HOLD)
        runCurrent()
        assertEquals(listOf(GestureKind.HOLD), got.map { it.kind })
    }

    @Test
    fun `仮想頭部のうなずきを検出器が拾う`() = runTest {
        val sim = SimGlassTransport(backgroundScope, { testScheduler.currentTime })
        val tracker = ImuTracker()
        val det = HeadGestureDetector()
        val found = mutableListOf<HeadGestureKind>()
        backgroundScope.launch {
            sim.imu.collect { s -> tracker.accept(s)?.let { p -> det.accept(p)?.let { found += it.kind } } }
        }
        sim.setImuEnabled(true)
        sim.connect(0)
        advanceTimeBy(500)
        sim.head.nod()
        advanceTimeBy(1_500)
        assertEquals(listOf(HeadGestureKind.NOD), found)
    }

    @Test
    fun `入力記録を書き出して読み戻せる`() {
        var t = 0L
        val rec = InputRecorder { t }
        rec.gesture(GlassGesture(GestureKind.TAP, 0, dev.saberahmilab.core.glass.InputSource.GLASS))
        t = 40
        rec.imu(VirtualHead().sample(1, 40, 20))
        val (events, errors) = InputRecordingParser.parse(rec.export() + "\nX,1\n")
        assertEquals(2, events.size)
        assertEquals(1, errors.size)
        assertEquals(40L, events[1].atMs)
    }
}

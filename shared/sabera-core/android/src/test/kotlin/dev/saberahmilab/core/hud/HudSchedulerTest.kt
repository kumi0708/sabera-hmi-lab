package dev.saberahmilab.core.hud

import dev.saberahmilab.core.glass.GlassGesture
import dev.saberahmilab.core.glass.GlassLinkState
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.core.glass.LinkPhase
import dev.saberahmilab.core.glass.TransportKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 送られた操作を記録するだけのテスト用経路。 */
class RecordingTransport : GlassTransport {
    override val kind = TransportKind.SIMULATOR
    override val link = MutableStateFlow(GlassLinkState(LinkPhase.READY))
    override val gestures = MutableSharedFlow<GlassGesture>()
    override val imu = MutableSharedFlow<ImuSample>()
    override val imuStreaming = MutableStateFlow(false)
    override val batteryPercent = MutableStateFlow<Int?>(null)
    val ops = mutableListOf<Pair<Long, CanvasOp>>()
    var clock: () -> Long = { 0 }

    override fun execute(op: CanvasOp): Boolean {
        if (!link.value.canSend) return false
        ops += clock() to op
        return true
    }

    override fun setImuEnabled(enabled: Boolean) = Unit
    override suspend fun dropPendingSends() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class HudSchedulerTest {

    private fun scene(vararg bodies: String) =
        HudScene.of(bodies.mapIndexed { i, b -> HudText(i, 16, 16 + i * 40, 400, 36, b) })

    private fun TestScope.newScheduler(transport: RecordingTransport, config: HudSchedulerConfig = HudSchedulerConfig()): HudScheduler {
        val clock = { testScheduler.currentTime }
        transport.clock = clock
        return HudScheduler(transport, backgroundScope, clock, config).also { it.start() }
    }

    @Test
    fun `最初のシーンは全体再描画 次は差分だけ`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t)
        s.submit(scene("A", "B"))
        runCurrent()
        assertIs<CanvasOp.ReplaceTexts>(t.ops.single().second)

        s.submit(scene("A", "C"))
        advanceTimeBy(1_000)
        val update = assertIs<CanvasOp.UpdateTexts>(t.ops.last().second)
        assertEquals(listOf("C"), update.texts.map { it.text })
    }

    @Test
    fun `送信間隔内に来た古いシーンは送らず最新だけを送る`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t, HudSchedulerConfig(textPacketIntervalMs = 200))
        s.submit(scene("0"))
        runCurrent()
        // 間隔内に 10 回更新
        repeat(10) { i ->
            s.submit(scene("v$i"))
            advanceTimeBy(10)
        }
        advanceTimeBy(1_000)
        val texts = t.ops.drop(1).map { (it.second as CanvasOp.UpdateTexts).texts.single().text }
        assertEquals(listOf("v9"), texts)
        assertTrue(s.stats.value.superseded >= 9)
    }

    @Test
    fun `テキストパケットの間隔を守る`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t, HudSchedulerConfig(textPacketIntervalMs = 150))
        // 4 パケットに分かれる長文
        val long = "あ".repeat(55)
        s.submit(scene(long, long, long, long))
        advanceTimeBy(2_000)
        assertEquals(4, t.ops.size)
        t.ops.zipWithNext().forEach { (a, b) -> assertTrue(b.first - a.first >= 150, "${a.first} -> ${b.first}") }
    }

    @Test
    fun `切断中は送らず 再接続で最新シーンを全体再描画する`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t)
        s.submit(scene("A"))
        runCurrent()
        t.link.value = GlassLinkState.Disconnected
        runCurrent()
        s.submit(scene("B"))
        s.submit(scene("C"))
        advanceTimeBy(1_000)
        assertEquals(1, t.ops.size)

        t.link.value = GlassLinkState(LinkPhase.READY)
        advanceTimeBy(1_000)
        val redraw = assertIs<CanvasOp.ReplaceTexts>(t.ops.last().second)
        assertEquals("C", redraw.texts.single().text)
    }

    @Test
    fun `不正なシーンは送らない`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t)
        val result = s.submit(HudScene.of(listOf(HudText(0, 560, 16, 100, 30, "x"))))
        runCurrent()
        assertIs<SubmitResult.Rejected>(result)
        assertTrue(t.ops.isEmpty())
    }

    @Test
    fun `画像は画像間隔で送り テキスト更新を妨げない`() = runTest {
        val t = RecordingTransport()
        val s = newScheduler(t, HudSchedulerConfig(textPacketIntervalMs = 100, imageIntervalMs = 1_000))
        fun img(key: String) = HudImage(0, 16, 200, 64, 64, ByteArray(64 * 64), key)
        s.submit(HudScene.of(listOf(HudText(0, 16, 16, 300, 30, "T0")), listOf(img("a"))))
        advanceTimeBy(50)
        s.submit(HudScene.of(listOf(HudText(0, 16, 16, 300, 30, "T1")), listOf(img("b"))))
        advanceTimeBy(150)
        // T1 のテキストは画像 b より先に、画像間隔を待たずに出る
        val kinds = t.ops.map { it.second::class.simpleName }
        assertEquals(listOf("ReplaceTexts", "PutImage", "UpdateTexts"), kinds)
        advanceTimeBy(2_000)
        val last = assertIs<CanvasOp.PutImage>(t.ops.last().second)
        assertEquals("b", last.image.contentKey)
        assertTrue(t.ops.last().first >= 1_000)
    }
}

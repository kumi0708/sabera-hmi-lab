package dev.saberahmilab.projectiondirector.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.DecodeResult
import dev.saberahmilab.comm.Envelope
import dev.saberahmilab.comm.EnvelopeCodec
import dev.saberahmilab.comm.MemoryTokenStore
import dev.saberahmilab.comm.MessageTypes
import dev.saberahmilab.comm.WsConnection
import dev.saberahmilab.comm.WsFactory
import dev.saberahmilab.comm.WsListener
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.str
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.projectiondirector.domain.PdProtocol
import dev.saberahmilab.projectiondirector.domain.RejectReason
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PC サーバーの代わりに手で応答する偽の WebSocket。 */
private class FakePc : WsFactory {
    val connections = mutableListOf<Conn>()

    inner class Conn(val listener: WsListener) : WsConnection {
        val sent = mutableListOf<Envelope>()
        var closed = false
        private var seq = 0L
        override fun send(text: String): Boolean {
            if (closed) return false
            sent += (EnvelopeCodec.decode(text) as DecodeResult.Ok).envelope
            return true
        }
        override fun close(code: Int, reason: String) {
            closed = true
        }
        fun push(type: String, payload: JsonObject, sessionId: String = "s-1") = listener.onText(
            EnvelopeCodec.encode(Envelope(sessionId = sessionId, seq = ++seq, id = "srv-$seq", type = type, source = "desktop", sentAtMs = 0, payload = payload)),
        )
        fun accept() = push(
            MessageTypes.HELLO,
            jsonObj("accepted" to true, "sessionId" to "s-1", "token" to "tok", "role" to "director", "heartbeatMs" to 100, "staleMs" to 500),
        )
        fun adjusts() = sent.filter { it.type == PdProtocol.T_ADJUST }
        fun actions() = sent.filter { it.type == PdProtocol.T_ACTION }
        fun result(cmd: Envelope, accepted: Boolean, revision: Long, reason: String? = null) = push(
            PdProtocol.T_RESULT,
            jsonObj("commandId" to cmd.payload.str("commandId"), "accepted" to accepted, "reason" to reason, "reasonText" to reason?.let { RejectReason.fromWire(it)?.ja ?: it }, "revision" to revision),
        )
        fun dropConnection() = listener.onClosed("test drop")
    }

    override fun open(url: String, listener: WsListener): WsConnection = Conn(listener).also {
        connections += it
        listener.onOpen()
    }

    val last get() = connections.last()
}

/** PC の projection.state と同じ形の payload。 */
private fun statePayload(
    revision: Long = 1,
    selected: Int = 0,
    locked: Boolean = false,
    stepMode: String = "coarse",
    w: Int = 1920,
    h: Int = 1080,
): JsonObject {
    val corners = listOf(0 to 0, w to 0, w to h, 0 to h)
    return jsonObj(
        "revision" to revision, "outputWidth" to w, "outputHeight" to h,
        "corners" to corners.map { mapOf("x" to it.first, "y" to it.second) },
        "cornersNorm" to corners.map { mapOf("x" to it.first.toDouble() / w, "y" to it.second.toDouble() / h) },
        "matrix" to listOf(1, 0, 0, 0, 1, 0, 0, 0, 1), "selectedCorner" to selected, "stepMode" to stepMode,
        "stepPx" to if (stepMode == "coarse") 8 else 1, "coarsePx" to 8, "finePx" to 1, "mode" to if (locked) "LOCK" else "EDIT",
        "locked" to locked, "blackout" to false, "scene" to "grid",
        "params" to mapOf("particles" to 600, "gravity" to 9.8, "hue" to 190, "brightness" to 0.35),
        "canUndo" to false, "canRedo" to false, "history" to emptyList<Any>(), "historySize" to 0, "presets" to emptyList<Any>(),
        "directorConnected" to true, "projectorViewport" to null, "lastReject" to null,
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class DirectorControllerTest {

    private fun TestScope.ready(): Triple<DirectorController, FakePc, SimGlassTransport> {
        val pc = FakePc()
        val clock = { testScheduler.currentTime }
        val c = DirectorController(
            scope = backgroundScope, clock = clock,
            bridgeFactory = { port ->
                BridgeClient(BridgeConfig(PdProtocol.bridgeUrl(port), PdProtocol.APP_ID, PdProtocol.ROLE_DIRECTOR, "test"), MemoryTokenStore(), backgroundScope, clock, pc)
            },
        )
        c.start()
        c.connectPc(8703, "123456")
        pc.last.accept()
        pc.last.push(PdProtocol.T_STATE, statePayload())
        runCurrent()
        return Triple(c, pc, SimGlassTransport(backgroundScope, clock))
    }

    /** 心拍で無通信判定にならないよう、PC 側から状態を送りながら時間を進める。each で各 100ms の応答を返す。 */
    private fun TestScope.keepAlive(pc: FakePc, ms: Long, revision: Long = 1, each: () -> Unit = {}) {
        var t = 0L
        while (t < ms) {
            advanceTimeBy(100)
            t += 100
            pc.last.push(PdProtocol.T_STATE, statePayload(revision = revision))
            each()
        }
        runCurrent()
    }

    @Test
    fun `director としてペアリングし 状態を受け取って HUD に出す`() = runTest {
        val (c, pc, _) = ready()
        val hello = pc.last.sent.first()
        assertEquals(PdProtocol.APP_ID, hello.payload.str("appId"))
        assertEquals(PdProtocol.ROLE_DIRECTOR, hello.payload.str("role"))
        assertEquals("123456", hello.payload.str("pairingCode"))
        assertEquals(PcLink.READY, c.ui.value.pcLink)
        assertTrue(c.ui.value.canAdjust)
        assertEquals("PROJECTOR  EDIT  PC:OK", c.hudScene.value.texts[0]!!.text)
    }

    @Test
    fun `応答待ちの間の移動はまとめ 次は新しいリビジョンで送る`() = runTest {
        val (c, pc, _) = ready()
        assertTrue(c.step(1, 0))
        runCurrent()
        val first = pc.last.adjusts().single()
        assertEquals(8, first.payload.long("dxPx"))
        assertEquals(1, first.payload.long("expectedRevision"))
        // 応答前に 3 回押す → まだ送らない
        repeat(3) { c.step(1, 0) }
        c.step(0, 1)
        runCurrent()
        assertEquals(1, pc.last.adjusts().size)
        assertTrue(c.ui.value.adjustInFlight)
        pc.last.result(first, accepted = true, revision = 2)
        runCurrent()
        val second = pc.last.adjusts()[1]
        assertEquals(24, second.payload.long("dxPx"))
        assertEquals(8, second.payload.long("dyPx"))
        assertEquals(2, second.payload.long("expectedRevision"))
    }

    @Test
    fun `大きな移動は出力の 4 分の 1 ずつに分けて送る`() = runTest {
        val (c, pc, _) = ready()
        c.nudge(1000.0, 0.0)
        runCurrent()
        val a = pc.last.adjusts().single()
        assertEquals(480, a.payload.long("dxPx"))
        pc.last.result(a, true, 2)
        runCurrent()
        assertEquals(480, pc.last.adjusts()[1].payload.long("dxPx"))
        pc.last.result(pc.last.adjusts()[1], true, 3)
        runCurrent()
        assertEquals(40, pc.last.adjusts()[2].payload.long("dxPx"))
    }

    @Test
    fun `不正な形で拒否されたら溜めた移動を捨て 理由を表示する`() = runTest {
        val (c, pc, _) = ready()
        c.step(-1, 0)
        runCurrent()
        repeat(5) { c.step(-1, 0) }
        pc.last.result(pc.last.adjusts().single(), accepted = false, revision = 1, reason = "INVALID_SHAPE")
        runCurrent()
        assertEquals(1, pc.last.adjusts().size, "拒否のあとは残りを送らない")
        // スマホには理由の全文、グラスには最初の一文だけ
        assertEquals(RejectReason.INVALID_SHAPE.ja, c.ui.value.notice)
        assertEquals("四角形が不正です", c.hudScene.value.texts[4]!!.text)
    }

    @Test
    fun `切断中とロック中は調整を送らない`() = runTest {
        val (c, pc, _) = ready()
        pc.last.push(PdProtocol.T_STATE, statePayload(revision = 2, locked = true))
        runCurrent()
        assertFalse(c.step(1, 0))
        assertFalse(c.ui.value.canAdjust)
        assertTrue(c.toggleLock(), "ロック解除の操作は送れる")
        pc.last.push(PdProtocol.T_STATE, statePayload(revision = 3))
        runCurrent()
        val conn = pc.last
        conn.dropConnection()
        runCurrent()
        assertFalse(c.ui.value.pcLink == PcLink.READY)
        assertFalse(c.step(1, 0))
        assertFalse(c.toggleBlackout())
        assertEquals(0, conn.adjusts().size)
        assertEquals("PC 未接続: 調整停止", c.hudScene.value.texts[4]!!.text)
    }

    @Test
    fun `グラス タップで次の頂点 ダブルタップで粗細 長押しで頭の調整を開始と確定`() = runTest {
        val (c, pc, sim) = ready()
        c.attachGlass(sim)
        sim.connect(0)
        runCurrent()
        sim.gesture(GestureKind.TAP)
        runCurrent()
        val select = pc.last.actions().single()
        assertEquals("select", select.payload.str("action"))
        assertEquals(1, select.payload.long("cornerIndex"))
        keepAlive(pc, 500)
        sim.gesture(GestureKind.DOUBLE_TAP)
        runCurrent()
        assertEquals("fine", pc.last.actions().last().payload.str("stepMode"))

        keepAlive(pc, 500)
        sim.gesture(GestureKind.HOLD)
        runCurrent()
        assertTrue(c.ui.value.headArmed)
        assertEquals("頭の向きで移動中", c.hudScene.value.texts[4]!!.text)
        // 正面のままなら動かない（デッドゾーン）
        keepAlive(pc, 1_000)
        assertEquals(0, pc.last.adjusts().size)
        // 右を向くと右へ（応答を返しながら進める）
        sim.head.targetYawDeg = 20f
        var answered = 0
        keepAlive(pc, 2_000) {
            pc.last.adjusts().drop(answered).forEach { pc.last.result(it, true, 2L + answered); answered++ }
        }
        val moves = pc.last.adjusts()
        assertTrue(moves.isNotEmpty())
        assertTrue(moves.all { (it.payload.long("dxPx") ?: 0) > 0 && abs(it.payload.long("dyPx") ?: 0) <= 2 }, moves.map { it.payload }.toString())
        // 最大 120px/s を超えない（2 秒で 240px + 丸め）
        assertTrue(moves.sumOf { it.payload.long("dxPx") ?: 0 } <= 250)
        // 送信は 100ms 以上の間隔
        val times = moves.map { it.sentAtMs }
        assertTrue(times.zipWithNext().all { (a, b) -> b - a >= 100 }, times.toString())

        sim.gesture(GestureKind.HOLD)
        runCurrent()
        assertFalse(c.ui.value.headArmed)
        val n = pc.last.adjusts().size
        keepAlive(pc, 1_000)
        assertEquals(n, pc.last.adjusts().size, "確定後は頭を向けても動かない")
    }

    @Test
    fun `頭の調整は PC が切れると自動で止まる`() = runTest {
        val (c, pc, sim) = ready()
        c.attachGlass(sim)
        sim.connect(0)
        runCurrent()
        c.toggleHeadArmed()
        assertTrue(c.ui.value.headArmed)
        pc.last.dropConnection()
        runCurrent()
        assertFalse(c.ui.value.headArmed)
    }
}

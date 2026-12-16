package dev.saberahmilab.machinelink.control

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
import dev.saberahmilab.machinelink.Fixtures
import dev.saberahmilab.machinelink.Fixtures.Eq
import dev.saberahmilab.machinelink.domain.EquipmentId
import dev.saberahmilab.machinelink.domain.FeedbackKind
import dev.saberahmilab.machinelink.domain.MachineHud
import dev.saberahmilab.machinelink.domain.MachineProtocol
import dev.saberahmilab.machinelink.domain.Mode
import dev.saberahmilab.machinelink.domain.PcLink
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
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
        fun accept(sessionId: String = "s-1") = push(
            MessageTypes.HELLO,
            jsonObj("accepted" to true, "sessionId" to sessionId, "token" to "tok", "role" to "operator", "heartbeatMs" to 100, "staleMs" to 500),
            sessionId,
        )
        fun commands() = sent.filter { it.type == MachineProtocol.T_ARM || it.type == MachineProtocol.T_COMMAND }
        fun dropConnection() = listener.onClosed("test drop")
    }

    override fun open(url: String, listener: WsListener): WsConnection = Conn(listener).also {
        connections += it
        listener.onOpen()
    }

    val last get() = connections.last()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MachineControllerTest {

    private fun TestScope.setup(): Triple<MachineController, FakePc, SimGlassTransport> {
        val pc = FakePc()
        val clock = { testScheduler.currentTime }
        val c = MachineController(
            scope = backgroundScope, clock = clock,
            bridgeFactory = { port ->
                BridgeClient(
                    BridgeConfig(MachineProtocol.bridgeUrl(port), MachineProtocol.APP_ID, MachineProtocol.ROLE_OPERATOR, "test"),
                    MemoryTokenStore(), backgroundScope, clock, pc,
                )
            },
        )
        c.start()
        val sim = SimGlassTransport(backgroundScope, clock)
        return Triple(c, pc, sim)
    }

    /** 接続して状態を受け取るところまで進める。 */
    private fun TestScope.connected(eqs: Map<EquipmentId, Eq> = emptyMap()): Triple<MachineController, FakePc, SimGlassTransport> {
        val (c, pc, sim) = setup()
        c.connectPc(8701, "123456")
        pc.last.accept()
        pc.last.push(MachineProtocol.T_STATE, Fixtures.statePayload(eqs = eqs))
        runCurrent()
        return Triple(c, pc, sim)
    }

    /** 心拍で無通信判定にならないよう、PC 側から定期的に状態を送りながら時間を進める。 */
    private fun TestScope.advanceWithPc(pc: FakePc, ms: Long, eqs: Map<EquipmentId, Eq> = emptyMap()) {
        var t = 0L
        while (t < ms) {
            advanceTimeBy(100); t += 100
            pc.last.push(MachineProtocol.T_STATE, Fixtures.statePayload(eqs = eqs))
        }
        runCurrent()
    }

    @Test
    fun `ペアリングして状態を受け取り アームで期待リビジョンを送る`() = runTest {
        val (c, pc, _) = connected(mapOf(EquipmentId.CONVEYOR to Eq(revision = 5)))
        val hello = pc.last.sent.first()
        assertEquals(MessageTypes.HELLO, hello.type)
        assertEquals(MachineProtocol.APP_ID, hello.payload.str("appId"))
        assertEquals(MachineProtocol.ROLE_OPERATOR, hello.payload.str("role"))
        assertEquals("123456", hello.payload.str("pairingCode"))
        assertEquals(PcLink.READY, c.state.value.pcLink)

        c.arm(EquipmentId.CONVEYOR)
        val arm = pc.last.commands().single()
        assertEquals(MachineProtocol.T_ARM, arm.type)
        assertEquals(5, arm.payload.long("expectedRevision"))
        val cid = arm.payload.str("commandId")!!
        assertEquals(1, c.state.value.pending.size)

        pc.last.push(MachineProtocol.T_RESULT, jsonObj("commandId" to cid, "accepted" to true, "appliedRevision" to 6, "equipmentId" to "conveyor", "action" to "arm"))
        runCurrent()
        assertTrue(c.state.value.pending.isEmpty())
        assertEquals(FeedbackKind.ACK, c.state.value.feedback!!.kind)
        assertEquals(1, c.tracker.rttStats().count)
    }

    @Test
    fun `未接続では送らず 未送信として表示する`() = runTest {
        val (c, pc, _) = setup()
        c.stop(EquipmentId.GATE)
        assertTrue(pc.connections.isEmpty())
        assertEquals(FeedbackKind.NOT_SENT, c.state.value.feedback!!.kind)
    }

    @Test
    fun `グラスのタップで選択し 長押しで選択中の設備を停止する`() = runTest {
        val (c, pc, sim) = connected()
        c.attachGlass(sim)
        sim.connect(0)
        runCurrent()

        sim.gesture(GestureKind.TAP)
        runCurrent()
        assertEquals(EquipmentId.TURNTABLE, c.state.value.selected)

        advanceWithPc(pc, 300) // チャタリング抑止の窓を越える
        sim.gesture(GestureKind.HOLD)
        runCurrent()
        val stop = pc.last.commands().single()
        assertEquals("stop", stop.payload.str("action"))
        assertEquals("turntable", stop.payload.str("equipmentId"))
        assertTrue("expectedRevision" !in stop.payload, "停止は revision を問わない")
    }

    @Test
    fun `グラスに HUD が届き PC にミラーを送る`() = runTest {
        val (c, pc, sim) = connected()
        c.attachGlass(sim)
        sim.connect(0)
        advanceWithPc(pc, 2_000)
        val shown = sim.canvas.value.texts.values.associate { it.id to it.text }
        assertEquals("MACHINE LINK", shown[MachineHud.Ids.TITLE])
        assertEquals("SIM · PC 接続", shown[MachineHud.Ids.MODE])
        assertEquals("1/3 CV-1 搬送コンベア", shown[MachineHud.Ids.TARGET])

        val mirror = pc.last.sent.last { it.type == MachineProtocol.T_HUD_MIRROR }
        assertEquals("SIM", mirror.payload.str("mode"))
    }

    @Test
    fun `グラスが切れたら稼働中とアーム中の設備に停止を送る`() = runTest {
        val eqs = mapOf(EquipmentId.CONVEYOR to Eq(Mode.RUNNING), EquipmentId.GATE to Eq(Mode.ARMED, armExpires = 40_000))
        val (c, pc, sim) = connected(eqs)
        c.attachGlass(sim)
        sim.connect(0)
        runCurrent()
        assertTrue(pc.last.commands().isEmpty())

        sim.injectLinkLoss()
        runCurrent()
        val stops = pc.last.commands()
        assertTrue(stops.all { it.payload.str("action") == "stop" })
        assertEquals(setOf("conveyor", "gate"), stops.map { it.payload.str("equipmentId") }.toSet())
    }

    @Test
    fun `切断で結果待ちを捨て 再接続後に命令を再送しない`() = runTest {
        val (c, pc, _) = connected()
        c.arm(EquipmentId.CONVEYOR)
        assertEquals(1, c.state.value.pending.size)

        pc.last.dropConnection()
        runCurrent()
        assertTrue(c.state.value.pending.isEmpty())
        assertEquals(FeedbackKind.LOST, c.state.value.feedback!!.kind)

        advanceTimeBy(5_000)
        runCurrent()
        assertTrue(pc.connections.size >= 2, "再接続している")
        pc.last.accept("s-2")
        advanceWithPc(pc, 1_000)
        assertTrue(pc.last.commands().isEmpty(), "新しいセッションで命令を再送しない")
    }

    @Test
    fun `終了時に制御を解除してから切断する`() = runTest {
        val (c, pc, _) = connected(mapOf(EquipmentId.TURNTABLE to Eq(Mode.RUNNING)))
        val conn = pc.last
        c.shutdown("画面消灯")
        runCurrent()
        assertEquals(listOf("turntable"), conn.commands().map { it.payload.str("equipmentId") })
        assertTrue(conn.closed)
    }
}

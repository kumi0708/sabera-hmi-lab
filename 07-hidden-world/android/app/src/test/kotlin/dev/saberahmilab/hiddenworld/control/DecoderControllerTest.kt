package dev.saberahmilab.hiddenworld.control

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
import dev.saberahmilab.hiddenworld.Fixtures
import dev.saberahmilab.hiddenworld.domain.FeedbackKind
import dev.saberahmilab.hiddenworld.domain.HiddenHud
import dev.saberahmilab.hiddenworld.domain.HiddenProtocol
import dev.saberahmilab.hiddenworld.domain.PcLink
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PC サーバーの代わりに手で応答する偽の WebSocket。 */
private class FakePc : WsFactory {
    val connections = mutableListOf<Conn>()

    inner class Conn(val listener: WsListener) : WsConnection {
        val sent = mutableListOf<Envelope>()
        val raw = mutableListOf<String>()
        var closed = false
        private var seq = 0L
        override fun send(text: String): Boolean {
            if (closed) return false
            raw += text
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
            jsonObj("accepted" to true, "sessionId" to sessionId, "token" to "tok", "role" to "decoder", "heartbeatMs" to 100, "staleMs" to 500),
            sessionId,
        )
        fun actions() = sent.filter { it.type == HiddenProtocol.T_ACTION }
        fun dropConnection() = listener.onClosed("test drop")
    }

    override fun open(url: String, listener: WsListener): WsConnection = Conn(listener).also {
        connections += it
        listener.onOpen()
    }

    val last get() = connections.last()
}

@OptIn(ExperimentalCoroutinesApi::class)
class DecoderControllerTest {
    @Test
    fun localHudReplacesPcSecretsUntilModeChange() = runTest {
        val (c, pc, _) = playing()
        val scene = dev.saberahmilab.hiddenworld.domain.LocalMission(8).hud(false)
        c.showLocalHud(scene)
        advanceTimeBy(1500)
        assertTrue(pc.last.closed)
        assertEquals(null, c.state.value.secret)
        assertEquals(scene, c.hudScene.value)
        c.showLocalHud(null)
        assertEquals(HiddenHud.compose(null, null), c.hudScene.value)
        c.connectPc(8702, "123456")
        pc.last.accept()
        runCurrent()
        assertEquals(PcLink.READY, c.state.value.pcLink)
    }

    private fun TestScope.setup(): Triple<DecoderController, FakePc, SimGlassTransport> {
        val pc = FakePc()
        val clock = { testScheduler.currentTime }
        val c = DecoderController(
            scope = backgroundScope, clock = clock,
            bridgeFactory = { port ->
                BridgeClient(
                    BridgeConfig(HiddenProtocol.bridgeUrl(port), HiddenProtocol.APP_ID, HiddenProtocol.ROLE_DECODER, "test"),
                    MemoryTokenStore(), backgroundScope, clock, pc,
                )
            },
        )
        c.start()
        return Triple(c, pc, SimGlassTransport(backgroundScope, clock))
    }

    /** 接続して公開状態と秘密を受け取るところまで進める。 */
    private fun TestScope.playing(): Triple<DecoderController, FakePc, SimGlassTransport> {
        val (c, pc, sim) = setup()
        c.connectPc(8702, "123456")
        pc.last.accept()
        pc.last.push(HiddenProtocol.T_PUBLIC, Fixtures.publicPayload())
        pc.last.push(HiddenProtocol.T_SECRET, Fixtures.wiringSecret())
        runCurrent()
        return Triple(c, pc, sim)
    }

    /** 心拍で無通信判定にならないよう、PC 側から定期的に状態を送りながら時間を進める。 */
    private fun TestScope.advanceWithPc(pc: FakePc, ms: Long) {
        var t = 0L
        while (t < ms) {
            advanceTimeBy(100); t += 100
            pc.last.push(HiddenProtocol.T_PUBLIC, Fixtures.publicPayload(serverMs = 10_000 + t))
        }
        runCurrent()
    }

    @Test
    fun `decoder としてペアリングし 秘密を受け取ると HUD に表示する`() = runTest {
        val (c, pc, _) = playing()
        val hello = pc.last.sent.first()
        assertEquals(MessageTypes.HELLO, hello.type)
        assertEquals(HiddenProtocol.APP_ID, hello.payload.str("appId"))
        assertEquals(HiddenProtocol.ROLE_DECODER, hello.payload.str("role"))
        assertEquals("123456", hello.payload.str("pairingCode"))
        assertEquals(PcLink.READY, c.state.value.pcLink)

        val texts = c.hudScene.value.texts.mapValues { it.value.text }
        assertEquals("STAGE 1/3 配線", texts[HiddenHud.Ids.TITLE])
        assertEquals("残 08:00", texts[HiddenHud.Ids.TIME])
        assertTrue(texts[HiddenHud.Ids.BODY]!!.startsWith("盤 A-1：○ → △ → □ → ◇"))
        assertEquals("P1/3 ${HiddenHud.HINT_GESTURES}", texts[HiddenHud.Ids.HINT])
    }

    @Test
    fun `グラスのタップで次のページ 2回タップで前 長押しで合図を送る`() = runTest {
        val (c, pc, sim) = playing()
        c.attachGlass(sim)
        sim.connect(0)
        runCurrent()

        sim.gesture(GestureKind.TAP)
        runCurrent()
        val page = pc.last.actions().single()
        assertEquals("page", page.payload.str("action"))
        assertEquals(1, page.payload.long("target"))
        assertEquals("p1", page.payload.str("puzzleId"))
        assertFalse("expectedRevision" in page.payload)

        advanceWithPc(pc, 300) // チャタリング抑止の窓を越える
        sim.gesture(GestureKind.DOUBLE_TAP)
        runCurrent()
        // 1 ページ目への要求が結果待ちなので、その前（0 ページ目）を要求する
        assertEquals(0, pc.last.actions().last().payload.long("target"))

        advanceWithPc(pc, 300)
        sim.gesture(GestureKind.HOLD)
        runCurrent()
        val mark = pc.last.actions().last()
        assertEquals("mark", mark.payload.str("action"))
        assertEquals("", mark.payload.str("target"))
    }

    @Test
    fun `PC の結果でページ表示が進み 拒否は理由を出す`() = runTest {
        val (c, pc, _) = playing()
        c.nextPage()
        runCurrent()
        val cid = pc.last.actions().single().payload.str("commandId")!!
        pc.last.push(HiddenProtocol.T_RESULT, jsonObj("commandId" to cid, "accepted" to true, "consequence" to "page", "revision" to 3))
        pc.last.push(HiddenProtocol.T_SECRET, Fixtures.wiringSecret(hintPage = 1))
        runCurrent()
        assertEquals(FeedbackKind.ACCEPTED, c.state.value.feedback!!.kind)
        assertEquals("P2/3 ${HiddenHud.HINT_GESTURES}", c.hudScene.value.texts[HiddenHud.Ids.HINT]!!.text)
        assertTrue(c.hudScene.value.texts[HiddenHud.Ids.BODY]!!.text.startsWith("盤 A-3："))

        c.useHint()
        runCurrent()
        val hint = pc.last.actions().last()
        assertEquals("hint", hint.payload.str("action"))
        pc.last.push(HiddenProtocol.T_RESULT, jsonObj("commandId" to hint.payload.str("commandId"), "accepted" to false, "reason" to "NO_HINTS", "reasonText" to "ヒントが残っていません", "revision" to 3))
        runCurrent()
        assertEquals(FeedbackKind.REJECTED, c.state.value.feedback!!.kind)
        assertTrue(c.state.value.feedback!!.text.contains("ヒントが残っていません"))
    }

    @Test
    fun `未接続やロビーでは送らず 未送信として表示する`() = runTest {
        val (c, pc, _) = setup()
        c.nextPage()
        assertTrue(pc.connections.isEmpty())
        assertEquals(FeedbackKind.NOT_SENT, c.state.value.feedback!!.kind)

        c.connectPc(8702, "123456")
        pc.last.accept()
        pc.last.push(HiddenProtocol.T_PUBLIC, Fixtures.publicPayload(phase = "LOBBY", puzzleId = null, kind = null))
        runCurrent()
        c.mark("C4")
        c.useHint()
        runCurrent()
        assertTrue(pc.last.actions().isEmpty())
    }

    @Test
    fun `秘密を PC に送り返さず 切断すると HUD を未接続表示にする`() = runTest {
        val (c, pc, sim) = playing()
        c.attachGlass(sim)
        sim.connect(0)
        advanceWithPc(pc, 1_000)
        // HUD ミラーなど、秘密を含みうる送信をしない（送るのは hello・心拍・操作だけ）
        val types = pc.last.sent.map { it.type }.toSet()
        assertTrue(types.all { it == MessageTypes.HELLO || it == MessageTypes.HEARTBEAT || it == HiddenProtocol.T_ACTION }, "送信した種類: $types")
        assertTrue(pc.last.raw.none { "A-1" in it || "○ → △" in it })
        // グラスには秘密が届いている
        assertTrue(sim.canvas.value.texts.values.any { it.text.startsWith("盤 A-1") })

        c.disconnectPc()
        runCurrent()
        assertEquals("PC に接続していません", c.hudScene.value.texts[HiddenHud.Ids.BODY]!!.text)
    }

    @Test
    fun `合図の目標は 8 文字に切って送る`() = runTest {
        val (c, pc, _) = playing()
        c.mark("  C4 の右上のさらに奥  ")
        runCurrent()
        assertEquals("C4 の右上のさ", pc.last.actions().single().payload.str("target"))
    }
}

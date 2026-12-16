package dev.saberahmilab.comm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** サーバー側を手で操作できる偽の WebSocket。 */
class FakeServer : WsFactory {
    val connections = mutableListOf<Conn>()
    var autoOpen = true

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
        fun push(type: String, payload: JsonObject, sessionId: String = "s-1", id: String = "srv-${seq + 1}", seqOverride: Long? = null) {
            val s = seqOverride ?: ++seq
            listener.onText(EnvelopeCodec.encode(Envelope(sessionId = sessionId, seq = s, id = id, type = type, source = "desktop", sentAtMs = 0, payload = payload)))
        }
        fun accept(sessionId: String = "s-1", token: String = "tok", hb: Long = 1_000, stale: Long = 3_000) =
            push(MessageTypes.HELLO, jsonObj("accepted" to true, "sessionId" to sessionId, "token" to token, "role" to "operator", "heartbeatMs" to hb, "staleMs" to stale), sessionId = sessionId)
    }

    override fun open(url: String, listener: WsListener): WsConnection {
        val c = Conn(listener)
        connections += c
        if (autoOpen) listener.onOpen()
        return c
    }

    val last get() = connections.last()
}

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeClientTest {
    private fun TestScope.client(server: FakeServer, store: TokenStore = MemoryTokenStore()) = BridgeClient(
        BridgeConfig("ws://127.0.0.1:8701/bridge", "machinelink", "operator", "test"),
        store, backgroundScope, { testScheduler.currentTime }, server,
    )

    @Test
    fun `トークンが無ければペアリングコードを求める`() = runTest {
        val c = client(FakeServer())
        c.start()
        assertIs<BridgeState.NeedsPairing>(c.state.value)
    }

    @Test
    fun `ペアリングコードで hello を送り トークンを保存して Ready になる`() = runTest {
        val server = FakeServer()
        val store = MemoryTokenStore()
        val c = client(server, store)
        c.start("123456")
        val hello = server.last.sent.single()
        assertEquals(MessageTypes.HELLO, hello.type)
        assertEquals("123456", hello.payload.str("pairingCode"))
        assertNull(hello.payload["token"])
        server.last.accept(token = "T1")
        assertIs<BridgeState.Ready>(c.state.value)
        assertEquals("T1", store.load())
    }

    @Test
    fun `送信 seq は接続ごとに 1 から単調増加`() = runTest {
        val server = FakeServer()
        val c = client(server)
        c.start("1")
        server.last.accept()
        c.send("x"); c.send("y")
        assertEquals(listOf(1L, 2L, 3L), server.last.sent.map { it.seq })
        assertTrue(server.last.sent.drop(1).all { it.sessionId == "s-1" })
    }

    @Test
    fun `重複 ID と seq の逆転を捨て 別セッションのメッセージも渡さない`() = runTest {
        val server = FakeServer()
        val c = client(server)
        val got = mutableListOf<String>()
        backgroundScope.launch { c.messages.collect { got += it.id } }
        c.start("1")
        server.last.accept()
        runCurrent()
        server.last.push("state.snapshot", jsonObj(), id = "m1")
        server.last.push("state.snapshot", jsonObj(), id = "m1", seqOverride = 10)
        server.last.push("state.snapshot", jsonObj(), id = "m2", seqOverride = 2)
        server.last.push("state.snapshot", jsonObj(), id = "m3", sessionId = "old", seqOverride = 11)
        server.last.push("state.snapshot", jsonObj(), id = "m4", seqOverride = 12)
        runCurrent()
        assertEquals(listOf("m1", "m4"), got)
        assertEquals(1, c.stats.value.duplicatesDropped)
        assertEquals(1, c.stats.value.outOfOrderDropped)
    }

    @Test
    fun `無通信で stale になり トークンで再接続し 未確定命令は LOST`() = runTest {
        val server = FakeServer()
        val c = client(server)
        val tracker = CommandTracker({ testScheduler.currentTime })
        c.onSessionEnded = tracker::sessionEnded
        c.start("1")
        server.last.accept(token = "T", hb = 100, stale = 500)
        val sent = c.send("machine.command", jsonObj("commandId" to "c1")) as SendResult.Sent
        tracker.sent("c1", "start", sent.envelope.sessionId)

        advanceTimeBy(700)
        assertEquals(CommandStatus.LOST, tracker.records.value.single().status)
        assertTrue(server.connections.first().closed)
        advanceTimeBy(500)
        assertEquals(2, server.connections.size)
        val hello2 = server.last.sent.first()
        assertEquals("T", hello2.payload.str("token"))
        assertNull(hello2.payload["pairingCode"])
        // 再接続後に命令を自動で送り直していない
        assertTrue(server.last.sent.none { it.type == "machine.command" })
    }

    @Test
    fun `心拍に応答があれば stale にならず RTT を測る`() = runTest {
        val server = FakeServer()
        val c = client(server)
        c.start("1")
        server.last.accept(hb = 100, stale = 300)
        advanceTimeBy(100)
        runCurrent()
        repeat(10) {
            val hb = server.last.sent.last { it.type == MessageTypes.HEARTBEAT }
            advanceTimeBy(7)
            server.last.push(MessageTypes.HEARTBEAT, jsonObj("ackId" to hb.id))
            advanceTimeBy(93)
            runCurrent()
        }
        assertIs<BridgeState.Ready>(c.state.value)
        assertEquals(7L, c.stats.value.lastHeartbeatRttMs)
    }

    @Test
    fun `トークン無効ならトークンを捨ててペアリング待ちにし 再接続しない`() = runTest {
        val server = FakeServer()
        val store = MemoryTokenStore().apply { save("old") }
        val c = client(server, store)
        c.start()
        server.last.push(MessageTypes.ERROR, jsonObj("code" to ErrorCodes.TOKEN_INVALID, "message" to "トークンが無効です"), sessionId = "")
        assertIs<BridgeState.NeedsPairing>(c.state.value)
        assertNull(store.load())
        advanceTimeBy(10_000)
        assertEquals(1, server.connections.size)
    }

    @Test
    fun `接続失敗は間隔を広げながら再試行する`() = runTest {
        val server = FakeServer().apply { autoOpen = false }
        val c = client(server)
        c.start("1")
        repeat(3) {
            server.last.listener.onClosed("refused")
            advanceTimeBy(5_000)
        }
        assertEquals(4, server.connections.size)
        assertEquals(3, c.stats.value.reconnects)
        c.stop()
        assertIs<BridgeState.Idle>(c.state.value)
    }

    @Test
    fun `ループバック以外の URL は拒否する`() {
        assertTrue(OkHttpWsFactory.isLoopback("ws://127.0.0.1:8701/bridge"))
        assertTrue(OkHttpWsFactory.isLoopback("ws://localhost:1/x"))
        assertTrue(!OkHttpWsFactory.isLoopback("ws://192.168.1.10:8701/bridge"))
    }

    @Test
    fun `命令の結果を反映し 期限切れは TIMEOUT`() {
        var now = 0L
        val t = CommandTracker({ now }, timeoutMs = 1_000)
        t.sent("a", "start", "s"); t.sent("b", "stop", "s")
        now = 40
        assertTrue(t.resolve(CommandResultPayload("a", accepted = false, reason = "REVISION_MISMATCH")))
        assertTrue(!t.resolve(CommandResultPayload("a", accepted = true)))
        now = 2_000
        t.expire()
        val byId = t.records.value.associateBy { it.commandId }
        assertEquals(CommandStatus.REJECTED, byId["a"]!!.status)
        assertEquals(40L, byId["a"]!!.rttMs)
        assertEquals(CommandStatus.TIMEOUT, byId["b"]!!.status)
    }
}

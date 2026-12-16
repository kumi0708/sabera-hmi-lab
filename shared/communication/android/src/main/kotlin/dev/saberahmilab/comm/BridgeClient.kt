package dev.saberahmilab.comm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/** WebSocket の最小抽象（OkHttp 実装とテスト用の偽実装を差し替える）。 */
interface WsConnection {
    fun send(text: String): Boolean
    fun close(code: Int = 1000, reason: String = "")
}

interface WsListener {
    fun onOpen()
    fun onText(text: String)
    fun onClosed(reason: String)
}

fun interface WsFactory {
    fun open(url: String, listener: WsListener): WsConnection
}

/** セッショントークンの保存先。既定はメモリ（アプリ再起動でペアリングし直す）。 */
interface TokenStore {
    fun load(): String?
    fun save(token: String?)
}

class MemoryTokenStore : TokenStore {
    @Volatile
    private var token: String? = null
    override fun load() = token
    override fun save(token: String?) {
        this.token = token
    }
}

data class BridgeConfig(
    /** 例: ws://127.0.0.1:8701/bridge（adb reverse で PC のループバックへ転送）。 */
    val url: String,
    val appId: String,
    val role: String,
    val clientName: String,
    val source: String = "android",
    val reconnectDelaysMs: List<Long> = listOf(250, 500, 1_000, 2_000, 4_000),
)

sealed interface BridgeState {
    data object Idle : BridgeState
    data class Connecting(val attempt: Int) : BridgeState
    data object Authenticating : BridgeState

    /** ペアリングコードの入力待ち。reason は直前の失敗理由。 */
    data class NeedsPairing(val reason: String?) : BridgeState
    data class Ready(val sessionId: String, val serverName: String, val heartbeatMs: Long, val staleMs: Long) : BridgeState

    /** 無通信が staleMs を超えた。直後に再接続する。 */
    data class Stale(val sessionId: String) : BridgeState
    data class Reconnecting(val attempt: Int, val inMs: Long, val reason: String) : BridgeState
}

data class BridgeStats(
    val received: Long = 0,
    val sent: Long = 0,
    val duplicatesDropped: Long = 0,
    val outOfOrderDropped: Long = 0,
    val invalidDropped: Long = 0,
    val reconnects: Long = 0,
    /** 心拍の往復時間（同じ端末の単調時刻で測る）。 */
    val lastHeartbeatRttMs: Long? = null,
)

sealed interface SendResult {
    data class Sent(val envelope: Envelope) : SendResult
    data object NotReady : SendResult
}

/** 直近 N 件の ID を覚えて重複を判定する。 */
class DedupWindow(private val capacity: Int = 1024) {
    private val order = ArrayDeque<String>()
    private val seen = HashSet<String>()

    /** 初めて見た ID なら true。 */
    @Synchronized
    fun firstTime(id: String): Boolean {
        if (!seen.add(id)) return false
        order.addLast(id)
        while (order.size > capacity) seen.remove(order.removeFirst())
        return true
    }

    @Synchronized
    fun clear() {
        order.clear(); seen.clear()
    }
}

/**
 * PC サーバーへの WebSocket クライアント（docs/architecture/PROTOCOL.md）。
 * 接続ごとに seq を 1 から振り直し、受信は重複・順序逆転を捨てる。
 * 切断時に送信待ちの命令を再送しない（CommandTracker が LOST にする）。
 */
class BridgeClient(
    private val config: BridgeConfig,
    private val tokenStore: TokenStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val wsFactory: WsFactory,
) {
    private val _state = MutableStateFlow<BridgeState>(BridgeState.Idle)
    val state: StateFlow<BridgeState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<Envelope>(extraBufferCapacity = 256)

    /** アプリ向けメッセージ（hello / heartbeat を除く）。 */
    val messages: SharedFlow<Envelope> = _messages.asSharedFlow()

    private val _stats = MutableStateFlow(BridgeStats())
    val stats: StateFlow<BridgeStats> = _stats.asStateFlow()

    /** セッションが変わったとき（切断・再接続）に呼ばれる。未確定の命令を LOST にするのに使う。 */
    var onSessionEnded: ((sessionId: String) -> Unit)? = null

    private var ws: WsConnection? = null
    private var connectionGen = 0
    private var sessionId = ""
    private var sendSeq = 0L
    private var lastRecvSeq = 0L
    private var lastRecvAt = 0L
    private var pendingPairingCode: String? = null
    private val dedup = DedupWindow()
    private val heartbeatSentAt = HashMap<String, Long>()
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var attempt = 0
    private var running = false

    /** open() の中で onOpen が同期的に呼ばれた接続世代（接続オブジェクトの代入前に hello を送れないため）。 */
    private var openedBeforeAssigned = -1

    /** 接続を始める。トークンが無ければ pairingCode が必要。 */
    @Synchronized
    fun start(pairingCode: String? = null) {
        running = true
        pendingPairingCode = pairingCode?.trim()?.takeIf { it.isNotEmpty() }
        if (pendingPairingCode == null && tokenStore.load() == null) {
            _state.value = BridgeState.NeedsPairing(null)
            return
        }
        attempt = 0
        reconnectJob?.cancel()
        openSocket()
    }

    @Synchronized
    fun stop() {
        running = false
        reconnectJob?.cancel()
        teardown("stopped")
        _state.value = BridgeState.Idle
    }

    /** ペアリングをやり直す（トークンを捨てる）。 */
    @Synchronized
    fun forgetPairing() {
        tokenStore.save(null)
        stop()
        _state.value = BridgeState.NeedsPairing(null)
    }

    /** Ready のときだけ送る。戻り値で送れたかを返す（送れなければ再送はしない）。 */
    @Synchronized
    fun send(type: String, payload: JsonObject = JsonObject(emptyMap())): SendResult {
        val socket = ws
        if (_state.value !is BridgeState.Ready || socket == null) return SendResult.NotReady
        val env = Envelope(
            sessionId = sessionId, seq = ++sendSeq, id = UUID.randomUUID().toString(),
            type = type, source = config.source, sentAtMs = clock(), payload = payload,
        )
        if (!socket.send(EnvelopeCodec.encode(env))) return SendResult.NotReady
        _stats.value = _stats.value.copy(sent = _stats.value.sent + 1)
        return SendResult.Sent(env)
    }

    private fun openSocket() {
        val gen = ++connectionGen
        _state.value = BridgeState.Connecting(attempt)
        val conn = wsFactory.open(
            config.url,
            object : WsListener {
                override fun onOpen() = onSocketOpen(gen)
                override fun onText(text: String) = onSocketText(gen, text)
                override fun onClosed(reason: String) = onSocketClosed(gen, reason)
            },
        )
        if (gen != connectionGen) {
            conn.close(1000, "superseded")
            return
        }
        ws = conn
        if (openedBeforeAssigned == gen) sendHello()
    }

    @Synchronized
    private fun onSocketOpen(gen: Int) {
        if (gen != connectionGen) return
        if (ws == null) {
            openedBeforeAssigned = gen
            return
        }
        sendHello()
    }

    private fun sendHello() {
        _state.value = BridgeState.Authenticating
        sendSeq = 0
        lastRecvSeq = 0
        dedup.clear()
        val code = pendingPairingCode
        val token = if (code == null) tokenStore.load() else null
        val hello = Envelope(
            sessionId = "", seq = ++sendSeq, id = UUID.randomUUID().toString(),
            type = MessageTypes.HELLO, source = config.source, sentAtMs = clock(),
            payload = jsonObj(
                "protocol" to Envelope.PROTOCOL_VERSION, "appId" to config.appId, "role" to config.role,
                "clientName" to config.clientName, "pairingCode" to code, "token" to token,
            ),
        )
        ws?.send(EnvelopeCodec.encode(hello))
    }

    @Synchronized
    private fun onSocketText(gen: Int, text: String) {
        if (gen != connectionGen) return
        val env = when (val r = EnvelopeCodec.decode(text)) {
            is DecodeResult.Ok -> r.envelope
            is DecodeResult.Invalid -> {
                _stats.value = _stats.value.copy(invalidDropped = _stats.value.invalidDropped + 1)
                return
            }
        }
        if (!dedup.firstTime(env.id)) {
            _stats.value = _stats.value.copy(duplicatesDropped = _stats.value.duplicatesDropped + 1)
            return
        }
        if (env.seq <= lastRecvSeq) {
            _stats.value = _stats.value.copy(outOfOrderDropped = _stats.value.outOfOrderDropped + 1)
            return
        }
        lastRecvSeq = env.seq
        lastRecvAt = clock()
        _stats.value = _stats.value.copy(received = _stats.value.received + 1)

        when (env.type) {
            MessageTypes.HELLO -> onHello(env)
            MessageTypes.ERROR -> onError(env)
            MessageTypes.HEARTBEAT -> onHeartbeat(env)
            else -> {
                // 確立前や別セッションのメッセージは受け取らない。
                if (_state.value is BridgeState.Ready && env.sessionId == sessionId) _messages.tryEmit(env)
            }
        }
    }

    private fun onHello(env: Envelope) {
        val hello = try {
            ProtocolJson.decodeFromJsonElement(HelloAccepted.serializer(), env.payload)
        } catch (e: Exception) {
            teardown("invalid hello")
            scheduleReconnect("サーバーの応答が不正です")
            return
        }
        if (!hello.accepted) return
        sessionId = hello.sessionId
        tokenStore.save(hello.token)
        pendingPairingCode = null
        attempt = 0
        _state.value = BridgeState.Ready(hello.sessionId, hello.serverName, hello.heartbeatMs, hello.staleMs)
        startHeartbeat(hello.heartbeatMs, hello.staleMs)
    }

    private fun onError(env: Envelope) {
        val err = runCatching { ProtocolJson.decodeFromJsonElement(ErrorPayload.serializer(), env.payload) }.getOrNull()
        val code = err?.code ?: "UNKNOWN"
        if (code in ErrorCodes.requiresPairing) {
            tokenStore.save(null)
            pendingPairingCode = null
            teardown(code)
            _state.value = BridgeState.NeedsPairing(err?.message?.ifBlank { code } ?: code)
        } else if (_state.value !is BridgeState.Ready) {
            teardown(code)
            scheduleReconnect(err?.message ?: code)
        } else {
            _messages.tryEmit(env)
        }
    }

    private fun onHeartbeat(env: Envelope) {
        val ack = env.payload.str("ackId") ?: return
        val sentAt = heartbeatSentAt.remove(ack) ?: return
        _stats.value = _stats.value.copy(lastHeartbeatRttMs = clock() - sentAt)
    }

    private fun startHeartbeat(intervalMs: Long, staleMs: Long) {
        heartbeatJob?.cancel()
        val gen = connectionGen
        heartbeatJob = scope.launch {
            while (true) {
                delay(intervalMs)
                synchronized(this@BridgeClient) {
                    if (gen != connectionGen) return@launch
                    if (clock() - lastRecvAt > staleMs) {
                        val sid = sessionId
                        _state.value = BridgeState.Stale(sid)
                        teardown("stale")
                        scheduleReconnect("無通信 ${staleMs}ms で stale")
                        return@launch
                    }
                    val r = send(MessageTypes.HEARTBEAT)
                    if (r is SendResult.Sent) {
                        heartbeatSentAt[r.envelope.id] = r.envelope.sentAtMs
                        if (heartbeatSentAt.size > 32) heartbeatSentAt.remove(heartbeatSentAt.keys.first())
                    }
                }
            }
        }
    }

    @Synchronized
    private fun onSocketClosed(gen: Int, reason: String) {
        if (gen != connectionGen) return
        val wasNeedsPairing = _state.value is BridgeState.NeedsPairing
        teardown(reason)
        if (!wasNeedsPairing) scheduleReconnect(reason)
    }

    private fun teardown(reason: String) {
        connectionGen++
        heartbeatJob?.cancel()
        heartbeatJob = null
        heartbeatSentAt.clear()
        ws?.close(1000, reason.take(100))
        ws = null
        if (sessionId.isNotEmpty()) {
            val ended = sessionId
            sessionId = ""
            onSessionEnded?.invoke(ended)
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (!running) {
            _state.value = BridgeState.Idle
            return
        }
        val delays = config.reconnectDelaysMs
        val wait = delays[attempt.coerceAtMost(delays.size - 1)]
        attempt++
        _state.value = BridgeState.Reconnecting(attempt, wait, reason)
        _stats.value = _stats.value.copy(reconnects = _stats.value.reconnects + 1)
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(wait)
            synchronized(this@BridgeClient) {
                if (running && _state.value is BridgeState.Reconnecting) openSocket()
            }
        }
    }
}

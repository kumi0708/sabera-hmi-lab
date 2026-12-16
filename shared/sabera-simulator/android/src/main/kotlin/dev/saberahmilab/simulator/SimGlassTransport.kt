package dev.saberahmilab.simulator

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassGesture
import dev.saberahmilab.core.glass.GlassLinkState
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.core.glass.InputSource
import dev.saberahmilab.core.glass.LinkIssue
import dev.saberahmilab.core.glass.LinkPhase
import dev.saberahmilab.core.glass.TransportKind
import dev.saberahmilab.core.hud.CanvasOp
import dev.saberahmilab.core.hud.HudImage
import dev.saberahmilab.core.hud.HudText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** シミュレーターが「グラスに表示している」とみなす内容。 */
data class SimCanvas(
    val open: Boolean = false,
    val texts: Map<Int, HudText> = emptyMap(),
    val images: Map<Int, HudImage> = emptyMap(),
    /** 最後に反映した操作の時刻（端末の単調時刻 ms）。 */
    val lastAppliedAtMs: Long? = null,
)

/**
 * BLE 経路の障害注入設定。値は実機の実測ではなく、検証用に与える条件。
 */
data class SimFaults(
    /** キャンバス操作が表示に反映されるまでの遅延 ms。 */
    val latencyMs: Long = 60,
    val jitterMs: Long = 30,
    /** 操作が表示に反映されない確率 0..1。 */
    val dropRate: Float = 0f,
    /** 1 操作あたりの転送時間 ms（直列キューでの滞留を再現する）。 */
    val perOpTransferMs: Long = 25,
    /** 画像 1KB あたりの追加転送時間 ms。 */
    val imageMsPerKb: Long = 12,
)

data class SimStats(
    val opsQueued: Long = 0,
    val opsApplied: Long = 0,
    val opsDropped: Long = 0,
    /** キュー投入から表示反映までの遅延（シミュレーション値。実機の結果ではない）。 */
    val lastApplyLatencyMs: Long? = null,
    val queueDepth: Int = 0,
)

/**
 * 実機なしで HUD・入力・IMU を検証する GlassTransport。
 * 実機と同じドメインロジックを動かすため、SdkGlassTransport と同じ契約（execute は渡せたかだけを返す）に従う。
 */
class SimGlassTransport(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    seed: Long = 42,
    /** 仮想 IMU の送信周期 ms（実機の周期は未確認。シミュレーターの設定値）。 */
    private val imuIntervalMs: Long = 20,
) : GlassTransport {
    override val kind = TransportKind.SIMULATOR

    private val _link = MutableStateFlow(GlassLinkState.Disconnected)
    override val link: StateFlow<GlassLinkState> = _link.asStateFlow()

    private val _gestures = MutableSharedFlow<GlassGesture>(extraBufferCapacity = 32)
    override val gestures: SharedFlow<GlassGesture> = _gestures.asSharedFlow()

    private val _imu = MutableSharedFlow<ImuSample>(extraBufferCapacity = 256)
    override val imu: SharedFlow<ImuSample> = _imu.asSharedFlow()

    private val _imuStreaming = MutableStateFlow(false)
    override val imuStreaming: StateFlow<Boolean> = _imuStreaming.asStateFlow()

    private val _battery = MutableStateFlow<Int?>(null)
    override val batteryPercent: StateFlow<Int?> = _battery.asStateFlow()

    private val _canvas = MutableStateFlow(SimCanvas())
    val canvas: StateFlow<SimCanvas> = _canvas.asStateFlow()

    private val _stats = MutableStateFlow(SimStats())
    val stats: StateFlow<SimStats> = _stats.asStateFlow()

    val faults = MutableStateFlow(SimFaults())
    val head = VirtualHead(seed)

    private val random = Random(seed)
    private var queue = Channel<Pair<CanvasOp, Long>>(Channel.UNLIMITED)
    private var deliveryJob: Job? = null
    private var imuJob: Job? = null
    private var wantImu = false
    private var connectJob: Job? = null

    /** 接続する（接続にかかる時間も再現する）。 */
    fun connect(delayMs: Long = 400) {
        if (_link.value.canSend || _link.value.phase == LinkPhase.CONNECTING) return
        _link.value = GlassLinkState(LinkPhase.CONNECTING)
        connectJob = scope.launch {
            delay(delayMs)
            _link.value = GlassLinkState(LinkPhase.READY, deviceName = "SABERA (SIM)")
            _battery.value = 82
            startDelivery()
            if (wantImu) startImuStream()
        }
    }

    /** ユーザー操作による切断。 */
    fun disconnect() = drop(LinkIssue.USER_DISCONNECTED)

    /** 通信断を注入する。 */
    fun injectLinkLoss() = drop(LinkIssue.LINK_LOST)

    private fun drop(issue: LinkIssue) {
        connectJob?.cancel()
        deliveryJob?.cancel()
        imuJob?.cancel()
        queue.close()
        queue = Channel(Channel.UNLIMITED)
        _imuStreaming.value = false
        _battery.value = null
        // 実機でも切断でキャンバスは閉じる前提で扱う（再接続後に全体再描画される）。
        _canvas.value = SimCanvas()
        _stats.value = _stats.value.copy(queueDepth = 0)
        _link.value = GlassLinkState(LinkPhase.DISCONNECTED, issue = issue)
    }

    /** グラス側のタッチ操作を再現する。未接続では何も起きない（実機と同じ）。 */
    fun gesture(kind: GestureKind) {
        if (!_link.value.canSend) return
        _gestures.tryEmit(GlassGesture(kind, clock(), InputSource.SIMULATOR))
    }

    /** 記録の再生用: 出どころを REPLAY にして入力を流す。 */
    fun replayGesture(kind: GestureKind) {
        if (!_link.value.canSend) return
        _gestures.tryEmit(GlassGesture(kind, clock(), InputSource.REPLAY))
    }

    override fun execute(op: CanvasOp): Boolean {
        if (!_link.value.canSend) return false
        queue.trySend(op to clock())
        _stats.value = _stats.value.let { it.copy(opsQueued = it.opsQueued + 1, queueDepth = it.queueDepth + 1) }
        if (op != CanvasOp.Home && op != CanvasOp.Close) {
            _link.value = _link.value.copy(phase = LinkPhase.ACTIVE)
        } else {
            _link.value = _link.value.copy(phase = LinkPhase.READY)
        }
        return true
    }

    override fun setImuEnabled(enabled: Boolean) {
        wantImu = enabled
        if (!_link.value.canSend) return
        if (enabled) startImuStream() else {
            imuJob?.cancel()
            _imuStreaming.value = false
        }
    }

    override suspend fun dropPendingSends() {
        var dropped = 0
        while (queue.tryReceive().isSuccess) dropped++
        _stats.value = _stats.value.copy(queueDepth = (_stats.value.queueDepth - dropped).coerceAtLeast(0))
    }

    private fun startDelivery() {
        deliveryJob?.cancel()
        val q = queue
        deliveryJob = scope.launch {
            for ((op, queuedAt) in q) {
                val f = faults.value
                val transfer = f.perOpTransferMs + if (op is CanvasOp.PutImage) op.image.width * op.image.height / 1024 * f.imageMsPerKb else 0
                delay(transfer)
                val jitter = if (f.jitterMs > 0) random.nextLong(0, f.jitterMs + 1) else 0
                val applyDelay = (f.latencyMs + jitter - transfer).coerceAtLeast(0)
                delay(applyDelay)
                val dropped = f.dropRate > 0 && random.nextFloat() < f.dropRate
                _stats.value = _stats.value.let {
                    it.copy(
                        opsApplied = it.opsApplied + if (dropped) 0 else 1,
                        opsDropped = it.opsDropped + if (dropped) 1 else 0,
                        lastApplyLatencyMs = clock() - queuedAt,
                        queueDepth = (it.queueDepth - 1).coerceAtLeast(0),
                    )
                }
                if (!dropped) _canvas.value = apply(_canvas.value, op).copy(lastAppliedAtMs = clock())
            }
        }
    }

    private fun startImuStream() {
        imuJob?.cancel()
        _imuStreaming.value = true
        imuJob = scope.launch {
            val start = clock()
            while (isActive) {
                val now = clock()
                _imu.tryEmit(head.sample(deviceTimestampMs = now - start + 1, receivedAtMs = now, dtMs = imuIntervalMs))
                delay(imuIntervalMs)
            }
        }
    }

    companion object {
        /** SDK 資料に書かれた挙動に沿ってキャンバス操作を適用する。 */
        fun apply(c: SimCanvas, op: CanvasOp): SimCanvas = when (op) {
            is CanvasOp.ReplaceTexts -> SimCanvas(open = true, texts = op.texts.associateBy { it.id }, images = emptyMap())
            is CanvasOp.UpdateTexts -> {
                val t = c.texts.toMutableMap()
                op.texts.forEach { if (it.text.isEmpty()) t.remove(it.id) else t[it.id] = it }
                c.copy(open = true, texts = t)
            }
            is CanvasOp.PutImage -> c.copy(open = true, images = c.images + (op.image.id to op.image))
            is CanvasOp.RemoveImage -> c.copy(images = c.images - op.id)
            CanvasOp.Clear -> c.copy(texts = emptyMap(), images = emptyMap())
            CanvasOp.Close, CanvasOp.Home -> SimCanvas(open = false)
        }
    }
}

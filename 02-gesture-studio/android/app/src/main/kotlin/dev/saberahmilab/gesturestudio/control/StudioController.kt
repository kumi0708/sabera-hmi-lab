package dev.saberahmilab.gesturestudio.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.CommandTracker
import dev.saberahmilab.comm.SendResult
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.core.metrics.LogEntry
import dev.saberahmilab.fusion.ImuTracker
import dev.saberahmilab.fusion.ImuTrackerConfig
import dev.saberahmilab.gesturestudio.domain.EngineState
import dev.saberahmilab.gesturestudio.domain.EngineStatus
import dev.saberahmilab.gesturestudio.domain.GestureEngine
import dev.saberahmilab.gesturestudio.domain.GestureEngineConfig
import dev.saberahmilab.gesturestudio.domain.GestureHud
import dev.saberahmilab.gesturestudio.domain.GsCodec
import dev.saberahmilab.gesturestudio.domain.GsProtocol
import dev.saberahmilab.gesturestudio.domain.LastDetected
import dev.saberahmilab.gesturestudio.domain.MappingBinding
import dev.saberahmilab.gesturestudio.domain.MappingTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** PC との接続状態。 */
enum class PcLink { DISCONNECTED, CONNECTING, READY }

/** StudioController が画面に公開する UI 状態。 */
data class StudioUiState(
    val pcLink: PcLink = PcLink.DISCONNECTED,
    val engineStatus: EngineStatus? = null,
    val bindings: List<MappingBinding> = emptyList(),
    val port: Int = GsProtocol.DEFAULT_PORT,
    val logs: List<LogEntry> = emptyList(),
)

/**
 * ジェスチャーエンジンと PC ブリッジを束ねるコントローラー。
 * Android 非依存（JVM テスト可）。
 */
class StudioController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: (port: Int) -> BridgeClient,
    private val glassFactory: () -> GlassTransport?,
) {
    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val engine = GestureEngine(GestureEngineConfig())
    private val imuTracker = ImuTracker(ImuTrackerConfig())
    @Suppress("unused")
    private val tracker = CommandTracker(clock)

    private var bridge: BridgeClient? = null
    private var glass: GlassTransport? = null
    private var hud: HudScheduler? = null
    private var imuJob: Job? = null
    private var gestureJob: Job? = null
    private var bridgeJob: Job? = null

    // マッピングテーブル（端末内保持、明示操作で書き出し）
    private val bindings = mutableListOf<MappingBinding>()

    // --- 接続 ---

    fun connect(port: Int, pairingCode: String? = null) {
        if (port !in 1..65535) return
        bridge?.stop()
        val b = bridgeFactory(port)
        bridge = b
        bridgeJob = b.state.onEach { handleBridgeState(it) }.launchIn(scope)
        b.messages.onEach { handleMessage(it.type, it.payload.toString()) }.launchIn(scope)
        b.start(pairingCode)
        _uiState.update { it.copy(port = port, pcLink = PcLink.CONNECTING) }
        log(LogCategory.LINK, "PC 接続開始 port=$port")
    }

    fun disconnect() {
        bridge?.stop()
        bridge = null
        _uiState.update { it.copy(pcLink = PcLink.DISCONNECTED) }
        disarmIfArmed()
    }

    fun connectGlass(transport: GlassTransport) {
        glass = transport
        gestureJob = transport.gestures.onEach { handleGesture(it.kind) }.launchIn(scope)
        imuJob = transport.imu.onEach { sample ->
            val pose = imuTracker.accept(sample)
            if (pose != null) {
                val detected = engine.acceptPose(pose, clock())
                if (detected != null) onDetected(detected)
                refreshHud()
            }
        }.launchIn(scope)
        transport.setImuEnabled(true)
        val scheduler = HudScheduler(transport, scope, clock)
        scheduler.start()
        hud = scheduler
        log(LogCategory.INPUT, "グラス接続")
    }

    fun disconnectGlass() {
        glass?.setImuEnabled(false)
        imuJob?.cancel()
        gestureJob?.cancel()
        hud?.shutdown()
        hud = null
        glass = null
        disarmIfArmed()
        log(LogCategory.INPUT, "グラス切断")
    }

    // --- エンジン操作（UI から呼ぶ） ---

    fun startCalibrate() {
        engine.startCalibrate(clock())
        log(LogCategory.APP, "校正開始")
        refreshEngineStatus()
    }

    fun startRecord(gestureId: String) {
        engine.startRecord(gestureId, clock())
        log(LogCategory.APP, "記録開始 id=$gestureId")
        refreshEngineStatus()
    }

    fun stopRecord() {
        engine.stopRecord()
        refreshEngineStatus()
    }

    fun saveGesture(): Boolean {
        val ok = engine.saveGesture()
        if (ok) log(LogCategory.APP, "ジェスチャー保存完了") else log(LogCategory.ERROR, "保存失敗: サンプル不足")
        refreshEngineStatus()
        return ok
    }

    fun deleteGesture(id: String) {
        engine.deleteGesture(id)
        refreshEngineStatus()
    }

    fun arm() {
        engine.arm()
        imuTracker.recenter()
        refreshEngineStatus()
        log(LogCategory.APP, "ARMED")
    }

    fun disarm() {
        engine.disarm()
        refreshEngineStatus()
        log(LogCategory.APP, "DISARM")
    }

    fun pause() { engine.pause(); refreshEngineStatus() }
    fun resume() { engine.resume(); refreshEngineStatus() }

    fun setEnabled(id: String, enabled: Boolean) {
        engine.setEnabled(id, enabled)
        refreshEngineStatus()
    }

    fun addBinding(b: MappingBinding) {
        bindings.removeAll { it.gestureId == b.gestureId }
        bindings.add(b)
        _uiState.update { it.copy(bindings = bindings.toList()) }
    }

    fun removeBinding(gestureId: String) {
        bindings.removeAll { it.gestureId == gestureId }
        _uiState.update { it.copy(bindings = bindings.toList()) }
    }

    // --- 内部 ---

    private fun handleBridgeState(state: BridgeState) {
        val link = when (state) {
            is BridgeState.Ready  -> PcLink.READY
            is BridgeState.Connecting, is BridgeState.Authenticating -> PcLink.CONNECTING
            else -> PcLink.DISCONNECTED
        }
        _uiState.update { it.copy(pcLink = link) }
        if (link == PcLink.DISCONNECTED) disarmIfArmed()
        log(LogCategory.BRIDGE, "ブリッジ状態 $state")
    }

    private fun handleMessage(type: String, payload: String) {
        // サーバーからの操作受理（gesture.result）
        log(LogCategory.BRIDGE, "受信 $type")
    }

    private fun handleGesture(kind: GestureKind) {
        val now = clock()
        val status = engine.status(now)
        when (kind) {
            GestureKind.TAP -> {
                when (status.state) {
                    EngineState.READY   -> arm()
                    EngineState.PAUSED  -> resume()
                    EngineState.ARMED   -> pause()
                    else -> {}
                }
            }
            GestureKind.DOUBLE_TAP -> {}
            GestureKind.HOLD -> {
                if (status.state == EngineState.ARMED) disarm()
            }
        }
    }

    private fun onDetected(detected: LastDetected) {
        log(LogCategory.APP, "検出 ${detected.gestureId}  score=${detected.score}")
        // PC へ送信
        val payload = GsCodec.detectedPayload(detected)
        scope.launch {
            val result = bridge?.send(GsProtocol.T_DETECTED, payload)
            if (result is SendResult.NotReady) log(LogCategory.ERROR, "PC 未接続: 検出を送信できず")
        }
        // マッピング発火
        val binding = bindings.firstOrNull { it.gestureId == detected.gestureId && it.enabled } ?: return
        if (binding.target != MappingTarget.NONE) {
            log(LogCategory.APP, "マッピング発火 ${binding.target.id}:${binding.action}")
        }
        refreshEngineStatus()
    }

    private fun refreshEngineStatus() {
        val now = clock()
        val status = engine.status(now)
        val activeBinding = status.lastDetected?.let { d -> bindings.firstOrNull { it.gestureId == d.gestureId } }
        _uiState.update { it.copy(engineStatus = status, bindings = bindings.toList()) }
        val scene = GestureHud.build(status, activeBinding, now)
        hud?.submit(scene)
    }

    private fun refreshHud() {
        val now = clock()
        val status = engine.status(now)
        val activeBinding = status.lastDetected?.let { d -> bindings.firstOrNull { it.gestureId == d.gestureId } }
        val scene = GestureHud.build(status, activeBinding, now)
        hud?.submit(scene)
    }

    private fun disarmIfArmed() {
        if (engine.status(clock()).state == EngineState.ARMED) {
            engine.disarm()
            refreshEngineStatus()
        }
    }

    private fun log(cat: LogCategory, msg: String) {
        val entry = LogEntry(clock(), cat, msg)
        _uiState.update { s -> s.copy(logs = (s.logs + entry).takeLast(200)) }
    }
}

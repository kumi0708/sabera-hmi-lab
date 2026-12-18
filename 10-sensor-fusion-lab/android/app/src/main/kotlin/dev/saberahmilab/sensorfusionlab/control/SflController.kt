package dev.saberahmilab.sensorfusionlab.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.SendResult
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.core.metrics.LogEntry
import dev.saberahmilab.sensorfusionlab.domain.RecordMeta
import dev.saberahmilab.sensorfusionlab.domain.SflCodec
import dev.saberahmilab.sensorfusionlab.domain.SflEngine
import dev.saberahmilab.sensorfusionlab.domain.SflEngineConfig
import dev.saberahmilab.sensorfusionlab.domain.SflEngineStatus
import dev.saberahmilab.sensorfusionlab.domain.SflHud
import dev.saberahmilab.sensorfusionlab.domain.SflProtocol
import dev.saberahmilab.sensorfusionlab.domain.SflState
import dev.saberahmilab.sensorfusionlab.domain.SourceKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PcLink { DISCONNECTED, CONNECTING, READY }

data class SflUiState(
    val pcLink: PcLink = PcLink.DISCONNECTED,
    val engineStatus: SflEngineStatus? = null,
    val port: Int = SflProtocol.DEFAULT_PORT,
    val logs: List<LogEntry> = emptyList(),
)

/**
 * センサーフュージョンエンジンと PC ブリッジを束ねるコントローラー。
 */
class SflController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: (port: Int) -> BridgeClient,
) {
    private val _uiState = MutableStateFlow(SflUiState())
    val uiState: StateFlow<SflUiState> = _uiState.asStateFlow()

    private val engine = SflEngine(SflEngineConfig())

    private var bridge: BridgeClient? = null
    private var glass: GlassTransport? = null
    private var hud: HudScheduler? = null
    private var imuJob: Job? = null
    private var bridgeJob: Job? = null

    // --- PC 接続 ---

    fun connect(port: Int, pairingCode: String? = null) {
        if (port !in 1..65535) return
        bridge?.stop()
        val b = bridgeFactory(port)
        bridge = b
        bridgeJob = b.state.onEach { handleBridgeState(it) }.launchIn(scope)
        b.start(pairingCode)
        _uiState.update { it.copy(port = port, pcLink = PcLink.CONNECTING) }
        log(LogCategory.LINK, "PC 接続開始 port=$port")
    }

    fun disconnect() {
        bridge?.stop()
        bridge = null
        _uiState.update { it.copy(pcLink = PcLink.DISCONNECTED) }
        log(LogCategory.LINK, "PC 切断")
    }

    // --- グラス接続 ---

    fun connectGlass(transport: GlassTransport) {
        glass = transport
        imuJob = transport.imu.onEach { sample ->
            val nowMs = clock()
            val pose = engine.accept(sample, nowMs)
            refreshStatus()
            if (pose != null) {
                val pr = engine.poseSnapshot().lastOrNull() ?: return@onEach
                scope.launch {
                    bridge?.send(SflProtocol.T_POSE, SflCodec.posePayload(pr))
                    bridge?.send(SflProtocol.T_SAMPLE, SflCodec.samplePayload(
                        engine.imuSnapshot().lastOrNull() ?: return@launch
                    ))
                }
            }
        }.launchIn(scope)
        transport.setImuEnabled(true)
        engine.setSource(SourceKind.GLASS)
        val scheduler = HudScheduler(transport, scope, clock)
        scheduler.start()
        hud = scheduler
        refreshStatus()
        log(LogCategory.INPUT, "グラス接続 (LIVE)")
    }

    fun disconnectGlass() {
        glass?.setImuEnabled(false)
        imuJob?.cancel()
        hud?.shutdown()
        hud = null
        glass = null
        engine.setSource(null)
        refreshStatus()
        log(LogCategory.INPUT, "グラス切断")
    }

    fun connectGlassSim(transport: GlassTransport) {
        glass = transport
        imuJob = transport.imu.onEach { sample ->
            engine.accept(sample, clock())
            refreshStatus()
        }.launchIn(scope)
        transport.setImuEnabled(true)
        engine.setSource(SourceKind.SIMULATOR)
        val scheduler = HudScheduler(transport, scope, clock)
        scheduler.start()
        hud = scheduler
        refreshStatus()
        log(LogCategory.INPUT, "シミュレーター接続")
    }

    // --- エンジン操作 ---

    fun startCalibrate() {
        engine.startCalibrate(clock())
        refreshStatus()
        log(LogCategory.APP, "校正開始")
    }

    fun recenter() {
        engine.recenter()
        log(LogCategory.APP, "リセンター")
    }

    fun startRecord(): Boolean {
        val ok = engine.startRecord(clock())
        refreshStatus()
        if (ok) log(LogCategory.APP, "記録開始") else log(LogCategory.ERROR, "記録開始失敗: LIVE 状態ではありません")
        return ok
    }

    fun stopRecord(): RecordMeta? {
        val meta = engine.stopRecord(clock())
        refreshStatus()
        if (meta != null) {
            log(LogCategory.APP, "記録完了 ${meta.sampleCount} smpl")
            scope.launch {
                val payload = SflCodec.statusPayload(engine.status(clock()))
                bridge?.send(SflProtocol.T_STATUS, payload)
            }
        }
        return meta
    }

    fun discardRecord() {
        engine.discardRecord()
        refreshStatus()
        log(LogCategory.APP, "記録破棄")
    }

    // --- 内部 ---

    private fun handleBridgeState(state: BridgeState) {
        val link = when (state) {
            is BridgeState.Ready  -> PcLink.READY
            is BridgeState.Connecting, is BridgeState.Authenticating,
            is BridgeState.NeedsPairing, is BridgeState.Reconnecting,
            is BridgeState.Stale -> PcLink.CONNECTING
            is BridgeState.Idle -> PcLink.DISCONNECTED
        }
        _uiState.update { it.copy(pcLink = link) }
        log(LogCategory.BRIDGE, "ブリッジ状態 $state")
    }

    private fun refreshStatus() {
        val now = clock()
        val status = engine.status(now)
        _uiState.update { it.copy(engineStatus = status) }
        hud?.submit(SflHud.build(status, now))
    }

    private fun log(cat: LogCategory, msg: String) {
        val entry = LogEntry(clock(), cat, msg)
        _uiState.update { s -> s.copy(logs = (s.logs + entry).takeLast(200)) }
    }
}

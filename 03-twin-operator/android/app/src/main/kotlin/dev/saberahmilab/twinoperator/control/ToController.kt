package dev.saberahmilab.twinoperator.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.core.metrics.LogEntry
import dev.saberahmilab.twinoperator.domain.EntityState
import dev.saberahmilab.twinoperator.domain.ReplayState
import dev.saberahmilab.twinoperator.domain.ScenarioId
import dev.saberahmilab.twinoperator.domain.ToCodec
import dev.saberahmilab.twinoperator.domain.ToProtocol
import dev.saberahmilab.twinoperator.domain.TwinHud
import dev.saberahmilab.twinoperator.domain.TwinSimulator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PcLink { DISCONNECTED, CONNECTING, READY }

data class ToUiState(
    val pcLink: PcLink = PcLink.DISCONNECTED,
    val port: Int = ToProtocol.DEFAULT_PORT,
    val scenario: ScenarioId = ScenarioId.NORMAL,
    val replayState: ReplayState = ReplayState.LIVE,
    val simTimeMs: Long = 0L,
    val entities: List<EntityState> = emptyList(),
    val selectedId: String? = null,
    val logs: List<LogEntry> = emptyList(),
)

/**
 * デジタルツインコントローラー。シミュレーターを駆動しブリッジ・HUD を橋渡しする。
 */
class ToController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: (port: Int) -> BridgeClient,
) {
    private val _uiState = MutableStateFlow(ToUiState())
    val uiState: StateFlow<ToUiState> = _uiState.asStateFlow()

    private var bridge: BridgeClient? = null
    private var glass: GlassTransport? = null
    private var hud: HudScheduler? = null
    private var gestureJob: Job? = null
    private var bridgeJob: Job? = null
    private var simJob: Job? = null

    // シミュレーター（seed は固定。シナリオ変更で再生成）
    private var simulator = TwinSimulator(seed = 42L, scenarioId = ScenarioId.NORMAL)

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
        gestureJob = transport.gestures.onEach { gesture ->
            handleGesture(gesture.kind)
        }.launchIn(scope)
        val scheduler = HudScheduler(transport, scope, clock)
        scheduler.start()
        hud = scheduler
        refreshHud()
        log(LogCategory.INPUT, "グラス接続")
    }

    fun disconnectGlass() {
        gestureJob?.cancel()
        hud?.shutdown()
        hud = null
        glass = null
        log(LogCategory.INPUT, "グラス切断")
    }

    // --- シミュレーター駆動 ---

    fun startSim() {
        if (simJob?.isActive == true) return
        simJob = scope.launch {
            log(LogCategory.APP, "シミュレーター開始 scenario=${_uiState.value.scenario.id}")
            while (isActive) {
                simulator.tick(TwinSimulator.TICK_MS)
                val entities = simulator.snapshot()
                val nowMs = simulator.currentSimTimeMs()
                _uiState.update { it.copy(entities = entities, simTimeMs = nowMs) }
                broadcastEntities(entities)
                refreshHud()
                delay(LIVE_TICK_INTERVAL_MS)
            }
        }
    }

    fun stopSim() {
        simJob?.cancel()
        simJob = null
        _uiState.update { it.copy(replayState = ReplayState.PAUSED) }
        log(LogCategory.APP, "シミュレーター停止")
    }

    // --- シナリオ変更 ---

    fun changeScenario(scenario: ScenarioId, params: Map<String, Float> = emptyMap()) {
        stopSim()
        simulator = TwinSimulator(seed = 42L, scenarioId = scenario, params = params)
        _uiState.update { it.copy(scenario = scenario, replayState = ReplayState.LIVE, simTimeMs = 0L, entities = emptyList()) }
        scope.launch {
            bridge?.send(ToProtocol.T_SCENARIO, ToCodec.scenarioPayload(scenario, 42L, params))
        }
        log(LogCategory.APP, "シナリオ変更 -> ${scenario.id}")
        startSim()
    }

    // --- タイムトラベル ---

    fun seek(targetMs: Long) {
        stopSim()
        val actual = simulator.seekTo(targetMs)
        val entities = simulator.snapshot()
        _uiState.update { it.copy(entities = entities, simTimeMs = actual, replayState = ReplayState.REPLAYING) }
        scope.launch {
            bridge?.send(ToProtocol.T_REPLAY, ToCodec.replayPayload(ReplayState.REPLAYING, actual))
        }
        refreshHud()
        log(LogCategory.APP, "シーク -> $actual ms")
    }

    fun resumeFromSeek() {
        _uiState.update { it.copy(replayState = ReplayState.LIVE) }
        startSim()
    }

    // --- エンティティ選択 ---

    fun selectEntity(entityId: String?) {
        _uiState.update { it.copy(selectedId = entityId) }
        scope.launch {
            if (entityId != null) {
                bridge?.send(ToProtocol.T_SELECT, ToCodec.selectPayload(entityId))
            }
        }
        refreshHud()
        log(LogCategory.APP, "選択 -> $entityId")
    }

    // --- 内部 ---

    private fun handleGesture(kind: GestureKind) {
        val entities = _uiState.value.entities
        if (entities.isEmpty()) return
        val selectedId = _uiState.value.selectedId
        val idx = entities.indexOfFirst { it.entityId == selectedId }.coerceAtLeast(0)
        val next = when (kind) {
            GestureKind.DOUBLE_TAP -> entities[(idx + 1) % entities.size]
            GestureKind.TAP        -> entities.getOrNull(idx) ?: entities.first()
            GestureKind.HOLD       -> return
        }
        selectEntity(next.entityId)
    }

    private fun handleBridgeState(state: BridgeState) {
        val link = when (state) {
            is BridgeState.Ready  -> PcLink.READY
            is BridgeState.Connecting, is BridgeState.Authenticating,
            is BridgeState.NeedsPairing, is BridgeState.Reconnecting,
            is BridgeState.Stale -> PcLink.CONNECTING
            is BridgeState.Idle  -> PcLink.DISCONNECTED
        }
        _uiState.update { it.copy(pcLink = link) }
        log(LogCategory.BRIDGE, "ブリッジ状態 $state")
    }

    private fun broadcastEntities(entities: List<EntityState>) {
        val b = bridge ?: return
        scope.launch {
            entities.forEach { e ->
                b.send(ToProtocol.T_ENTITY, ToCodec.entityPayload(e))
            }
        }
    }

    private fun refreshHud() {
        val s = _uiState.value
        val selected = s.entities.find { it.entityId == s.selectedId }
        hud?.submit(TwinHud.build(selected, s.scenario, s.replayState, s.simTimeMs))
    }

    private fun log(cat: LogCategory, msg: String) {
        val entry = LogEntry(clock(), cat, msg)
        _uiState.update { s -> s.copy(logs = (s.logs + entry).takeLast(200)) }
    }

    companion object {
        const val LIVE_TICK_INTERVAL_MS = 500L
    }
}

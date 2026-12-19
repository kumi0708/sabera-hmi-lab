package dev.saberahmilab.vjconductor.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.vjconductor.domain.InputLock
import dev.saberahmilab.vjconductor.domain.PcLink
import dev.saberahmilab.vjconductor.domain.TransitionMode
import dev.saberahmilab.vjconductor.domain.VjEngine
import dev.saberahmilab.vjconductor.domain.VjHud
import dev.saberahmilab.vjconductor.domain.VjProtocol
import dev.saberahmilab.vjconductor.domain.VjScene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VjUiState(
    val pcLink: PcLink = PcLink.DISCONNECTED,
    val currentScene: VjScene = VjScene.PARTICLES,
    val nextScene: VjScene = VjScene.RIPPLE,
    val bpm: Float = 120f,
    val intensity: Float = 0.5f,
    val speed: Float = 0.5f,
    val colorShift: Float = 0.0f,
    val inputLock: InputLock = InputLock.UNLOCKED,
    val transitionMode: TransitionMode = TransitionMode.CROSSFADE,
    val beatCount: Int = 1,
    val port: Int = VjProtocol.DEFAULT_PORT,
    val simulated: Boolean = false,
    val glassConnected: Boolean = false,
)

class VjController(
    private val engine: VjEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: ((port: Int) -> BridgeClient)? = null,
) {
    private val _uiState = MutableStateFlow(VjUiState())
    val uiState: StateFlow<VjUiState> = _uiState.asStateFlow()

    private var bridge: BridgeClient? = null
    private var hudScheduler: HudScheduler? = null
    private var engineTickJob: Job? = null
    private var linkJob: Job? = null
    private var activeGlass: GlassTransport? = null
    private var dirty = false
    private var imuJob: Job? = null
    private var gestureJob: Job? = null
    private var bridgeStateJob: Job? = null

    fun connectBridge(port: Int, pairingCode: String? = null) {
        if (port !in 1..65535) return
        bridge?.stop()
        val factory = bridgeFactory ?: return
        val client = factory(port)
        bridge = client
        client.start(pairingCode)

        bridgeStateJob?.cancel()
        bridgeStateJob = scope.launch {
            client.state.collect { state ->
                val pcLink = when (state) {
                    is BridgeState.Idle -> PcLink.DISCONNECTED
                    is BridgeState.Connecting,
                    is BridgeState.Authenticating,
                    is BridgeState.NeedsPairing,
                    is BridgeState.Reconnecting -> PcLink.CONNECTING
                    is BridgeState.Ready,
                    is BridgeState.Stale -> PcLink.READY
                }
                _uiState.value = _uiState.value.copy(pcLink = pcLink, port = port)
            }
        }
    }

    fun disconnectBridge() {
        bridge?.stop()
        bridge = null
        bridgeStateJob?.cancel()
        _uiState.value = _uiState.value.copy(pcLink = PcLink.DISCONNECTED)
    }

    fun connectGlass(transport: GlassTransport) {
        disconnectGlass()
        activeGlass = transport
        hudScheduler = HudScheduler(transport, scope, clock).also { it.start() }
        startImuCollection(transport)
        startGestureCollection(transport)
        linkJob = scope.launch {
            transport.link.collect { state ->
                _uiState.value = _uiState.value.copy(glassConnected = state.canSend,
                    simulated = transport is dev.saberahmilab.simulator.SimGlassTransport)
                if (state.canSend) pushHud()
            }
        }
    }

    fun disconnectGlass() {
        linkJob?.cancel()
        activeGlass?.setImuEnabled(false)
        activeGlass = null
        dirty = false
        imuJob?.cancel(); imuJob = null
        gestureJob?.cancel(); gestureJob = null
        hudScheduler?.shutdown(); hudScheduler = null
        _uiState.value = _uiState.value.copy(glassConnected = false)
    }

    private fun startImuCollection(transport: GlassTransport) {
        transport.setImuEnabled(true)
        imuJob = scope.launch {
            transport.imu.collect { sample ->
                engine.updateFromImu(sample.yawDeg, sample.pitchDeg, 0f)
                dirty = true
            }
        }
    }

    private fun startGestureCollection(transport: GlassTransport) {
        gestureJob = scope.launch {
            transport.gestures.collect { gesture ->
                when (gesture.kind) {
                    GestureKind.TAP -> {
                        engine.triggerTransition()
                        sendTrigger("transition")
                        syncUiFromEngine()
                        pushHud()
                    }
                    GestureKind.DOUBLE_TAP -> {
                        val scenes = VjScene.entries
                        val idx = scenes.indexOf(engine.currentScene)
                        engine.cueScene(scenes[(idx + 1) % scenes.size])
                        syncUiFromEngine()
                        pushHud()
                    }
                    GestureKind.HOLD -> {
                        engine.toggleLock()
                        syncUiFromEngine()
                        pushHud()
                    }
                }
            }
        }
    }

    fun startEngineLoop() {
        engineTickJob?.cancel()
        engineTickJob = scope.launch {
            while (true) {
                engine.tick(clock())
                syncUiFromEngine()
                if (dirty) {
                    dirty = false
                    sendControl()
                    pushHud()
                }
                delay(50)
            }
        }
    }

    fun stopEngineLoop() {
        engineTickJob?.cancel()
        engineTickJob = null
    }

    fun tapBeat() {
        engine.tapBeat(clock())
        syncUiFromEngine()
    }

    fun setBpm(bpm: Float) {
        engine.setBpm(bpm)
        syncUiFromEngine()
    }

    fun setScene(scene: VjScene) {
        engine.cueScene(scene)
        engine.triggerTransition()
        sendControl()
        syncUiFromEngine()
        pushHud()
    }

    fun setNextScene(scene: VjScene) {
        engine.cueScene(scene)
        syncUiFromEngine()
    }

    fun setTransitionMode(mode: TransitionMode) {
        engine.setTransitionMode(mode)
        syncUiFromEngine()
    }

    private fun syncUiFromEngine() {
        _uiState.value = _uiState.value.copy(
            currentScene = engine.currentScene,
            nextScene = engine.nextScene,
            bpm = engine.bpm,
            intensity = engine.currentParams.intensity,
            speed = engine.currentParams.speed,
            colorShift = engine.currentParams.colorShift,
            inputLock = engine.inputLock,
            transitionMode = engine.transitionMode,
            beatCount = engine.beatCountForDisplay(),
        )
    }

    private fun pushHud() {
        val scheduler = hudScheduler ?: return
        val scene = if (_uiState.value.glassConnected) {
            VjHud.build(
                scene = engine.currentScene,
                nextScene = engine.nextScene,
                bpm = engine.bpm,
                params = engine.currentParams,
                lock = engine.inputLock,
                beatCount = engine.beatCountForDisplay(),
            )
        } else {
            VjHud.idle()
        }
        scheduler.submit(scene)
    }

    private fun sendControl() {
        bridge?.send(VjProtocol.T_CONTROL, engine.controlPayload())
    }

    private fun sendTrigger(action: String) {
        sendControl()
        bridge?.send(VjProtocol.T_TRIGGER, engine.triggerPayload(action))
    }

    fun shutdown() {
        stopEngineLoop()
        disconnectGlass()
        disconnectBridge()
    }
}

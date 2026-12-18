package dev.saberahmilab.signalvision.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.signalvision.domain.FaultKind
import dev.saberahmilab.signalvision.domain.SignalFrame
import dev.saberahmilab.signalvision.domain.SignalPhase
import dev.saberahmilab.signalvision.domain.SourceMode
import dev.saberahmilab.signalvision.domain.SvEngine
import dev.saberahmilab.signalvision.domain.SvProtocol
import dev.saberahmilab.signalvision.domain.buildSvHud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

class SvController(
    private val engine: SvEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: ((port: Int) -> BridgeClient)? = null,
) {
    private var bridge: BridgeClient? = null
    private var scheduler: HudScheduler? = null
    private val _bridgeState = MutableStateFlow<BridgeState>(BridgeState.Idle)
    val bridgeState: StateFlow<BridgeState> = _bridgeState.asStateFlow()
    val log = mutableListOf<String>()

    fun connectBridge(port: Int = SvProtocol.DEFAULT_PORT, pairingCode: String? = null) {
        if (port !in 1..65535) return
        val factory = bridgeFactory ?: return
        bridge?.stop()
        val b = factory(port)
        bridge = b
        scope.launch {
            b.state.collect { state ->
                _bridgeState.value = state
                when (state) {
                    is BridgeState.Idle -> {}
                    is BridgeState.Connecting -> log.add("接続中...")
                    is BridgeState.Authenticating -> log.add("認証中...")
                    is BridgeState.NeedsPairing -> log.add("ペアリング待ち")
                    is BridgeState.Ready -> { log.add("ブリッジ接続完了"); pushHud() }
                    is BridgeState.Stale -> log.add("接続が古くなりました")
                    is BridgeState.Reconnecting -> log.add("再接続中...")
                }
            }
        }
        scope.launch {
            b.messages.collect { msg ->
                when (msg.type) {
                    SvProtocol.T_SIGNAL_FRAME -> handleSignalFrame(msg.payload)
                }
            }
        }
        b.start(pairingCode)
    }

    fun disconnectBridge() {
        bridge?.stop()
        bridge = null
        _bridgeState.value = BridgeState.Idle
    }

    fun connectGlass(transport: GlassTransport) {
        val sched = HudScheduler(transport, scope, clock)
        scheduler = sched
        sched.start()
        scope.launch {
            transport.gestures.collect { gesture ->
                when (gesture.kind) {
                    GestureKind.TAP -> pushHud()
                    GestureKind.DOUBLE_TAP -> {}
                    GestureKind.HOLD -> {}
                }
            }
        }
    }

    fun setFault(kind: FaultKind) {
        engine.setFault(kind)
        bridge?.send(SvProtocol.T_SIGNAL_INJECT, engine.injectPayload(kind))
        pushHud()
    }

    private fun handleSignalFrame(payload: JsonObject) {
        val frameId = payload["frameId"]?.jsonPrimitive?.content ?: return
        val intersectionId = payload["intersectionId"]?.jsonPrimitive?.content ?: return
        val phaseStr = payload["phase"]?.jsonPrimitive?.content ?: "UNKNOWN"
        val phase = SignalPhase.entries.firstOrNull { it.name == phaseStr } ?: SignalPhase.UNKNOWN
        val ts = payload["timestampMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: System.currentTimeMillis()
        val modeStr = payload["sourceMode"]?.jsonPrimitive?.content ?: "SIM"
        val mode = SourceMode.entries.firstOrNull { it.name == modeStr } ?: SourceMode.SIM
        val frame = SignalFrame(frameId, intersectionId, phase, ts, System.currentTimeMillis(), mode)
        engine.receiveFrame(frame, System.currentTimeMillis())
        pushHud()
    }

    private fun pushHud() {
        val nowMs = System.currentTimeMillis()
        engine.updateFreshness(nowMs)
        val scene = buildSvHud(engine.freshnessState, engine.sourceMode, engine.ageMs(nowMs), FaultKind.NONE)
        scheduler?.submit(scene)
    }

    fun shutdown() {
        disconnectBridge()
        scheduler?.shutdown()
    }
}

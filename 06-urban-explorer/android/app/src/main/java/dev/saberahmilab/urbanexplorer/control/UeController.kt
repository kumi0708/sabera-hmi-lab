package dev.saberahmilab.urbanexplorer.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.urbanexplorer.domain.PoiCategory
import dev.saberahmilab.urbanexplorer.domain.UeEngine
import dev.saberahmilab.urbanexplorer.domain.UeProtocol
import dev.saberahmilab.urbanexplorer.domain.buildUeHud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonPrimitive

class UeController(
    private val engine: UeEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: ((port: Int) -> BridgeClient)? = null,
) {
    private var bridge: BridgeClient? = null
    private var scheduler: HudScheduler? = null
    private val _bridgeState = MutableStateFlow<BridgeState>(BridgeState.Idle)
    val bridgeState: StateFlow<BridgeState> = _bridgeState.asStateFlow()
    val log = mutableListOf<String>()

    fun connectBridge(port: Int = UeProtocol.DEFAULT_PORT, pairingCode: String? = null) {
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
                    GestureKind.DOUBLE_TAP -> sendSelection()
                    GestureKind.HOLD -> {}
                }
            }
        }
    }

    fun updatePosition(lat: Double, lon: Double, accuracyM: Double) {
        engine.updatePosition(lat, lon, accuracyM)
        pushHud()
        sendSelection()
    }

    private fun sendSelection() {
        val sel = engine.selected ?: return
        bridge?.send(
            UeProtocol.T_URBAN_SELECTION,
            engine.selectionPayload(sel.poi.id, sel.distanceM, sel.positionAccuracyM)
        )
    }

    private fun pushHud() {
        val scene = buildUeHud(engine.selected)
        scheduler?.submit(scene)
    }

    fun shutdown() {
        disconnectBridge()
        scheduler?.shutdown()
    }
}

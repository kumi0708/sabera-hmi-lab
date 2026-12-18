package dev.saberahmilab.signalvision

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.SdkGlassTransport
import dev.saberahmilab.signalvision.control.SvController
import dev.saberahmilab.signalvision.domain.FaultKind
import dev.saberahmilab.signalvision.domain.FreshnessState
import dev.saberahmilab.signalvision.domain.SignalFrame
import dev.saberahmilab.signalvision.domain.SourceMode
import dev.saberahmilab.signalvision.domain.SvEngine
import dev.saberahmilab.signalvision.domain.SvProtocol
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class SvViewModel : ViewModel() {
    private val engine = SvEngine()
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
    private val tokenStore = object : TokenStore {
        private var token: String? = null
        override fun load() = token
        override fun save(t: String?) { token = t }
    }

    val controller = SvController(
        engine = engine,
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                config = BridgeConfig(
                    url = SvProtocol.bridgeUrl(port),
                    appId = SvProtocol.APP_ID,
                    role = "researcher",
                    clientName = "Signal Vision (${Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        }
    )

    val bridgeState: StateFlow<BridgeState> = controller.bridgeState
    val freshnessState: StateFlow<FreshnessState> = bridgeState
        .map { engine.freshnessState }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.freshnessState)
    val frames: StateFlow<Map<String, SignalFrame>> = bridgeState
        .map { engine.frames }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.frames)
    val selectedFrame: StateFlow<SignalFrame?> = bridgeState
        .map { engine.selectedFrame }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.selectedFrame)

    fun connectBridge(port: Int = SvProtocol.DEFAULT_PORT, pairingCode: String? = null) = controller.connectBridge(port, pairingCode)
    fun disconnectBridge() = controller.disconnectBridge()
    fun connectGlassSdk(activity: Activity) {
        val sdk = SdkGlassTransport(activity)
        controller.connectGlass(sdk)
    }
    fun setFault(kind: FaultKind) = controller.setFault(kind)
    fun selectIntersection(id: String?) = engine.selectIntersection(id)

    override fun onCleared() {
        super.onCleared()
        controller.shutdown()
    }
}

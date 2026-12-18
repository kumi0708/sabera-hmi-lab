package dev.saberahmilab.agentcommander

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.agentcommander.control.AcController
import dev.saberahmilab.agentcommander.domain.AcEngine
import dev.saberahmilab.agentcommander.domain.AcProtocol
import dev.saberahmilab.agentcommander.domain.AgentSession
import dev.saberahmilab.agentcommander.domain.ReviewRequest
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.SdkGlassTransport
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class AcViewModel : ViewModel() {
    private val engine = AcEngine()
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
    private val tokenStore = object : TokenStore {
        private var token: String? = null
        override fun load() = token
        override fun save(t: String?) { token = t }
    }

    val controller = AcController(
        engine = engine,
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                config = BridgeConfig(
                    url = AcProtocol.bridgeUrl(port),
                    appId = AcProtocol.APP_ID,
                    role = "observer",
                    clientName = "Agent Commander (${Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        }
    )

    val bridgeState: StateFlow<BridgeState> = controller.bridgeState
    val sessions: StateFlow<List<AgentSession>> = bridgeState.map { engine.sessions }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.sessions)
    val reviews: StateFlow<List<ReviewRequest>> = bridgeState.map { engine.reviews }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.reviews)

    fun connectBridge(port: Int = AcProtocol.DEFAULT_PORT, pairingCode: String? = null) = controller.connectBridge(port, pairingCode)
    fun disconnectBridge() = controller.disconnectBridge()
    fun acknowledgeReview(requestId: String) = controller.acknowledgeFirst(requestId)
    fun connectGlassSdk(activity: Activity) {
        val sdk = SdkGlassTransport(activity)
        controller.connectGlass(sdk)
    }
    fun loadDemo() {
        engine.loadDemo(System.currentTimeMillis())
    }

    override fun onCleared() {
        super.onCleared()
        controller.shutdown()
    }
}

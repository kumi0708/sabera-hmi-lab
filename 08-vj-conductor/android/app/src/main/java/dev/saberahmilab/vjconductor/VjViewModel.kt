package dev.saberahmilab.vjconductor

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.SdkGlassTransport
import dev.saberahmilab.simulator.SimGlassTransport
import dev.saberahmilab.vjconductor.control.VjController
import dev.saberahmilab.vjconductor.control.VjUiState
import dev.saberahmilab.vjconductor.domain.TransitionMode
import dev.saberahmilab.vjconductor.domain.VjEngine
import dev.saberahmilab.vjconductor.domain.VjProtocol
import dev.saberahmilab.vjconductor.domain.VjScene
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class VjViewModel : ViewModel() {
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    private val tokenStore = object : TokenStore {
        private var token: String? = null
        override fun load(): String? = token
        override fun save(token: String?) { this.token = token }
    }

    private val engine = VjEngine()
    private val controller = VjController(
        engine = engine,
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                config = BridgeConfig(
                    url = VjProtocol.bridgeUrl(port),
                    appId = VjProtocol.APP_ID,
                    role = "controller",
                    clientName = "VJ Conductor (${Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        },
    )

    val uiState: StateFlow<VjUiState> = controller.uiState

    init {
        controller.startEngineLoop()
    }

    fun connectBridge(port: Int, pairingCode: String? = null) = controller.connectBridge(port, pairingCode)
    fun disconnectBridge() = controller.disconnectBridge()

    fun connectGlassSim() {
        val sim = SimGlassTransport(viewModelScope, clock)
        sim.connect(delayMs = 0)
        controller.connectGlass(sim)
    }

    private var live: SdkGlassTransport? = null

    fun connectGlassSdk(activity: Activity) {
        val sdk = live ?: SdkGlassTransport(activity.applicationContext, viewModelScope).also { live = it }
        if (!sdk.hasPermissions() || !sdk.isBluetoothOn()) {
            android.widget.Toast.makeText(activity, "Bluetoothと付近のデバイスの許可を確認してください", 1).show()
            return
        }
        controller.connectGlass(sdk)
        if (!sdk.link.value.canSend) {
            if (sdk.hasRegisteredDevice) sdk.connectLast()
            else viewModelScope.launch { sdk.selectDevice(activity) }
        }
    }

    fun disconnectGlass() = controller.disconnectGlass()

    fun tapBeat() = controller.tapBeat()
    fun setBpm(bpm: Float) = controller.setBpm(bpm)
    fun setScene(scene: VjScene) = controller.setScene(scene)
    fun setNextScene(scene: VjScene) = controller.setNextScene(scene)
    fun setTransitionMode(mode: TransitionMode) = controller.setTransitionMode(mode)

    override fun onCleared() {
        super.onCleared()
        controller.shutdown()
    }
}

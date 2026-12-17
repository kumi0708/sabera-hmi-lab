package dev.saberahmilab.twinoperator

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.SdkGlassTransport
import dev.saberahmilab.simulator.SimGlassTransport
import dev.saberahmilab.twinoperator.control.ToController
import dev.saberahmilab.twinoperator.domain.ToProtocol
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class ToViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("twin_operator", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            if (token == null) prefs.edit().remove(KEY_TOKEN).apply()
            else prefs.edit().putString(KEY_TOKEN, token).apply()
        }
    }

    val controller = ToController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = ToProtocol.bridgeUrl(port),
                    appId = ToProtocol.APP_ID,
                    role = ToProtocol.ROLE_VIEWER,
                    clientName = "Twin Operator (${android.os.Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        },
    )

    val uiState = controller.uiState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = controller.uiState.value,
    )

    fun startSim() = controller.startSim()

    fun connectGlassSim() {
        val sim = SimGlassTransport(viewModelScope, clock)
        sim.connect(delayMs = 0)
        controller.connectGlass(sim)
    }

    fun connectGlassSdk(activity: android.app.Activity) {
        val transport = SdkGlassTransport(activity)
        controller.connectGlass(transport)
    }

    override fun onCleared() {
        controller.disconnectGlass()
        controller.disconnect()
        controller.stopSim()
    }

    companion object {
        private const val KEY_TOKEN = "bridge_token"
    }
}

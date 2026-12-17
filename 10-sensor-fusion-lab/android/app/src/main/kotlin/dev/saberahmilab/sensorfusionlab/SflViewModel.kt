package dev.saberahmilab.sensorfusionlab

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
import dev.saberahmilab.sensorfusionlab.control.SflController
import dev.saberahmilab.sensorfusionlab.domain.SflProtocol
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class SflViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("sensor_fusion_lab", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            if (token == null) prefs.edit().remove(KEY_TOKEN).apply()
            else prefs.edit().putString(KEY_TOKEN, token).apply()
        }
    }

    val controller = SflController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = SflProtocol.bridgeUrl(port),
                    appId = SflProtocol.APP_ID,
                    role = SflProtocol.ROLE_VIEWER,
                    clientName = "Sensor Fusion Lab (${android.os.Build.MODEL})",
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

    fun connectGlassSim() {
        val sim = SimGlassTransport(viewModelScope, clock)
        sim.connect(delayMs = 0)
        controller.connectGlassSim(sim)
    }

    fun connectGlassSdk(activity: android.app.Activity) {
        val transport = SdkGlassTransport(activity)
        controller.connectGlass(transport)
    }

    override fun onCleared() {
        controller.disconnectGlass()
        controller.disconnect()
    }

    companion object {
        private const val KEY_TOKEN = "bridge_token"
    }
}

package dev.saberahmilab.gesturestudio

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
import dev.saberahmilab.gesturestudio.control.StudioController
import dev.saberahmilab.gesturestudio.domain.GsProtocol
import dev.saberahmilab.gesturestudio.domain.MappingBinding
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** グラスの接続経路。ユーザーが明示的に選ぶ（MASTER_SPEC 5.1）。 */
enum class GlassMode(val ja: String) { NONE("使わない"), SIM("シミュレーター"), LIVE("実機（SABERA）") }

class GestureStudioViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("gesture_studio", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            if (token == null) prefs.edit().remove(KEY_TOKEN).apply()
            else prefs.edit().putString(KEY_TOKEN, token).apply()
        }
    }

    val controller = StudioController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = GsProtocol.bridgeUrl(port),
                    appId = GsProtocol.APP_ID,
                    role = GsProtocol.ROLE_TRAINER,
                    clientName = "Gesture Studio (${android.os.Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        },
        glassFactory = { null },  // 接続はユーザーが明示的に選ぶ
    )

    val uiState = controller.uiState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = controller.uiState.value,
    )

    fun connectGlassSim() {
        val sim = SimGlassTransport(viewModelScope, clock)
        sim.connect(delayMs = 0)
        controller.connectGlass(sim)
    }

    fun connectGlassSdk(activity: android.app.Activity) {
        val transport = SdkGlassTransport(activity)
        controller.connectGlass(transport)
    }

    fun addBinding(b: MappingBinding) = controller.addBinding(b)
    fun removeBinding(id: String) = controller.removeBinding(id)

    override fun onCleared() {
        controller.disconnectGlass()
        controller.disconnect()
    }

    companion object {
        private const val KEY_TOKEN = "bridge_token"
    }
}

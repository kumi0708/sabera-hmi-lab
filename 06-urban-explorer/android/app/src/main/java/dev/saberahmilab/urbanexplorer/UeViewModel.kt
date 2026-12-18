package dev.saberahmilab.urbanexplorer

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
import dev.saberahmilab.urbanexplorer.control.UeController
import dev.saberahmilab.urbanexplorer.domain.PoiCategory
import dev.saberahmilab.urbanexplorer.domain.PoiItem
import dev.saberahmilab.urbanexplorer.domain.PoiSelection
import dev.saberahmilab.urbanexplorer.domain.UeEngine
import dev.saberahmilab.urbanexplorer.domain.UeProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class UeViewModel : ViewModel() {
    private val engine = UeEngine()
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }
    private val tokenStore = object : TokenStore {
        private var token: String? = null
        override fun load() = token
        override fun save(t: String?) { token = t }
    }

    val controller = UeController(
        engine = engine,
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                config = BridgeConfig(
                    url = UeProtocol.bridgeUrl(port),
                    appId = UeProtocol.APP_ID,
                    role = "explorer",
                    clientName = "Urban Explorer (${Build.MODEL})",
                ),
                tokenStore = tokenStore,
                scope = viewModelScope,
                clock = clock,
                wsFactory = OkHttpWsFactory(),
            )
        }
    )

    private val _activeCategories = MutableStateFlow(PoiCategory.entries.toSet())
    val activeCategories: StateFlow<Set<PoiCategory>> = _activeCategories.asStateFlow()

    val bridgeState: StateFlow<BridgeState> = controller.bridgeState
    val selected: StateFlow<PoiSelection?> = bridgeState.map { engine.selected }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.selected)
    val pois: StateFlow<List<PoiItem>> = bridgeState.map { engine.pois }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.pois)

    fun connectBridge(port: Int = UeProtocol.DEFAULT_PORT, pairingCode: String? = null) = controller.connectBridge(port, pairingCode)
    fun disconnectBridge() = controller.disconnectBridge()
    fun connectGlassSdk(activity: Activity) {
        val sdk = SdkGlassTransport(activity)
        controller.connectGlass(sdk)
    }
    fun toggleCategory(cat: PoiCategory) {
        val current = _activeCategories.value
        val next = if (cat in current) current - cat else current + cat
        _activeCategories.value = next
        engine.setCategories(next)
    }
    fun loadDemo() = engine.loadDemo()

    override fun onCleared() {
        super.onCleared()
        controller.shutdown()
    }
}

package dev.saberahmilab.projectiondirector

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.SdkGlassTransport
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.core.metrics.LogEntry
import dev.saberahmilab.projectiondirector.control.DirectorController
import dev.saberahmilab.projectiondirector.control.PcLink
import dev.saberahmilab.projectiondirector.domain.HeadNudgeConfig
import dev.saberahmilab.projectiondirector.domain.PdProtocol
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** グラスの経路。利用者が明示的に選ぶ（MASTER_SPEC 5.1: モック切替は明示的に行う）。 */
enum class GlassMode(val ja: String) { NONE("使わない"), SIM("シミュレーター"), LIVE("実機（SABERA）") }

/**
 * 画面とアプリの寿命をつなぐ。ロジックは DirectorController（Android 非依存）にあり、ここは配線と保存だけを持つ。
 */
class ProjectionDirectorViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("projection_director", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    /** PC が発行したセッショントークン（ペアリングをやり直さずに再接続するため）。アプリ専用領域に保存する。 */
    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            prefs.edit { if (token == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, token) }
        }
    }

    val controller = DirectorController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = PdProtocol.bridgeUrl(port),
                    appId = PdProtocol.APP_ID,
                    role = PdProtocol.ROLE_DIRECTOR,
                    clientName = "Projection Director (${android.os.Build.MODEL})",
                ),
                tokenStore, viewModelScope, clock, OkHttpWsFactory(),
            )
        },
        // 頭の向きの符号は実機で未確認のため、反転設定を保存して使う
        headConfig = HeadNudgeConfig(
            invertX = prefs.getBoolean(KEY_INVERT_X, false),
            invertY = prefs.getBoolean(KEY_INVERT_Y, false),
        ),
    )

    val sim = SimGlassTransport(viewModelScope, clock)

    /** 実機の経路は「実機」を選んだときに初めて作る（SDK をシミュレーター利用時に触らない）。 */
    private var sdkTransport: SdkGlassTransport? = null
    val sdk: SdkGlassTransport? get() = sdkTransport

    private val _glassMode = MutableStateFlow(GlassMode.NONE)
    val glassMode: StateFlow<GlassMode> = _glassMode.asStateFlow()

    private val _port = MutableStateFlow(prefs.getInt(KEY_PORT, PdProtocol.DEFAULT_PORT))
    val port: StateFlow<Int> = _port.asStateFlow()

    val hasSavedPairing: Boolean get() = tokenStore.load() != null

    /** PC と接続して調整している間は画面を消さない（バックグラウンドでの通信維持は未実装のため）。 */
    val keepScreenOn: StateFlow<Boolean> = controller.ui
        .map { it.pcLink == PcLink.READY }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())

    /** 新しい順。 */
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    private var pcRequested = false

    init {
        // 通信スレッドからも呼ばれるので原子的に更新する
        controller.log.addListener { e -> _log.update { (listOf(e) + it).take(LOG_SHOWN) } }
        controller.start()
        controller.log.log(LogCategory.APP, "起動")
    }

    // ---- PC ----

    fun connectPc(port: Int, pairingCode: String?) {
        _port.value = port
        prefs.edit { putInt(KEY_PORT, port) }
        pcRequested = true
        controller.connectPc(port, pairingCode?.filter(Char::isDigit)?.takeIf { it.isNotEmpty() })
    }

    fun disconnectPc() {
        pcRequested = false
        controller.disconnectPc()
    }

    fun forgetPairing() {
        pcRequested = false
        controller.forgetPairing()
    }

    /** 頭の向きの左右・上下を反転する（実機で向きを確かめてから設定する）。 */
    fun setHeadInvert(x: Boolean, y: Boolean) {
        prefs.edit {
            putBoolean(KEY_INVERT_X, x)
            putBoolean(KEY_INVERT_Y, y)
        }
        controller.setHeadConfig(controller.headConfig.value.copy(invertX = x, invertY = y))
    }

    // ---- グラス ----

    fun selectGlassMode(mode: GlassMode) {
        if (mode == _glassMode.value) return
        if (_glassMode.value == GlassMode.SIM) sim.disconnect()
        _glassMode.value = mode
        val transport: GlassTransport? = when (mode) {
            GlassMode.NONE -> null
            GlassMode.SIM -> sim
            GlassMode.LIVE -> sdkTransport ?: SdkGlassTransport(getApplication()).also { sdkTransport = it }
        }
        controller.log.log(LogCategory.LINK, "グラス経路: ${mode.ja}")
        controller.attachGlass(transport)
    }

    /** OS のデバイス選択画面からグラスを登録する（Activity が必要）。 */
    fun selectLiveDevice(activity: Activity) {
        val t = sdkTransport ?: return
        viewModelScope.launch {
            val ok = t.selectDevice(activity)
            controller.log.log(LogCategory.LINK, if (ok) "グラスを選択" else "グラスの選択がキャンセルされました")
        }
    }

    fun connectLastLiveDevice() = sdkTransport?.connectLast()

    fun pauseLiveForOtherApp() {
        val t = sdkTransport ?: return
        viewModelScope.launch { t.pauseForOtherApp() }
    }

    fun resumeLive() {
        val t = sdkTransport ?: return
        viewModelScope.launch { t.resumeFromPause() }
    }

    fun refreshLiveEnvironment() = sdkTransport?.refreshEnvironment()

    // ---- アプリの寿命 ----

    /**
     * 背景に移った。PC との接続は切らないが、頭の調整は止める（画面を見ていない間に動かさない）。
     */
    fun onBackground() {
        if (controller.ui.value.headArmed) controller.toggleHeadArmed()
    }

    /** 前面に戻ったとき、接続が切れていれば保存済みトークンで再接続する。操作は再送しない。 */
    fun onForeground() {
        val bs = controller.bridge.value?.state?.value
        if (pcRequested && hasSavedPairing && (bs == null || bs is BridgeState.Idle)) {
            controller.log.log(LogCategory.BRIDGE, "前面復帰で再接続")
            controller.connectPc(_port.value, null)
        }
        sdkTransport?.refreshEnvironment()
    }

    override fun onCleared() {
        controller.shutdown()
    }

    private companion object {
        const val KEY_TOKEN = "bridge_token"
        const val KEY_PORT = "bridge_port"
        const val LOG_SHOWN = 300
        const val KEY_INVERT_X = "head_invert_x"
        const val KEY_INVERT_Y = "head_invert_y"
    }
}

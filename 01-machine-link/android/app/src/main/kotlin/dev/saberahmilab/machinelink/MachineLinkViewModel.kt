package dev.saberahmilab.machinelink

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.TokenStore
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.SdkGlassTransport
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.core.metrics.LogEntry
import dev.saberahmilab.machinelink.control.MachineController
import dev.saberahmilab.machinelink.domain.MachineProtocol
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** グラスの経路。利用者が明示的に選ぶ（MASTER_SPEC 5.1: モック切替は明示的に行う）。 */
enum class GlassMode(val ja: String) { NONE("使わない"), SIM("シミュレーター"), LIVE("実機（SABERA）") }

/**
 * 画面とアプリの寿命をつなぐ。ロジックは MachineController（Android 非依存）にあり、ここは配線と保存だけを持つ。
 */
class MachineLinkViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("machine_link", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    /** PC が発行したセッショントークン（ペアリングをやり直さずに再接続するため）。アプリ専用領域に保存する。 */
    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            prefs.edit().apply { if (token == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, token) }.apply()
        }
    }

    val controller = MachineController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = MachineProtocol.bridgeUrl(port),
                    appId = MachineProtocol.APP_ID,
                    role = MachineProtocol.ROLE_OPERATOR,
                    clientName = "Machine Link (${android.os.Build.MODEL})",
                ),
                tokenStore, viewModelScope, clock, OkHttpWsFactory(),
            )
        },
    )

    val sim = SimGlassTransport(viewModelScope, clock)

    /** 実機の経路は「実機」を選んだときに初めて作る（SDK をシミュレーター利用時に触らない）。 */
    private var sdkTransport: SdkGlassTransport? = null
    val sdk: SdkGlassTransport? get() = sdkTransport

    private val _glassMode = MutableStateFlow(GlassMode.NONE)
    val glassMode: StateFlow<GlassMode> = _glassMode.asStateFlow()

    private val _port = MutableStateFlow(prefs.getInt(KEY_PORT, MachineProtocol.DEFAULT_PORT))
    val port: StateFlow<Int> = _port.asStateFlow()

    val hasSavedPairing: Boolean get() = tokenStore.load() != null

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())

    /** 新しい順。 */
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    /** バックグラウンドへ移る前に PC と接続していたか（戻ったときに保存済みトークンで再接続する）。 */
    private var reconnectOnForeground = false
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
        prefs.edit().putInt(KEY_PORT, port).apply()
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
        controller.releaseControl("グラスを他のアプリに譲る")
        viewModelScope.launch { t.pauseForOtherApp() }
    }

    fun resumeLive() {
        val t = sdkTransport ?: return
        viewModelScope.launch { t.resumeFromPause() }
    }

    fun refreshLiveEnvironment() = sdkTransport?.refreshEnvironment()

    // ---- アプリの寿命 ----

    /**
     * 画面消灯・バックグラウンド（SPEC 6章: 端末画面消灯で制御解除）。
     * 稼働中・アーム中の設備に停止を送り、PC から切り離す（PC 側のウォッチドッグも独立に止める）。
     */
    fun onBackground() {
        reconnectOnForeground = pcRequested && hasSavedPairing
        if (pcRequested) controller.disconnectPc("アプリが背景に移った（画面消灯を含む）")
    }

    /** 前面に戻ったら保存済みトークンで再接続する。命令は再送しない。 */
    fun onForeground() {
        if (reconnectOnForeground) {
            reconnectOnForeground = false
            controller.connectPc(_port.value, null)
        }
        sdkTransport?.refreshEnvironment()
    }

    override fun onCleared() {
        controller.shutdown("アプリの終了")
        super.onCleared()
    }

    private companion object {
        const val KEY_TOKEN = "bridge_token"
        const val KEY_PORT = "bridge_port"
        const val LOG_SHOWN = 300
    }
}

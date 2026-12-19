package dev.saberahmilab.hiddenworld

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
import dev.saberahmilab.hiddenworld.control.DecoderController
import dev.saberahmilab.hiddenworld.domain.HiddenProtocol
import dev.saberahmilab.hiddenworld.domain.PcLink
import dev.saberahmilab.hiddenworld.domain.Phase
import dev.saberahmilab.simulator.SimGlassTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import dev.saberahmilab.hiddenworld.domain.LocalMission
import dev.saberahmilab.hiddenworld.domain.LocalMission.Course

/** グラスの経路。利用者が明示的に選ぶ（MASTER_SPEC 5.1: モック切替は明示的に行う）。 */
enum class GlassMode(val ja: String) { NONE("使わない"), SIM("シミュレーター"), LIVE("実機（SABERA）") }

/**
 * 画面とアプリの寿命をつなぐ。ロジックは DecoderController（Android 非依存）にあり、ここは配線と保存だけを持つ。
 */
class HiddenWorldViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("hidden_world", Context.MODE_PRIVATE)
    private val clock: () -> Long = { SystemClock.elapsedRealtime() }

    /** PC が発行したセッショントークン（ペアリングをやり直さずに再接続するため）。アプリ専用領域に保存する。 */
    private val tokenStore = object : TokenStore {
        override fun load(): String? = prefs.getString(KEY_TOKEN, null)
        override fun save(token: String?) {
            prefs.edit { if (token == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, token) }
        }
    }

    val controller = DecoderController(
        scope = viewModelScope,
        clock = clock,
        bridgeFactory = { port ->
            BridgeClient(
                BridgeConfig(
                    url = HiddenProtocol.bridgeUrl(port),
                    appId = HiddenProtocol.APP_ID,
                    role = HiddenProtocol.ROLE_DECODER,
                    clientName = "Hidden World Decoder (${android.os.Build.MODEL})",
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

    private val _port = MutableStateFlow(prefs.getInt(KEY_PORT, HiddenProtocol.DEFAULT_PORT))
    val port: StateFlow<Int> = _port.asStateFlow()

    val hasSavedPairing: Boolean get() = tokenStore.load() != null

    /**
     * スマホに秘密（HUD プレビュー）を出すか。既定は隠す。
     * 横から Operator に見られないよう、アプリが背景に移ったら必ず隠す。
     */
    private val _showSecretPreview = MutableStateFlow(false)
    val showSecretPreview: StateFlow<Boolean> = _showSecretPreview.asStateFlow()

    data class LocalState(
        val panel: LocalMission.Panel? = null, val remaining: Long = 0,
        val size: Int = 0, val paused: Boolean = false,
        val course: Course = Course.TOUCH,
    )
    private val _local = MutableStateFlow<LocalState?>(null)
    val local = _local.asStateFlow()
    private var mission: LocalMission? = null
    private var lastTick: Long? = null
    private var timer: kotlinx.coroutines.Job? = null

    val keepScreenOn: StateFlow<Boolean> = combine(controller.state, local) { state, game ->
        if (game != null) game.panel?.finished == false
        else state.pcLink == PcLink.READY && state.pub?.phase.let { p -> p != null && p != Phase.LOBBY && p != Phase.RESULT }
    }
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

    fun switchMode(standalone: Boolean) {
        if (standalone == (_local.value != null)) return
        _showSecretPreview.value = false
        if (standalone) {
            pcRequested = false
            selectGlassMode(GlassMode.LIVE)
            localLobby()
        } else {
            timer?.cancel()
            mission = null
            lastTick = null
            _local.value = null
            controller.showLocalHud(null)
        }
    }

    fun localLobby() {
        timer?.cancel()
        mission = null
        lastTick = null
        _local.value = LocalState()
        controller.showLocalHud(LocalMission.compactHud(listOf(
            "HIDDEN WORLD", "解析担当", "スマホで開始", "ここにヒントを表示",
        )))
    }

    private fun ready() = _glassMode.value == GlassMode.LIVE && sdkTransport?.link?.value?.canSend == true

    fun startLocal(minutes: Int, course: Course) {
        if (_local.value == null || mission != null || !ready()) return
        mission = LocalMission(minutes, course = course)
        lastTick = if (course == Course.TOUCH) clock() else null
        timer = viewModelScope.launch {
            while (mission?.panel?.finished == false) {
                updateLocal()
                delay(150)
            }
        }
    }

    fun resumeLocal() {
        if (!ready() || mission?.panel?.finished != false || lastTick != null) return
        lastTick = clock()
        updateLocal()
    }

    fun pauseLocal() = updateLocal(pause = true)

    fun updateLocal(input: Int? = null, pause: Boolean = false, source: Course = Course.TOUCH) {
        val game = mission ?: return
        val now = clock()
        lastTick?.let { last ->
            game.elapse(now - last)
            lastTick = if (pause || !ready()) null else now
            if (lastTick != null && input != null) game.enter(input, source)
        }
        val paused = lastTick == null && !game.panel.finished
        val next = LocalState(game.panel, (game.remaining + 999) / 1000 * 1000, game.size, paused, game.course)
        if (_local.value != next) {
            _local.value = next
            controller.showLocalHud(game.hud(paused))
        }
    }

    // ---- PC ----

    fun connectPc(port: Int, pairingCode: String?) {
        if (_local.value != null) return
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

    fun setSecretPreview(show: Boolean) {
        _showSecretPreview.value = show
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
     * 背景に移った。グラスを着けたままスマホをしまう使い方を想定し、PC との接続は切らない
     * （OS が通信を止めた場合は PC がゲームを一時停止し、前面に戻ったときに再接続する）。秘密のプレビューは隠す。
     */
    fun onBackground() {
        pauseLocal()
        _showSecretPreview.value = false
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
    }
}

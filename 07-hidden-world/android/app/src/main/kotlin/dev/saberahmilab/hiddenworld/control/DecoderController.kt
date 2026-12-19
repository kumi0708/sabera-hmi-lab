package dev.saberahmilab.hiddenworld.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.CommandResultPayload
import dev.saberahmilab.comm.CommandTracker
import dev.saberahmilab.comm.SendResult
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.hud.HudSchedulerConfig
import dev.saberahmilab.core.input.GestureFilter
import dev.saberahmilab.core.metrics.EventLog
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.hiddenworld.domain.DecoderAction
import dev.saberahmilab.hiddenworld.domain.DecoderEvent
import dev.saberahmilab.hiddenworld.domain.DecoderReducer
import dev.saberahmilab.hiddenworld.domain.DecoderState
import dev.saberahmilab.hiddenworld.domain.DecoderViews
import dev.saberahmilab.hiddenworld.domain.GlassControls
import dev.saberahmilab.hiddenworld.domain.GlassIntent
import dev.saberahmilab.hiddenworld.domain.HiddenCodec
import dev.saberahmilab.hiddenworld.domain.HiddenHud
import dev.saberahmilab.hiddenworld.domain.HiddenProtocol
import dev.saberahmilab.hiddenworld.domain.PcLink
import dev.saberahmilab.hiddenworld.domain.PendingAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Decoder 端末の中心。PC（BridgeClient）・グラス（GlassTransport + HudScheduler）・reducer をつなぐ。
 * Android に依存しない（時刻・スコープ・接続を注入する）ので、JVM のテストで PC サーバーと結合できる。
 *
 * 方針:
 * - PC が唯一の権威。ページ・残り時間・ヒントは PC から届いた状態だけで表示し、端末で先回りして書き換えない。
 * - 秘密は PC へ送り返さない（Machine Link のような HUD ミラーは送らない。観客向け PC 画面に秘密を出さないため）。
 * - 操作は再送しない（切断時は結果不明として捨てる）。
 */
class DecoderController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    /** 接続先ポートから BridgeClient を作る（テストでは偽の WebSocket や実サーバーを使う）。 */
    private val bridgeFactory: (port: Int) -> BridgeClient,
    val log: EventLog = EventLog(clock = clock),
    private val hudConfig: HudSchedulerConfig = HudSchedulerConfig(),
    private val tickMs: Long = 200,
) {
    private val _state = MutableStateFlow(DecoderState())
    val state: StateFlow<DecoderState> = _state.asStateFlow()

    val tracker = CommandTracker(clock, timeoutMs = DecoderReducer.RESULT_TIMEOUT_MS)

    private val _bridge = MutableStateFlow<BridgeClient?>(null)
    val bridge: StateFlow<BridgeClient?> = _bridge.asStateFlow()
    private var bridgeJob: Job? = null

    private val _glass = MutableStateFlow<GlassTransport?>(null)
    val glass: StateFlow<GlassTransport?> = _glass.asStateFlow()
    private var hud: HudScheduler? = null
    private val _hudScheduler = MutableStateFlow<HudScheduler?>(null)
    val hudScheduler: StateFlow<HudScheduler?> = _hudScheduler.asStateFlow()
    private var glassJob: Job? = null

    /** 最後に組み立てた HUD（スマホのプレビューにも使う）。 */
    private val _hudScene = MutableStateFlow(HiddenHud.compose(null, null))
    val hudScene: StateFlow<HudScene> = _hudScene.asStateFlow()

    private var tickJob: Job? = null

    fun start() {
        if (tickJob != null) return
        tickJob = scope.launch {
            while (isActive) {
                delay(tickMs)
                tracker.expire()
                dispatch(DecoderEvent.Tick(clock()))
            }
        }
    }

    // ---- PC ----

    /** PC に接続する。トークンが保存されていれば pairingCode は不要。 */
    fun connectPc(port: Int, pairingCode: String?) {
        val current = _bridge.value
        if (current != null && current.state.value !is BridgeState.Idle && current.state.value !is BridgeState.NeedsPairing) {
            current.stop()
        }
        val client = bridgeFactory(port)
        bridgeJob?.cancel()
        _bridge.value = client
        client.onSessionEnded = { sid ->
            tracker.sessionEnded(sid)
            dispatch(DecoderEvent.SessionEnded(clock()))
            log.log(LogCategory.BRIDGE, "セッション終了。結果待ちの操作は再送しない", mapOf("sessionId" to sid))
        }
        // 購読を start() より前に始める（messages は replay しないため、最初の状態と秘密を取りこぼさない）
        bridgeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.state.collect { st ->
                    val link = st.toPcLink()
                    if (link != _state.value.pcLink) log.log(LogCategory.BRIDGE, "PC: ${link.ja}", mapOf("state" to st.javaClass.simpleName))
                    dispatch(DecoderEvent.PcLinkChanged(link, clock()))
                }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.messages.collect { env ->
                    when (env.type) {
                        HiddenProtocol.T_PUBLIC -> {
                            val pub = HiddenCodec.parsePublic(env.payload)
                            if (pub == null) log.log(LogCategory.ERROR, "game.public の形式が不正なため捨てました") else dispatch(DecoderEvent.Public(pub, clock()))
                        }
                        HiddenProtocol.T_SECRET -> {
                            val sec = HiddenCodec.parseSecret(env.payload)
                            if (sec == null) {
                                log.log(LogCategory.ERROR, "game.secret の形式が不正なため捨てました")
                            } else {
                                // 秘密の中身はログに書かない（ログ画面を他人に見られても漏れないように）
                                log.log(LogCategory.BRIDGE, "秘密を受信")
                                dispatch(DecoderEvent.Secret(sec, clock()))
                            }
                        }
                        HiddenProtocol.T_RESULT -> {
                            val r = HiddenCodec.parseResult(env.payload) ?: return@collect
                            tracker.resolve(CommandResultPayload(r.commandId, r.accepted, r.reasonCode, r.revision))
                            log.log(LogCategory.COMMAND, if (r.accepted) "受理" else "拒否", mapOf("commandId" to r.commandId, "reason" to (r.reasonCode ?: "")))
                            dispatch(DecoderEvent.Result(r, clock()))
                        }
                    }
                }
            }
        }
        client.start(pairingCode)
    }

    fun disconnectPc() {
        _bridge.value?.stop()
        dispatch(DecoderEvent.PcLinkChanged(PcLink.OFFLINE, clock()))
    }

    fun forgetPairing() {
        _bridge.value?.forgetPairing()
    }

    // ---- 操作 ----

    fun nextPage() = turnPage(1)

    fun previousPage() = turnPage(-1)

    private fun turnPage(delta: Int) {
        val s = _state.value
        val page = DecoderViews.nextPage(s, delta)
        if (page == null || !DecoderViews.canAct(s)) return notSent(DecoderAction.PAGE)
        send(DecoderAction.PAGE, page, page)
    }

    /** 合図。target は区画名や記号など（空文字は合図のみ）。 */
    fun mark(target: String = "") {
        if (!DecoderViews.canAct(_state.value)) return notSent(DecoderAction.MARK)
        send(DecoderAction.MARK, target.trim().take(HiddenProtocol.MARK_TARGET_MAX), null)
    }

    /** ヒント（スコアが減る）。呼び出し側（スマホ画面）で明示確認を済ませてから呼ぶ。 */
    fun useHint() {
        if (!DecoderViews.canAct(_state.value)) return notSent(DecoderAction.HINT)
        send(DecoderAction.HINT, null, null)
    }

    private fun send(action: DecoderAction, target: Any?, page: Int?) {
        val puzzleId = _state.value.pub?.puzzleId ?: return notSent(action)
        val cid = tracker.newCommandId()
        val r = _bridge.value?.send(HiddenProtocol.T_ACTION, HiddenCodec.actionPayload(cid, puzzleId, action, target)) ?: SendResult.NotReady
        when (r) {
            is SendResult.Sent -> {
                tracker.sent(cid, action.wire, r.envelope.sessionId)
                dispatch(DecoderEvent.Sent(PendingAction(cid, action, puzzleId, page, clock())))
                log.log(LogCategory.COMMAND, "要求 ${action.ja}", mapOf("commandId" to cid) + (page?.let { mapOf("page" to (it + 1).toString()) } ?: emptyMap()))
            }
            SendResult.NotReady -> {
                tracker.notSent(cid, action.wire)
                notSent(action)
            }
        }
    }

    private fun notSent(action: DecoderAction) {
        log.log(LogCategory.COMMAND, "未送信 ${action.ja}（PC 未接続または問題の表示中でない）")
        dispatch(DecoderEvent.NotSent(action, clock()))
    }

    // ---- グラス ----

    /** グラス経路（SIM / LIVE）を付け替える。利用者が明示的に選んだときだけ呼ぶ。古い経路の HUD は閉じる。 */
    fun attachGlass(transport: GlassTransport?) {
        val previous = _glass.value
        if (previous === transport) return
        if (previous != null) {
            glassJob?.cancel()
            hud?.shutdown()
        }
        hud = null
        _hudScheduler.value = null
        _glass.value = transport
        if (transport == null) return
        val scheduler = HudScheduler(transport, scope, clock, hudConfig, log)
        hud = scheduler
        _hudScheduler.value = scheduler
        scheduler.start()
        val filter = GestureFilter()
        glassJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                transport.gestures.collect { g ->
                    filter.accept(g).forEach { onGlassIntent(GlassControls.intentFor(it.kind), it.source.name) }
                }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                transport.link.distinctUntilChangedBy { it.canSend }.drop(1).collect { link ->
                    log.log(LogCategory.LINK, if (link.canSend) "グラス接続" else "グラス切断: ${link.issue.messageJa}")
                }
            }
        }
        // 新しい経路には今の HUD を最初から送る
        scheduler.submit(_hudScene.value)
    }

    fun onGlassIntent(intent: GlassIntent, source: String) {
        if (localHud != null) return
        log.log(LogCategory.INPUT, "グラス入力 $intent", mapOf("source" to source))
        when (intent) {
            GlassIntent.NEXT_PAGE -> nextPage()
            GlassIntent.PREVIOUS_PAGE -> previousPage()
            GlassIntent.PING -> mark("")
        }
    }

    /** アプリを閉じるとき。グラスの表示を閉じ、PC から切り離す（PC はゲームを一時停止する）。 */
    fun shutdown() {
        hud?.shutdown()
        _bridge.value?.stop()
        tickJob?.cancel()
        tickJob = null
    }

    // ---- 状態更新と HUD ----

    @Synchronized
    private fun dispatch(e: DecoderEvent) {
        val before = _state.value
        val after = DecoderReducer.reduce(before, e)
        if (after != before) _state.value = after
        refreshHud()
    }

    private var localHud: HudScene? = null

    @Synchronized
    fun showLocalHud(scene: HudScene?) {
        if (scene != null && localHud == null) {
            bridgeJob?.cancel()
            _bridge.value?.stop()
            _bridge.value = null
            _state.value = DecoderState()
        }
        localHud = scene
        refreshHud()
    }

    private fun refreshHud() {
        val s = _state.value
        val scene = localHud ?: HiddenHud.compose(DecoderViews.hudPublic(s), s.secret)
        if (scene != _hudScene.value) {
            _hudScene.value = scene
            hud?.submit(scene)
        }
    }
}

fun BridgeState.toPcLink(): PcLink = when (this) {
    BridgeState.Idle -> PcLink.OFFLINE
    is BridgeState.Connecting, BridgeState.Authenticating, is BridgeState.Reconnecting -> PcLink.CONNECTING
    is BridgeState.NeedsPairing -> PcLink.NEEDS_PAIRING
    is BridgeState.Ready -> PcLink.READY
    is BridgeState.Stale -> PcLink.STALE
}

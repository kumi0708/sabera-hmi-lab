package dev.saberahmilab.machinelink.control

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
import dev.saberahmilab.machinelink.domain.Action
import dev.saberahmilab.machinelink.domain.EquipmentId
import dev.saberahmilab.machinelink.domain.GlassControls
import dev.saberahmilab.machinelink.domain.GlassIntent
import dev.saberahmilab.machinelink.domain.MachineCodec
import dev.saberahmilab.machinelink.domain.MachineHud
import dev.saberahmilab.machinelink.domain.MachineProtocol
import dev.saberahmilab.machinelink.domain.OperatorEvent
import dev.saberahmilab.machinelink.domain.OperatorReducer
import dev.saberahmilab.machinelink.domain.OperatorState
import dev.saberahmilab.machinelink.domain.OperatorViews
import dev.saberahmilab.machinelink.domain.PcLink
import dev.saberahmilab.machinelink.domain.PendingCommand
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
 * 操作端末の中心。PC（BridgeClient）・グラス（GlassTransport + HudScheduler）・reducer をつなぐ。
 * Android に依存しない（時刻・スコープ・接続を注入する）ので、JVM のテストで PC サーバーと結合できる。
 *
 * 安全方針（SPEC 4章）:
 * - PC が唯一の権威。端末は状態を推測で書き換えず、要求と結果を分けて表示する。
 * - 命令は再送しない（切断時は結果不明として捨てる）。
 * - 停止は常に送れる。グラス切断・画面消灯・終了・グラス経路の切替では稼働中/アーム中の設備に停止を送る。
 * - 開始はスマホの明示確認からのみ。グラスの入力は選択と停止だけ。
 */
class MachineController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    /** 接続先ポートから BridgeClient を作る（テストでは偽の WebSocket や実サーバーを使う）。 */
    private val bridgeFactory: (port: Int) -> BridgeClient,
    val log: EventLog = EventLog(clock = clock),
    private val hudConfig: HudSchedulerConfig = HudSchedulerConfig(),
    /** HUD ミラーを PC に送る最小間隔。 */
    private val mirrorIntervalMs: Long = 250,
    /** 状態の再評価間隔（アーム残り秒・期限切れ・古さの表示）。 */
    private val tickMs: Long = 200,
) {
    private val _state = MutableStateFlow(OperatorState())
    val state: StateFlow<OperatorState> = _state.asStateFlow()

    val tracker = CommandTracker(clock, timeoutMs = OperatorReducer.RESULT_TIMEOUT_MS)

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
    private val _hudScene = MutableStateFlow(HudScene.Empty)
    val hudScene: StateFlow<HudScene> = _hudScene.asStateFlow()
    private var lastMirrorAt = Long.MIN_VALUE / 2
    private var mirroredScene: HudScene? = null

    private var tickJob: Job? = null

    fun start() {
        if (tickJob != null) return
        tickJob = scope.launch {
            while (isActive) {
                delay(tickMs)
                tracker.expire()
                dispatch(OperatorEvent.Tick(clock()))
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
            dispatch(OperatorEvent.SessionEnded(clock()))
            log.log(LogCategory.BRIDGE, "セッション終了。結果待ちの命令は再送しない", mapOf("sessionId" to sid))
        }
        // 購読を start() より前に確実に始める（messages は replay しないため、最初の状態を取りこぼさない）
        bridgeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.state.collect { st ->
                    val link = st.toPcLink()
                    if (link == PcLink.READY) mirroredScene = null // 新しいセッションでは監視画面へ送り直す
                    if (link != _state.value.pcLink) log.log(LogCategory.BRIDGE, "PC: ${link.ja}", mapOf("state" to st.javaClass.simpleName))
                    dispatch(OperatorEvent.PcLinkChanged(link, clock()))
                }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.messages.collect { env ->
                    when (env.type) {
                        MachineProtocol.T_STATE -> {
                            val snap = MachineCodec.parseState(env.payload)
                            if (snap == null) {
                                log.log(LogCategory.ERROR, "machine.state の形式が不正なため捨てました")
                            } else {
                                dispatch(OperatorEvent.Snapshot(snap, clock()))
                            }
                        }
                        MachineProtocol.T_RESULT -> {
                            val r = MachineCodec.parseResult(env.payload) ?: return@collect
                            tracker.resolve(CommandResultPayload(r.commandId, r.accepted, r.reasonCode, r.appliedRevision))
                            log.log(
                                LogCategory.COMMAND, if (r.accepted) "受理" else "拒否",
                                mapOf("commandId" to r.commandId, "action" to (r.action?.wire ?: "?"), "reason" to (r.reasonCode ?: "")),
                            )
                            dispatch(OperatorEvent.Result(r, clock()))
                        }
                    }
                }
            }
        }
        client.start(pairingCode)
    }

    /** PC から切り離す。稼働中・アーム中の設備には先に停止を送る。 */
    fun disconnectPc(reason: String = "利用者の切断") {
        releaseControl(reason)
        _bridge.value?.stop()
        dispatch(OperatorEvent.PcLinkChanged(PcLink.OFFLINE, clock()))
    }

    fun forgetPairing() {
        releaseControl("ペアリングの解除")
        _bridge.value?.forgetPairing()
    }

    // ---- 命令 ----

    fun arm(id: EquipmentId) {
        val rev = currentRevision(id) ?: return notSent(id, Action.ARM)
        val cid = tracker.newCommandId()
        send(MachineProtocol.T_ARM, MachineCodec.armPayload(cid, id, rev), cid, id, Action.ARM, null)
    }

    /** 開始。呼び出し側（スマホ画面）で明示確認を済ませてから呼ぶ。 */
    fun start(id: EquipmentId) = command(id, Action.START, withRevision = true)

    fun stop(id: EquipmentId) = command(id, Action.STOP, withRevision = false)

    fun reset(id: EquipmentId) = command(id, Action.RESET, withRevision = true)

    fun setSpeed(id: EquipmentId, pct: Int) {
        require(pct in MachineProtocol.SPEED_PRESETS) { "速度はプリセットのみ: $pct" }
        command(id, Action.SET_SPEED, withRevision = true, speedPct = pct)
    }

    fun stopAll() = EquipmentId.entries.forEach { stop(it) }

    fun select(id: EquipmentId) = dispatch(OperatorEvent.Select(id))

    /**
     * 制御を手放す（SPEC: BLE 切断・画面消灯でアーム解除・停止要求）。
     * 送れなかった場合も PC の独立ウォッチドッグ（500ms）が停止させる。
     */
    fun releaseControl(reason: String) {
        val targets = OperatorViews.stopTargets(_state.value, clock())
        if (targets.isEmpty()) return
        log.log(LogCategory.COMMAND, "制御を解除: $reason", mapOf("targets" to targets.joinToString { it.wire }))
        targets.forEach { stop(it) }
    }

    private fun command(id: EquipmentId, action: Action, withRevision: Boolean, speedPct: Int? = null) {
        val rev = if (withRevision) currentRevision(id) ?: return notSent(id, action) else null
        val cid = tracker.newCommandId()
        send(MachineProtocol.T_COMMAND, MachineCodec.commandPayload(cid, id, action, rev, speedPct), cid, id, action, speedPct)
    }

    private fun send(type: String, payload: kotlinx.serialization.json.JsonObject, cid: String, id: EquipmentId, action: Action, speedPct: Int?) {
        val client = _bridge.value
        val r = client?.send(type, payload) ?: SendResult.NotReady
        when (r) {
            is SendResult.Sent -> {
                tracker.sent(cid, action.wire, r.envelope.sessionId)
                dispatch(OperatorEvent.Sent(PendingCommand(cid, id, action, speedPct, clock())))
                log.log(LogCategory.COMMAND, "要求 ${action.ja}", mapOf("commandId" to cid, "equipment" to id.wire))
            }
            SendResult.NotReady -> {
                tracker.notSent(cid, action.wire)
                notSent(id, action)
            }
        }
    }

    private fun notSent(id: EquipmentId, action: Action) {
        log.log(LogCategory.COMMAND, "未送信 ${action.ja}（PC 未接続または状態未受信）", mapOf("equipment" to id.wire))
        dispatch(OperatorEvent.NotSent(id, action, clock()))
    }

    private fun currentRevision(id: EquipmentId): Long? = _state.value.snapshot?.get(id)?.revision

    // ---- グラス ----

    /**
     * グラス経路（SIM / LIVE）を付け替える。利用者が明示的に選んだときだけ呼ぶ。
     * 付け替えでは制御を解除し、古い経路の HUD を閉じる。
     */
    fun attachGlass(transport: GlassTransport?) {
        val previous = _glass.value
        if (previous === transport) return
        if (previous != null) {
            releaseControl("グラス経路の切替")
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
                // 接続していた状態から外れたら制御を解除する（最初の値は見ない）
                transport.link.distinctUntilChangedBy { it.canSend }.drop(1).collect { link ->
                    if (!link.canSend) {
                        log.log(LogCategory.LINK, "グラス切断: ${link.issue.messageJa}")
                        releaseControl("グラス切断")
                    } else {
                        log.log(LogCategory.LINK, "グラス接続")
                    }
                }
            }
        }
        refreshHud()
    }

    fun onGlassIntent(intent: GlassIntent, source: String) {
        log.log(LogCategory.INPUT, "グラス入力 $intent", mapOf("source" to source))
        when (intent) {
            GlassIntent.SELECT_NEXT -> dispatch(OperatorEvent.SelectStep(1))
            GlassIntent.SELECT_PREVIOUS -> dispatch(OperatorEvent.SelectStep(-1))
            GlassIntent.STOP_SELECTED -> stop(_state.value.selected)
        }
    }

    /** 画面を離れる・アプリを閉じるとき。制御を解除し、PC とグラスの表示を閉じる。 */
    fun shutdown(reason: String) {
        releaseControl(reason)
        hud?.shutdown()
        _bridge.value?.stop()
        tickJob?.cancel()
        tickJob = null
    }

    // ---- 状態更新と HUD ----

    @Synchronized
    private fun dispatch(e: OperatorEvent) {
        val before = _state.value
        val after = OperatorReducer.reduce(before, e)
        if (after != before) _state.value = after
        // Tick でもアーム残り秒・古さの表示が変わるので毎回組み立てる（同じなら送らない）
        refreshHud()
    }

    private fun refreshHud() {
        val now = clock()
        val modeLabel = _glass.value?.kind?.label ?: "NO GLASS"
        val scene = MachineHud.compose(_state.value, now, modeLabel)
        if (scene != _hudScene.value) {
            _hudScene.value = scene
            hud?.submit(scene)
        }
        // 間引きで送れなかった最新シーンも次の Tick で送る
        mirrorIfDue(scene, modeLabel, now)
    }

    private fun mirrorIfDue(scene: HudScene, modeLabel: String, now: Long) {
        if (scene == mirroredScene || now - lastMirrorAt < mirrorIntervalMs) return
        val client = _bridge.value ?: return
        if (client.send(MachineProtocol.T_HUD_MIRROR, MachineCodec.hudMirrorPayload(scene, modeLabel)) is SendResult.Sent) {
            mirroredScene = scene
            lastMirrorAt = now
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

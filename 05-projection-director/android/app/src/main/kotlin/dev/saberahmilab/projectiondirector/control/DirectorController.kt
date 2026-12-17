package dev.saberahmilab.projectiondirector.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.CommandResultPayload
import dev.saberahmilab.comm.CommandTracker
import dev.saberahmilab.comm.SendResult
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.core.hud.HudSchedulerConfig
import dev.saberahmilab.core.input.GestureFilter
import dev.saberahmilab.core.metrics.EventLog
import dev.saberahmilab.core.metrics.LogCategory
import dev.saberahmilab.fusion.ImuTracker
import dev.saberahmilab.fusion.ImuTrackerConfig
import dev.saberahmilab.projectiondirector.domain.AdjustResult
import dev.saberahmilab.projectiondirector.domain.HeadNudge
import dev.saberahmilab.projectiondirector.domain.HeadNudgeConfig
import dev.saberahmilab.projectiondirector.domain.HudContext
import dev.saberahmilab.projectiondirector.domain.ParamKey
import dev.saberahmilab.projectiondirector.domain.PdCodec
import dev.saberahmilab.projectiondirector.domain.PdProtocol
import dev.saberahmilab.projectiondirector.domain.ProjectionHud
import dev.saberahmilab.projectiondirector.domain.ProjectionState
import dev.saberahmilab.projectiondirector.domain.Scene
import dev.saberahmilab.projectiondirector.domain.StepMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PcLink(val ja: String) {
    OFFLINE("未接続"),
    CONNECTING("接続中"),
    NEEDS_PAIRING("ペアリングが必要"),
    READY("接続済み"),
    STALE("応答なし"),
}

/** 画面に出す端末側の状態。投影の状態そのもの（projection）は PC から届いたものだけ。 */
data class DirectorUiState(
    val pcLink: PcLink = PcLink.OFFLINE,
    val projection: ProjectionState? = null,
    val headArmed: Boolean = false,
    /** 直近の拒否・注意（PC の reasonText をそのまま出す）。 */
    val notice: String? = null,
    /** 送信待ち（応答待ち）の移動があるか。 */
    val adjustInFlight: Boolean = false,
    /** 直近の移動の往復時間 ms（PC 受理まで）。 */
    val lastRttMs: Long? = null,
) {
    /** 調整を送れるか（SPEC: 未接続では調整を適用しない・ロック中は操作しない）。 */
    val canAdjust: Boolean get() = pcLink == PcLink.READY && projection != null && !projection.locked
    val canOperate: Boolean get() = pcLink == PcLink.READY && projection != null
}

/**
 * 調整端末の中心。PC（BridgeClient）・グラス（GlassTransport + HudScheduler）・頭の向きをつなぐ。
 * Android に依存しない（時刻・スコープ・接続を注入する）ので、JVM のテストで PC サーバーと結合できる。
 *
 * 方針:
 * - PC が唯一の権威。頂点の位置は PC から届いた状態だけで表示し、端末で先回りして動かさない。
 * - 連続入力は端末でまとめ、応答（新しいリビジョン）を待ってから次を送る。古い状態への操作として拒否されにくい。
 * - 操作は再送しない。切断したら溜めていた移動は捨て、頭の調整も解除する（意図しない適用を防ぐ）。
 */
class DirectorController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: (port: Int) -> BridgeClient,
    val log: EventLog = EventLog(clock = clock),
    private val hudConfig: HudSchedulerConfig = HudSchedulerConfig(),
    headConfig: HeadNudgeConfig = HeadNudgeConfig(),
    private val tickMs: Long = 50,
    /** 応答が来ないとき、送信中の扱いを解く時間 ms（再送はしない）。 */
    private val inFlightTimeoutMs: Long = 2_000,
) {
    /** 要求→結果の記録（ログ画面と往復時間の統計に使う）。 */
    val tracker = CommandTracker(clock, timeoutMs = inFlightTimeoutMs)

    private val _ui = MutableStateFlow(DirectorUiState())
    val ui: StateFlow<DirectorUiState> = _ui.asStateFlow()

    private val _headConfig = MutableStateFlow(headConfig)
    val headConfig: StateFlow<HeadNudgeConfig> = _headConfig.asStateFlow()

    private val _bridge = MutableStateFlow<BridgeClient?>(null)
    val bridge: StateFlow<BridgeClient?> = _bridge.asStateFlow()
    private var bridgeJob: Job? = null

    private val _glass = MutableStateFlow<GlassTransport?>(null)
    val glass: StateFlow<GlassTransport?> = _glass.asStateFlow()
    private var hud: HudScheduler? = null
    private val _hudScheduler = MutableStateFlow<HudScheduler?>(null)
    val hudScheduler: StateFlow<HudScheduler?> = _hudScheduler.asStateFlow()
    private var glassJob: Job? = null

    private val _hudScene = MutableStateFlow(ProjectionHud.compose(null, HudContext(false, false, null)))
    val hudScene: StateFlow<HudScene> = _hudScene.asStateFlow()

    private var imuTracker = ImuTracker(ImuTrackerConfig())
    private var lastImuDeviceMs: Long? = null
    private var armedAtMs = 0L

    // ---- 移動の送信待ち（端末でまとめる） ----
    private var pendingCorner = -1
    private var pendingDx = 0.0
    private var pendingDy = 0.0
    private var inFlightId: String? = null
    private var inFlightAtMs = 0L
    private var lastFlushMs = 0L
    private var knownRevision = -1L

    private var tickJob: Job? = null

    fun start() {
        if (tickJob != null) return
        tickJob = scope.launch {
            while (isActive) {
                delay(tickMs)
                onTick()
            }
        }
    }

    // ---- PC ----

    fun connectPc(port: Int, pairingCode: String?) {
        _bridge.value?.let { if (it.state.value !is BridgeState.Idle) it.stop() }
        val client = bridgeFactory(port)
        bridgeJob?.cancel()
        _bridge.value = client
        client.onSessionEnded = { sid ->
            tracker.sessionEnded(sid)
            log.log(LogCategory.BRIDGE, "セッション終了。結果待ちの移動は再送しない", mapOf("sessionId" to sid))
            synchronized(this) { dropPending() }
        }
        // 購読を start() より前に始める（messages は replay しないため、最初の状態を取りこぼさない）
        bridgeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.state.collect { st -> onPcLink(st.toPcLink(), st) }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                client.messages.collect { env ->
                    when (env.type) {
                        PdProtocol.T_STATE -> {
                            val s = PdCodec.parseState(env.payload)
                            if (s == null) log.log(LogCategory.ERROR, "projection.state の形式が不正なため捨てました") else onState(s)
                        }
                        PdProtocol.T_RESULT -> PdCodec.parseResult(env.payload)?.let(::onResult)
                    }
                }
            }
        }
        client.start(pairingCode)
    }

    fun disconnectPc() {
        _bridge.value?.stop()
        onPcLink(PcLink.OFFLINE, null)
    }

    fun forgetPairing() {
        _bridge.value?.forgetPairing()
    }

    @Synchronized
    private fun onPcLink(link: PcLink, raw: BridgeState?) {
        val before = _ui.value.pcLink
        if (link != before) log.log(LogCategory.BRIDGE, "PC: ${link.ja}", raw?.let { mapOf("state" to it.javaClass.simpleName) } ?: emptyMap())
        if (link != PcLink.READY) {
            // 切断中は調整を止める（溜めた移動は捨て、頭の調整も解除）。PC 側の最後の状態は表示に残す
            dropPending()
            if (_ui.value.headArmed) setArmed(false, "PC 切断")
        }
        _ui.update { it.copy(pcLink = link) }
        refreshHud()
    }

    @Synchronized
    private fun onState(s: ProjectionState) {
        if (s.revision > knownRevision) knownRevision = s.revision
        _ui.update { it.copy(projection = s) }
        if (s.locked) {
            // ロックされたら溜めていた移動は送らない（PC が拒否するため）
            dropPending()
            if (_ui.value.headArmed) setArmed(false, "編集ロック")
        }
        refreshHud()
    }

    @Synchronized
    private fun onResult(r: AdjustResult) {
        tracker.resolve(CommandResultPayload(r.commandId, r.accepted, r.reasonCode, r.revision))
        r.revision?.let { if (it > knownRevision) knownRevision = it }
        if (r.commandId == inFlightId) {
            val rtt = clock() - inFlightAtMs
            inFlightId = null
            if (!r.accepted) {
                // 不正な形などで拒否されたら、その先の移動も捨てる（同じ向きに続けても不正のまま）
                pendingDx = 0.0
                pendingDy = 0.0
            }
            _ui.update { it.copy(adjustInFlight = false, lastRttMs = if (r.accepted) rtt else it.lastRttMs) }
        }
        log.log(LogCategory.COMMAND, if (r.accepted) "受理" else "拒否", mapOf("commandId" to r.commandId, "reason" to (r.reasonCode ?: "")))
        _ui.update { it.copy(notice = if (r.accepted) null else (r.reasonText ?: r.reason?.ja ?: "拒否されました")) }
        refreshHud()
        flush()
    }

    // ---- 調整 ----

    /** 選択中の頂点を px（出力画素）だけ動かす要求を溜める。実際の位置は PC の応答で決まる。 */
    @Synchronized
    fun nudge(dx: Double, dy: Double, corner: Int? = null): Boolean {
        val u = _ui.value
        val s = u.projection
        if (!u.canAdjust || s == null) {
            log.log(LogCategory.COMMAND, "未送信 移動（PC 未接続・ロック中のため）")
            return false
        }
        val c = corner ?: s.selectedCorner
        if (pendingCorner != c && (abs(pendingDx) >= 0.5 || abs(pendingDy) >= 0.5)) flush(force = true)
        if (pendingCorner != c) {
            pendingCorner = c
            pendingDx = 0.0
            pendingDy = 0.0
        }
        pendingDx += dx
        pendingDy += dy
        flush()
        return true
    }

    /** 方向ボタン 1 回分（増分は PC が決めた今の粗/細）。fine=true なら 1px。 */
    fun step(dirX: Int, dirY: Int, fine: Boolean = false): Boolean {
        val s = _ui.value.projection ?: return false
        val step = if (fine) s.finePx else s.stepPx
        return nudge((dirX * step).toDouble(), (dirY * step).toDouble())
    }

    @Synchronized
    private fun flush(force: Boolean = false) {
        val s = _ui.value.projection ?: return
        val b = _bridge.value ?: return
        val now = clock()
        if (inFlightId != null) {
            if (now - inFlightAtMs < inFlightTimeoutMs) return
            log.log(LogCategory.COMMAND, "応答が無いため送信中の扱いを解除（再送しない）", mapOf("commandId" to inFlightId!!))
            inFlightId = null
            _ui.update { it.copy(adjustInFlight = false) }
        }
        if (pendingCorner < 0) return
        // 頭の入力はレート制限する（ボタン・テストは即時）
        if (!force && _ui.value.headArmed && now - lastFlushMs < _headConfig.value.sendIntervalMs) return
        // PC は 1 回の移動を出力の 1/4 までに制限する。超えた分は次に回す
        val maxX = s.outputWidth / 4
        val maxY = s.outputHeight / 4
        val dx = pendingDx.roundToInt().coerceIn(-maxX, maxX)
        val dy = pendingDy.roundToInt().coerceIn(-maxY, maxY)
        if (dx == 0 && dy == 0) return
        val cid = tracker.newCommandId()
        val rev = maxOf(knownRevision, s.revision)
        when (val r = b.send(PdProtocol.T_ADJUST, PdCodec.adjustPayload(cid, pendingCorner, dx, dy, rev))) {
            is SendResult.Sent -> {
                tracker.sent(cid, "adjust", r.envelope.sessionId)
                pendingDx -= dx
                pendingDy -= dy
                inFlightId = cid
                inFlightAtMs = now
                lastFlushMs = now
                _ui.update { it.copy(adjustInFlight = true) }
                log.log(LogCategory.COMMAND, "要求 移動", mapOf("commandId" to cid, "corner" to "${pendingCorner + 1}", "d" to "$dx,$dy", "sessionId" to r.envelope.sessionId))
            }
            SendResult.NotReady -> {
                tracker.notSent(cid, "adjust")
                dropPending()
            }
        }
    }

    private fun dropPending() {
        pendingCorner = -1
        pendingDx = 0.0
        pendingDy = 0.0
        inFlightId = null
        _ui.update { it.copy(adjustInFlight = false) }
    }

    // ---- 操作（PC が判定する） ----

    fun selectNextCorner() = _ui.value.projection?.let { action("select", "cornerIndex" to (it.selectedCorner + 1) % 4) } ?: false
    fun selectCorner(i: Int) = action("select", "cornerIndex" to i)
    fun toggleStep() = _ui.value.projection?.let { action("step", "stepMode" to if (it.stepMode == StepMode.COARSE) StepMode.FINE.wire else StepMode.COARSE.wire) } ?: false
    fun setStep(m: StepMode) = action("step", "stepMode" to m.wire)
    fun undo() = action("undo")
    fun redo() = action("redo")
    fun toggleBlackout() = action("blackout")
    fun toggleLock() = action("lock")
    fun setScene(sc: Scene) = action("scene", "scene" to sc.wire)
    fun setParam(k: ParamKey, v: Double) = action("param", "key" to k.wire, "value" to v)
    fun resetCorners() = action("resetCorners")
    fun savePreset(name: String) = name.trim().take(40).takeIf { it.isNotEmpty() }?.let { action("save", "name" to it) } ?: false
    fun loadPreset(id: String) = action("load", "presetId" to id)

    /** 操作を送る。PC 未接続なら送らない（暗転・ロックも PC 経由。PC 側の画面ではいつでも操作できる）。 */
    @Synchronized
    fun action(name: String, vararg extra: Pair<String, Any?>): Boolean {
        val b = _bridge.value
        if (!_ui.value.canOperate || b == null) {
            log.log(LogCategory.COMMAND, "未送信 $name（PC 未接続）")
            return false
        }
        // 頂点を切り替える前に、溜めていた移動を送っておく
        if (name == "select") flush(force = true)
        val cid = tracker.newCommandId()
        return when (val r = b.send(PdProtocol.T_ACTION, PdCodec.actionPayload(cid, name, *extra))) {
            is SendResult.Sent -> {
                tracker.sent(cid, name, r.envelope.sessionId)
                log.log(LogCategory.COMMAND, "要求 $name", mapOf("commandId" to cid))
                true
            }
            SendResult.NotReady -> {
                tracker.notSent(cid, name)
                false
            }
        }
    }

    // ---- グラスと頭の向き ----

    fun attachGlass(transport: GlassTransport?) {
        val previous = _glass.value
        if (previous === transport) return
        if (previous != null) {
            if (_ui.value.headArmed) setArmed(false, "グラス切替")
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
                transport.gestures.collect { g -> filter.accept(g).forEach { onGesture(it.kind, it.source.name) } }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                transport.imu.collect { onImu(it) }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                transport.link.distinctUntilChangedBy { it.canSend }.drop(1).collect { link ->
                    log.log(LogCategory.LINK, if (link.canSend) "グラス接続" else "グラス切断: ${link.issue.messageJa}")
                    if (!link.canSend && _ui.value.headArmed) setArmed(false, "グラス切断")
                }
            }
        }
        scheduler.submit(_hudScene.value)
    }

    /** グラスの操作（SPEC: タップ=次の頂点、ダブルタップ=粗/細、長押し=頭で調整の開始/確定）。 */
    fun onGesture(kind: GestureKind, source: String) {
        log.log(LogCategory.INPUT, "グラス入力 $kind", mapOf("source" to source))
        when (kind) {
            GestureKind.TAP -> selectNextCorner()
            GestureKind.DOUBLE_TAP -> toggleStep()
            GestureKind.HOLD -> toggleHeadArmed()
        }
    }

    @Synchronized
    fun toggleHeadArmed() {
        if (_ui.value.headArmed) {
            setArmed(false, "確定")
            return
        }
        if (!_ui.value.canAdjust) {
            _ui.update { it.copy(notice = if (_ui.value.pcLink != PcLink.READY) "PC 未接続のため調整できません" else "編集ロック中です") }
            refreshHud()
            return
        }
        if (_glass.value == null) {
            _ui.update { it.copy(notice = "グラスが選ばれていません") }
            refreshHud()
            return
        }
        setArmed(true, "開始")
    }

    private fun setArmed(on: Boolean, why: String) {
        if (on) {
            // 今の向きを正面にする（前回の調整からのドリフトを持ち越さない）
            imuTracker = ImuTracker(ImuTrackerConfig())
            lastImuDeviceMs = null
            armedAtMs = clock()
            _glass.value?.setImuEnabled(true)
        } else {
            _glass.value?.setImuEnabled(false)
            // 残った端数は送る（確定）。切断・ロックのときは dropPending 済み
            flush(force = true)
        }
        log.log(LogCategory.IMU, if (on) "頭で調整: 開始" else "頭で調整: 終了（$why）")
        _ui.update { it.copy(headArmed = on, notice = null) }
        refreshHud()
    }

    @Synchronized
    private fun onImu(sample: dev.saberahmilab.core.glass.ImuSample) {
        if (!_ui.value.headArmed) return
        val first = lastImuDeviceMs == null
        val pose = imuTracker.accept(sample) ?: return
        if (first) {
            imuTracker.recenter()
            lastImuDeviceMs = sample.deviceTimestampMs
            return
        }
        val dt = sample.deviceTimestampMs - (lastImuDeviceMs ?: sample.deviceTimestampMs)
        lastImuDeviceMs = sample.deviceTimestampMs
        val s = _ui.value.projection ?: return
        val cfg = _headConfig.value
        val v = HeadNudge.velocity(pose.relYawDeg, pose.relPitchDeg, s.outputWidth, cfg)
        val (dx, dy) = HeadNudge.displacement(v, dt, cfg)
        if (dx != 0.0 || dy != 0.0) nudge(dx, dy)
    }

    fun setHeadConfig(c: HeadNudgeConfig) {
        _headConfig.value = c
    }

    @Synchronized
    private fun onTick() {
        tracker.expire()
        val u = _ui.value
        if (u.headArmed) {
            val now = clock()
            // センサーが途絶えた・上限時間を超えたら自動で解除する（意図しない移動を防ぐ）
            if (lastImuDeviceMs != null && !imuTracker.poseAt(now).isUsable) setArmed(false, "センサー途絶")
            else if (now - armedAtMs > _headConfig.value.maxArmedMs) setArmed(false, "時間切れ")
        }
        flush()
    }

    fun shutdown() {
        hud?.shutdown()
        _bridge.value?.stop()
        tickJob?.cancel()
        tickJob = null
    }

    private fun refreshHud() {
        val u = _ui.value
        val scene = ProjectionHud.compose(u.projection, HudContext(u.pcLink == PcLink.READY, u.headArmed, u.notice))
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

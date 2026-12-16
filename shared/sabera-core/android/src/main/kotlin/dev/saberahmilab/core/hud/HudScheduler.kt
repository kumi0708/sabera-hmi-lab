package dev.saberahmilab.core.hud

import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.metrics.EventLog
import dev.saberahmilab.core.metrics.LatencyStats
import dev.saberahmilab.core.metrics.LatencyWindow
import dev.saberahmilab.core.metrics.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 送信間隔の設定。SDK は送信完了を返さないため、実測までは保守的な値を使う（MASTER_SPEC 4章）。
 */
data class HudSchedulerConfig(
    /** テキストパケット同士の最小間隔 ms。数値表示 2〜5Hz を目安とする。 */
    val textPacketIntervalMs: Long = 150,
    /** 画像同士の最小間隔 ms。画像は小さく低頻度に送る。 */
    val imageIntervalMs: Long = 1_000,
    /** 目標シーンをこの時間以上送り切れないと滞留（Degraded）とみなす。 */
    val backlogThresholdMs: Long = 3_000,
)

data class HudSchedulerStats(
    val submitted: Long = 0,
    /** 送り切る前に新しいシーンで置き換えられた数（古いフレームを送らなかった数）。 */
    val superseded: Long = 0,
    val rejectedInvalid: Long = 0,
    val opsDispatched: Long = 0,
    val textBytesDispatched: Long = 0,
    val imagesDispatched: Long = 0,
    /** 未接続で SDK に渡せなかった回数。 */
    val notConnected: Long = 0,
    val fullRedraws: Long = 0,
    /** シーン投入から「SDK へ渡し終える」までの時間。表示完了ではない。 */
    val submitToDispatch: LatencyStats = LatencyStats.Empty,
    val backlogged: Boolean = false,
    val lastIssues: List<HudIssue> = emptyList(),
)

sealed interface SubmitResult {
    data object Accepted : SubmitResult
    data class Rejected(val issues: List<HudIssue>) : SubmitResult
}

/**
 * 最新の HudScene だけを保持し、前回送信との差分を一定間隔で SDK に渡す。
 * 古いフレームは送らない（coalescing）。再接続後は全体を再描画する。
 */
class HudScheduler(
    private val transport: GlassTransport,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val config: HudSchedulerConfig = HudSchedulerConfig(),
    private val log: EventLog? = null,
) {
    private data class Pending(val scene: HudScene, val version: Long, val submittedAtMs: Long)

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var pending: Pending? = null
    private var version = 0L
    private var dispatchedVersion = -1L
    private var sent: SentCanvasState? = null
    private var lastTextAt = Long.MIN_VALUE / 2
    private var lastImageAt = Long.MIN_VALUE / 2
    private val latency = LatencyWindow()
    private var job: Job? = null

    private val _stats = MutableStateFlow(HudSchedulerStats())
    val stats: StateFlow<HudSchedulerStats> = _stats.asStateFlow()

    /** SDK に渡し終えたと判断している状態（テスト・プレビュー用）。 */
    @get:Synchronized
    val sentState: SentCanvasState? get() = sent

    fun start() {
        if (job != null) return
        job = scope.launch {
            launch {
                transport.link.distinctUntilChangedBy { it.canSend }.collect { state ->
                    if (!state.canSend) {
                        synchronized(this@HudScheduler) { sent = null }
                    } else {
                        log?.log(LogCategory.HUD, "接続を確認。最新シーンを全体再描画します")
                    }
                    wake.trySend(Unit)
                }
            }
            loop()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** 目標シーンを差し替える。不正なシーンは送らずに理由を返す。 */
    fun submit(scene: HudScene): SubmitResult {
        val issues = HudValidator.validate(scene)
        if (issues.any { it.severity == HudIssueSeverity.ERROR }) {
            _stats.value = _stats.value.copy(rejectedInvalid = _stats.value.rejectedInvalid + 1, lastIssues = issues)
            log?.log(LogCategory.HUD, "不正な HUD シーンを破棄", mapOf("issues" to issues.joinToString { it.code }))
            return SubmitResult.Rejected(issues)
        }
        synchronized(this) {
            val previous = pending
            if (previous != null && previous.version > dispatchedVersion) {
                _stats.value = _stats.value.copy(superseded = _stats.value.superseded + 1)
            }
            version += 1
            pending = Pending(scene, version, clock())
            _stats.value = _stats.value.copy(submitted = _stats.value.submitted + 1, lastIssues = issues)
        }
        wake.trySend(Unit)
        return SubmitResult.Accepted
    }

    /** 送信状態を不明にし、次回は全体再描画する（グラス側で画面が閉じられた可能性があるときなど）。 */
    fun invalidate() {
        synchronized(this) { sent = null }
        wake.trySend(Unit)
    }

    /** 表示を終える。HUD の送信を止めてから Home に戻す。 */
    fun shutdown(finalOp: CanvasOp = CanvasOp.Home) {
        stop()
        transport.execute(finalOp)
        synchronized(this) {
            sent = null
            pending = null
        }
    }

    private suspend fun loop() {
        while (true) {
            val target: Pending?
            val currentSent: SentCanvasState?
            synchronized(this) {
                target = pending
                currentSent = sent
            }
            updateBacklog(target)
            if (target == null || !transport.link.value.canSend) {
                wake.receive()
                continue
            }
            val ops = CanvasPacketPlanner.plan(currentSent, target.scene)
            if (ops.isEmpty()) {
                markDispatched(target)
                wake.receive()
                continue
            }
            val op = ops.first()
            val isImage = op is CanvasOp.PutImage
            val readyAt = if (isImage) lastImageAt + config.imageIntervalMs else lastTextAt + config.textPacketIntervalMs
            val waitMs = readyAt - clock()
            if (waitMs > 0) {
                // 待つ間に新しいシーンが来たら計画し直す。
                withTimeoutOrNull(waitMs) { wake.receive() }
                continue
            }
            if (!transport.execute(op)) {
                synchronized(this) { sent = null }
                _stats.value = _stats.value.copy(notConnected = _stats.value.notConnected + 1)
                wake.receive()
                continue
            }
            val now = clock()
            if (isImage) lastImageAt = now else lastTextAt = now
            synchronized(this) { sent = (sent ?: SentCanvasState.Blank).after(op) }
            val s = _stats.value
            _stats.value = s.copy(
                opsDispatched = s.opsDispatched + 1,
                textBytesDispatched = s.textBytesDispatched + op.textPayloadBytes(),
                imagesDispatched = s.imagesDispatched + if (isImage) 1 else 0,
                fullRedraws = s.fullRedraws + if (op is CanvasOp.ReplaceTexts) 1 else 0,
            )
            if (ops.size == 1) markDispatched(target)
        }
    }

    private fun markDispatched(target: Pending) {
        synchronized(this) {
            if (target.version <= dispatchedVersion) return
            dispatchedVersion = target.version
        }
        latency.add(clock() - target.submittedAtMs)
        _stats.value = _stats.value.copy(submitToDispatch = latency.snapshot(), backlogged = false)
    }

    private fun updateBacklog(target: Pending?) {
        val backlogged = target != null && target.version > dispatchedVersion &&
            clock() - target.submittedAtMs > config.backlogThresholdMs
        if (backlogged != _stats.value.backlogged) {
            _stats.value = _stats.value.copy(backlogged = backlogged)
            if (backlogged) log?.log(LogCategory.HUD, "HUD 送信が滞留しています")
        }
    }
}

package dev.saberahmilab.signalvision.domain

/**
 * 信号データ研究用エンジン。
 * 安全上の理由から「進め/渡れ」等の行動指示を一切生成しない。
 * 交差点ごとの最新フレームを保持し、鮮度状態を計算する。
 */
class SvEngine {
    private val _frames = mutableMapOf<String, SignalFrame>()
    private var _freshnessState = FreshnessState.NO_SOURCE
    private var _sourceMode = SourceMode.SIM
    private var activeFaultKind: FaultKind = FaultKind.NONE
    private var selectedIntersectionId: String? = null
    private val droppedIds = mutableSetOf<String>()

    val frames: Map<String, SignalFrame> get() = _frames.toMap()
    val freshnessState: FreshnessState get() = _freshnessState
    val sourceMode: SourceMode get() = _sourceMode
    val selectedFrame: SignalFrame? get() = selectedIntersectionId?.let { _frames[it] }
        ?: _frames.values.maxByOrNull { it.receivedAtMs }

    /** フレームを受信する。フォルト注入が有効な場合は操作される。 */
    fun receiveFrame(frame: SignalFrame, nowMs: Long): Boolean {
        // DROP フォルト: フレームを捨てる
        if (activeFaultKind == FaultKind.DROP) {
            droppedIds.add(frame.frameId)
            return false
        }
        // WRONG_ID フォルト: intersectionId を書き換える
        val stored = if (activeFaultKind == FaultKind.WRONG_ID) {
            frame.copy(intersectionId = "FAULT_${frame.intersectionId}", faultKind = FaultKind.WRONG_ID)
        } else {
            frame
        }
        _frames[stored.intersectionId] = stored
        updateFreshness(nowMs)
        return true
    }

    /** 指定交差点IDを選択する */
    fun selectIntersection(id: String?) {
        selectedIntersectionId = id
    }

    /** フォルト注入を設定する */
    fun setFault(kind: FaultKind) {
        activeFaultKind = kind
    }

    /** ソースモードを変更する */
    fun setSourceMode(mode: SourceMode) {
        _sourceMode = mode
    }

    /** 鮮度状態を更新する。STALE判定は5秒。 */
    fun updateFreshness(nowMs: Long) {
        val latest = _frames.values.maxByOrNull { it.receivedAtMs }
        _freshnessState = when {
            _frames.isEmpty() -> FreshnessState.NO_SOURCE
            latest == null -> FreshnessState.NO_SOURCE
            latest.phase == SignalPhase.UNKNOWN -> FreshnessState.INVALID
            (nowMs - latest.receivedAtMs) > 5_000 -> FreshnessState.STALE
            else -> FreshnessState.FRESH
        }
    }

    /** 最新フレームの経過時間（ミリ秒） */
    fun ageMs(nowMs: Long): Long {
        val latest = _frames.values.maxByOrNull { it.receivedAtMs } ?: return -1
        return nowMs - latest.receivedAtMs
    }

    /** シミュレーター用: 新しいフレームを生成する */
    fun simNextFrame(intersectionId: String, phase: SignalPhase, nowMs: Long): SignalFrame {
        return SignalFrame(
            frameId = "sim_${nowMs}",
            intersectionId = intersectionId,
            phase = phase,
            timestampMs = nowMs,
            receivedAtMs = nowMs,
            sourceMode = SourceMode.SIM,
        )
    }

    fun injectPayload(kind: FaultKind) = kotlinx.serialization.json.buildJsonObject {
        put("faultKind", kotlinx.serialization.json.JsonPrimitive(kind.name))
    }
}

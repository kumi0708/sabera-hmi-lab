package dev.saberahmilab.machinelink.domain

// 操作端末の状態と reducer。副作用（送信・HUD・時刻取得）を持たない純粋関数にして、
// 実機・シミュレーター・テストで同じロジックを使う。
// 時刻はすべて端末の単調時刻 ms。PC の時刻（serverTimeMs）とは差分でしか比べない。

/** PC との接続の見え方（BridgeState を画面・HUD 用に要約したもの）。 */
enum class PcLink(val ja: String) {
    OFFLINE("PC 未接続"),
    CONNECTING("PC 接続中"),
    NEEDS_PAIRING("ペアリング待ち"),
    READY("PC 接続"),
    STALE("PC 応答なし"),
}

/** 送信済みで結果を待っている命令。start は受理後も「実行確認」（RUNNING の観測）まで残す。 */
data class PendingCommand(
    val commandId: String,
    val equipmentId: EquipmentId,
    val action: Action,
    val speedPct: Int?,
    val sentAtMs: Long,
    val acceptedAtMs: Long? = null,
)

enum class FeedbackKind { ACK, EXECUTED, REJECTED, TIMEOUT, LOST, NOT_SENT, INFO }

/** 直近の操作結果（グラス下段とスマホに出す）。 */
data class Feedback(
    val kind: FeedbackKind,
    val equipmentId: EquipmentId?,
    val action: Action?,
    /** スマホ用の文。 */
    val text: String,
    /** グラス 1 行用の短い文。 */
    val hud: String,
    val atMs: Long,
)

data class OperatorState(
    val pcLink: PcLink = PcLink.OFFLINE,
    val snapshot: MachineSnapshot? = null,
    /** snapshot を受け取った端末時刻。 */
    val snapshotAtMs: Long? = null,
    val selected: EquipmentId = EquipmentId.CONVEYOR,
    val pending: Map<String, PendingCommand> = emptyMap(),
    val feedback: Feedback? = null,
)

sealed interface OperatorEvent {
    data class PcLinkChanged(val link: PcLink, val atMs: Long) : OperatorEvent
    data class Snapshot(val snapshot: MachineSnapshot, val atMs: Long) : OperatorEvent
    data class Result(val result: MachineResult, val atMs: Long) : OperatorEvent
    data class Sent(val command: PendingCommand) : OperatorEvent
    data class NotSent(val equipmentId: EquipmentId, val action: Action, val atMs: Long) : OperatorEvent

    /** セッション終了（切断・再接続）。待っている命令は再送せず、結果不明として捨てる。 */
    data class SessionEnded(val atMs: Long) : OperatorEvent

    /** 定期的に呼び、応答の無い命令を期限切れにする。 */
    data class Tick(val atMs: Long) : OperatorEvent
    data class Select(val id: EquipmentId) : OperatorEvent
    data class SelectStep(val step: Int) : OperatorEvent
}

object OperatorReducer {
    /** 結果（machine.result）を待つ時間。過ぎたら「実行されたか不明」として扱う。 */
    const val RESULT_TIMEOUT_MS = 2_000L

    /** 開始の受理から RUNNING を観測するまで待つ時間。 */
    const val EXECUTE_TIMEOUT_MS = 2_000L

    fun reduce(s: OperatorState, e: OperatorEvent): OperatorState = when (e) {
        is OperatorEvent.PcLinkChanged -> s.copy(pcLink = e.link)
        is OperatorEvent.Snapshot -> onSnapshot(s, e)
        is OperatorEvent.Result -> onResult(s, e)
        is OperatorEvent.Sent -> s.copy(pending = s.pending + (e.command.commandId to e.command))
        is OperatorEvent.NotSent -> s.copy(
            feedback = Feedback(FeedbackKind.NOT_SENT, e.equipmentId, e.action, "${e.action.ja}: PC に接続していないため送れませんでした", "未送信 PC未接続", e.atMs),
        )
        is OperatorEvent.SessionEnded -> onSessionEnded(s, e.atMs)
        is OperatorEvent.Tick -> onTick(s, e.atMs)
        is OperatorEvent.Select -> s.copy(selected = e.id)
        is OperatorEvent.SelectStep -> {
            val all = EquipmentId.entries
            val i = Math.floorMod(all.indexOf(s.selected) + e.step, all.size)
            s.copy(selected = all[i])
        }
    }

    private fun onSnapshot(s: OperatorState, e: OperatorEvent.Snapshot): OperatorState {
        var feedback = s.feedback
        val pending = s.pending.filterValues { p ->
            if (p.action != Action.START || p.acceptedAtMs == null) return@filterValues true
            val eq = e.snapshot[p.equipmentId] ?: return@filterValues true
            when (eq.mode) {
                Mode.ARMED -> true // まだ実行されていない
                Mode.RUNNING -> {
                    feedback = Feedback(FeedbackKind.EXECUTED, p.equipmentId, Action.START, "${p.equipmentId.tag} の開始を実行確認（RUNNING）", "実行確認 RUNNING", e.atMs)
                    false
                }
                else -> {
                    feedback = Feedback(FeedbackKind.REJECTED, p.equipmentId, Action.START, "${p.equipmentId.tag} は開始されませんでした（${eq.mode}）", "開始されず ${eq.mode}", e.atMs)
                    false
                }
            }
        }
        return s.copy(snapshot = e.snapshot, snapshotAtMs = e.atMs, pending = pending, feedback = feedback)
    }

    private fun onResult(s: OperatorState, e: OperatorEvent.Result): OperatorState {
        val r = e.result
        val p = s.pending[r.commandId] ?: return s // 知らない・既に終わった命令（重複応答など）は無視
        val tag = p.equipmentId.tag
        if (!r.accepted) {
            val reasonJa = r.reason?.ja ?: r.reasonText ?: r.reasonCode ?: "理由不明"
            val reasonHud = r.reason?.hud ?: r.reasonCode ?: "理由不明"
            return s.copy(
                pending = s.pending - r.commandId,
                feedback = Feedback(FeedbackKind.REJECTED, p.equipmentId, p.action, "$tag ${p.action.ja}を拒否: $reasonJa", "拒否 $reasonHud", e.atMs),
            )
        }
        if (p.action == Action.START) {
            // 受理は実行ではない。RUNNING を観測するまで PENDING のまま
            return s.copy(
                pending = s.pending + (r.commandId to p.copy(acceptedAtMs = e.atMs)),
                feedback = Feedback(FeedbackKind.ACK, p.equipmentId, p.action, "$tag 開始を受理。実行確認待ち", "ACK 開始 実行待ち", e.atMs),
            )
        }
        val detail = if (p.action == Action.SET_SPEED && p.speedPct != null) " ${p.speedPct}%" else ""
        return s.copy(
            pending = s.pending - r.commandId,
            feedback = Feedback(FeedbackKind.ACK, p.equipmentId, p.action, "$tag ${p.action.ja}$detail を受理", "ACK ${p.action.ja}$detail", e.atMs),
        )
    }

    private fun onSessionEnded(s: OperatorState, now: Long): OperatorState {
        if (s.pending.isEmpty()) return s
        val first = s.pending.values.minBy { it.sentAtMs }
        return s.copy(
            pending = emptyMap(),
            feedback = Feedback(
                FeedbackKind.LOST, first.equipmentId, first.action,
                "接続が切れました。結果待ちの命令 ${s.pending.size} 件は再送しません。最新の状態を確認してください",
                "切断 命令は再送しない", now,
            ),
        )
    }

    private fun onTick(s: OperatorState, now: Long): OperatorState {
        var feedback = s.feedback
        val pending = s.pending.filterValues { p ->
            val accepted = p.acceptedAtMs
            when {
                accepted == null && now - p.sentAtMs > RESULT_TIMEOUT_MS -> {
                    feedback = Feedback(FeedbackKind.TIMEOUT, p.equipmentId, p.action, "${p.equipmentId.tag} ${p.action.ja}: 応答なし。実行されたかは不明です", "応答なし 結果不明", now)
                    false
                }
                accepted != null && now - accepted > EXECUTE_TIMEOUT_MS -> {
                    feedback = Feedback(FeedbackKind.TIMEOUT, p.equipmentId, p.action, "${p.equipmentId.tag} 開始は受理されましたが、実行を確認できません", "実行を確認できない", now)
                    false
                }
                else -> true
            }
        }
        return if (pending.size == s.pending.size) s else s.copy(pending = pending, feedback = feedback)
    }
}

/** 画面・HUD 用に整えた 1 設備分の表示と、今できる操作。 */
data class EquipmentView(
    val state: EquipmentState,
    /** 表示する状態語。要求中は PENDING、実行確認後のみ RUNNING。 */
    val displayMode: String,
    val pending: PendingCommand?,
    /** アームの残り秒（切り上げ）。アーム中のみ。 */
    val armRemainingSec: Int?,
    val canArm: Boolean,
    val canStart: Boolean,
    val canStop: Boolean,
    val canReset: Boolean,
    val canSetSpeed: Boolean,
)

object OperatorViews {
    /** この時間より古い状態は「古い」と明示する（PC は変化が無くても 250ms ごとに送る）。 */
    const val STALE_SNAPSHOT_MS = 1_000L

    fun snapshotAgeMs(s: OperatorState, now: Long): Long? = s.snapshotAtMs?.let { now - it }

    fun isSnapshotStale(s: OperatorState, now: Long): Boolean =
        s.snapshotAtMs == null || now - s.snapshotAtMs > STALE_SNAPSHOT_MS

    fun view(s: OperatorState, id: EquipmentId, now: Long): EquipmentView? {
        val snap = s.snapshot ?: return null
        val eq = snap[id] ?: return null
        val pending = s.pending.values.filter { it.equipmentId == id }.maxByOrNull { it.sentAtMs }
        val ready = s.pcLink == PcLink.READY && !isSnapshotStale(s, now)
        val busy = pending != null
        val armRemaining = if (eq.mode == Mode.ARMED && eq.armExpiresAtServerMs != null && s.snapshotAtMs != null) {
            // PC 時刻の差分（残り）を受信時点から端末時刻で減らす
            val remainMs = eq.armExpiresAtServerMs - snap.serverTimeMs - (now - s.snapshotAtMs)
            ((remainMs.coerceAtLeast(0) + 999) / 1000).toInt()
        } else {
            null
        }
        val displayMode = when {
            pending?.action == Action.START -> "PENDING"
            eq.mode == Mode.FAULT && eq.faultCode != null -> "FAULT ${eq.faultCode.name}"
            else -> eq.mode.name
        }
        return EquipmentView(
            state = eq,
            displayMode = displayMode,
            pending = pending,
            armRemainingSec = armRemaining,
            canArm = ready && !busy && eq.faultCode == null && (eq.mode == Mode.IDLE || eq.mode == Mode.STOPPED),
            canStart = ready && !busy && eq.mode == Mode.ARMED && (armRemaining ?: 0) > 0,
            // 停止は結果待ちでも、状態が古くても送る（安全側の操作）
            canStop = s.pcLink == PcLink.READY,
            canReset = ready && !busy && eq.mode == Mode.FAULT && !eq.faultActive,
            canSetSpeed = ready && !busy && eq.mode != Mode.RUNNING && eq.mode != Mode.FAULT,
        )
    }

    /**
     * 制御を手放すとき（グラス切断・画面消灯・終了）に停止を送る対象。
     * 状態が不明・古いときは全設備に送る（PC の停止はどの状態でも受理され、停止中なら何もしない）。
     */
    fun stopTargets(s: OperatorState, now: Long): List<EquipmentId> {
        val snap = s.snapshot
        if (snap == null || isSnapshotStale(s, now)) return EquipmentId.entries.toList()
        return snap.equipment.filter { it.mode == Mode.ARMED || it.mode == Mode.RUNNING }.map { it.id }
    }
}

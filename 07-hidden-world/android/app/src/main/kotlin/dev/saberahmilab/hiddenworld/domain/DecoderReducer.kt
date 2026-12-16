package dev.saberahmilab.hiddenworld.domain

enum class PcLink(val ja: String) {
    OFFLINE("PC 未接続"),
    CONNECTING("PC 接続中"),
    NEEDS_PAIRING("ペアリング待ち"),
    READY("PC 接続"),
    STALE("PC 応答なし"),
}

/** 送信済みで結果を待っている操作。 */
data class PendingAction(
    val commandId: String,
    val action: DecoderAction,
    val puzzleId: String,
    /** page のときの要求ページ（連続タップで次の要求の起点にする）。 */
    val page: Int?,
    val sentAtMs: Long,
)

enum class FeedbackKind { ACCEPTED, REJECTED, TIMEOUT, LOST, NOT_SENT }

/** スマホに出す直近の結果。グラスの HUD には出さない（HUD は PC の状態だけで決まる）。 */
data class Feedback(val kind: FeedbackKind, val action: DecoderAction?, val text: String, val atMs: Long)

data class DecoderState(
    val pcLink: PcLink = PcLink.OFFLINE,
    val pub: PublicState? = null,
    val secret: SecretState? = null,
    val pending: List<PendingAction> = emptyList(),
    val feedback: Feedback? = null,
    /** 最後に公開状態を受け取った端末時刻。 */
    val publicAtMs: Long? = null,
)

sealed interface DecoderEvent {
    data class PcLinkChanged(val link: PcLink, val now: Long) : DecoderEvent
    data class Public(val state: PublicState, val now: Long) : DecoderEvent
    data class Secret(val message: SecretMessage, val now: Long) : DecoderEvent
    data class Sent(val action: PendingAction) : DecoderEvent
    data class NotSent(val action: DecoderAction, val now: Long) : DecoderEvent
    data class Result(val result: ActionResult, val now: Long) : DecoderEvent

    /** セッションが切れた。結果待ちは結果不明として捨てる（再送しない）。 */
    data class SessionEnded(val now: Long) : DecoderEvent
    data class Tick(val now: Long) : DecoderEvent
}

object DecoderReducer {
    /** 結果が来ない操作を諦めるまでの時間。 */
    const val RESULT_TIMEOUT_MS = 3_000L

    fun reduce(s: DecoderState, e: DecoderEvent): DecoderState = when (e) {
        is DecoderEvent.PcLinkChanged -> s.copy(pcLink = e.link)
        is DecoderEvent.Public -> s.copy(
            pub = e.state,
            publicAtMs = e.now,
            // 問題が変わったら古い問題への操作の待ちは意味がない
            pending = s.pending.filter { it.puzzleId == e.state.puzzleId },
        )
        is DecoderEvent.Secret -> s.copy(
            secret = when (val m = e.message) {
                SecretMessage.NoPuzzle -> null
                is SecretMessage.Puzzle -> m.secret
            },
        )
        is DecoderEvent.Sent -> s.copy(pending = s.pending + e.action)
        is DecoderEvent.NotSent -> s.copy(feedback = Feedback(FeedbackKind.NOT_SENT, e.action, "${e.action.ja}: PC に接続していないため送れません", e.now))
        is DecoderEvent.Result -> {
            val p = s.pending.firstOrNull { it.commandId == e.result.commandId }
            if (p == null) {
                s // 自分が待っていない結果（再接続前のものなど）は無視する
            } else {
                val r = e.result
                val text = if (r.accepted) {
                    when (p.action) {
                        DecoderAction.PAGE -> "${(p.page ?: 0) + 1} ページ目を表示"
                        DecoderAction.MARK -> "合図を送りました"
                        DecoderAction.HINT -> "ヒントを受け取りました"
                    }
                } else {
                    "${p.action.ja}: ${r.reason?.ja ?: r.reasonText ?: r.reasonCode ?: "拒否"}"
                }
                s.copy(
                    pending = s.pending - p,
                    feedback = Feedback(if (r.accepted) FeedbackKind.ACCEPTED else FeedbackKind.REJECTED, p.action, text, e.now),
                )
            }
        }
        is DecoderEvent.SessionEnded -> if (s.pending.isEmpty()) {
            s
        } else {
            s.copy(pending = emptyList(), feedback = Feedback(FeedbackKind.LOST, s.pending.last().action, "接続が切れたため結果が分かりません（再送しません）", e.now))
        }
        is DecoderEvent.Tick -> {
            val expired = s.pending.filter { e.now - it.sentAtMs > RESULT_TIMEOUT_MS }
            if (expired.isEmpty()) {
                s
            } else {
                s.copy(pending = s.pending - expired.toSet(), feedback = Feedback(FeedbackKind.TIMEOUT, expired.last().action, "${expired.last().action.ja}: PC の応答がありません", e.now))
            }
        }
    }
}

object DecoderViews {
    /** HUD に渡す公開状態。PC とつながっていないときは「未接続」を表示する。 */
    fun hudPublic(s: DecoderState): PublicState? = if (s.pcLink == PcLink.READY) s.pub else null

    /** 問題が表示中で、ページ・合図・ヒントを送れる状態か。 */
    fun canAct(s: DecoderState): Boolean {
        val pub = s.pub ?: return false
        return s.pcLink == PcLink.READY && pub.puzzleId != null && (pub.phase == Phase.TUTORIAL || pub.phase == Phase.STAGE)
    }

    /**
     * 次に要求するページ。結果待ちのページ要求があればそこを起点にする（連続タップを取りこぼさない）。
     * 秘密を受け取っていなければ null。
     */
    fun nextPage(s: DecoderState, delta: Int): Int? {
        val sec = s.secret ?: return null
        if (sec.puzzleId != s.pub?.puzzleId) return null
        val base = s.pending.lastOrNull { it.action == DecoderAction.PAGE && it.puzzleId == sec.puzzleId }?.page ?: sec.hintPage
        return Math.floorMod(base + delta, sec.pageCount)
    }

    fun hintAvailable(s: DecoderState): Boolean {
        val pub = s.pub ?: return false
        if (!canAct(s)) return false
        // チュートリアルのヒントは数えない（PC と同じ）。上限は PC が最終判断する
        return pub.phase == Phase.TUTORIAL || pub.hintsLeft > 0
    }
}

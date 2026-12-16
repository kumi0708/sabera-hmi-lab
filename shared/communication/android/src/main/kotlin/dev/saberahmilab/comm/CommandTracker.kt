package dev.saberahmilab.comm

import dev.saberahmilab.core.metrics.LatencyStats
import dev.saberahmilab.core.metrics.LatencyWindow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class CommandStatus {
    /** 送信済み、結果待ち。 */
    PENDING,

    /** サーバーが受理した。 */
    ACCEPTED,

    /** サーバーが拒否した（理由あり）。 */
    REJECTED,

    /** 結果が期限内に返らなかった。実行されたかは不明として扱う。 */
    TIMEOUT,

    /** 接続が切れた。再送しない。 */
    LOST,

    /** 未接続で送れなかった。 */
    NOT_SENT,
}

data class CommandRecord(
    val commandId: String,
    val action: String,
    val sessionId: String,
    val sentAtMs: Long,
    val status: CommandStatus,
    val reason: String? = null,
    val appliedRevision: Long? = null,
    val resolvedAtMs: Long? = null,
) {
    val rttMs: Long? get() = resolvedAtMs?.let { it - sentAtMs }
}

/**
 * 命令の要求→結果を追跡する。RTT は同じ端末の単調時刻で測る（PC コマンド応答 p95 の計測用）。
 */
class CommandTracker(
    private val clock: () -> Long,
    private val timeoutMs: Long = 2_000,
    private val historySize: Int = 200,
) {
    private val _records = MutableStateFlow<List<CommandRecord>>(emptyList())

    /** 新しい順。 */
    val records: StateFlow<List<CommandRecord>> = _records.asStateFlow()
    private val rtt = LatencyWindow()

    fun newCommandId(): String = "cmd-" + UUID.randomUUID().toString()

    @Synchronized
    fun sent(commandId: String, action: String, sessionId: String) =
        upsert(CommandRecord(commandId, action, sessionId, clock(), CommandStatus.PENDING))

    @Synchronized
    fun notSent(commandId: String, action: String) =
        upsert(CommandRecord(commandId, action, "", clock(), CommandStatus.NOT_SENT, reason = "未接続", resolvedAtMs = clock()))

    /** command.result（またはアプリ固有の結果）を反映する。知らない ID は無視して false。 */
    @Synchronized
    fun resolve(result: CommandResultPayload): Boolean {
        val rec = _records.value.firstOrNull { it.commandId == result.commandId } ?: return false
        if (rec.status != CommandStatus.PENDING) return false
        val now = clock()
        val done = rec.copy(
            status = if (result.accepted) CommandStatus.ACCEPTED else CommandStatus.REJECTED,
            reason = result.reason,
            appliedRevision = result.appliedRevision,
            resolvedAtMs = now,
        )
        rtt.add(now - rec.sentAtMs)
        upsert(done)
        return true
    }

    /** セッション終了: そのセッションの PENDING を LOST にする（再送しない）。 */
    @Synchronized
    fun sessionEnded(sessionId: String) {
        val now = clock()
        _records.value = _records.value.map {
            if (it.status == CommandStatus.PENDING && it.sessionId == sessionId) {
                it.copy(status = CommandStatus.LOST, reason = "切断（再送しない）", resolvedAtMs = now)
            } else {
                it
            }
        }
    }

    /** 期限切れの PENDING を TIMEOUT にする。定期的に呼ぶ。 */
    @Synchronized
    fun expire() {
        val now = clock()
        _records.value = _records.value.map {
            if (it.status == CommandStatus.PENDING && now - it.sentAtMs > timeoutMs) {
                it.copy(status = CommandStatus.TIMEOUT, reason = "応答なし ${timeoutMs}ms", resolvedAtMs = now)
            } else {
                it
            }
        }
    }

    fun rttStats(): LatencyStats = rtt.snapshot()

    fun pendingCount(): Int = _records.value.count { it.status == CommandStatus.PENDING }

    private fun upsert(rec: CommandRecord) {
        val others = _records.value.filter { it.commandId != rec.commandId }
        _records.value = (listOf(rec) + others).take(historySize)
    }
}

package dev.saberahmilab.core.metrics

/**
 * 直近 N 件の値から p50 / p95 を出す。測定値の出どころ（SIM / LIVE）は呼び出し側でラベルを付ける。
 */
class LatencyWindow(private val capacity: Int = 512) {
    private val values = LongArray(capacity)
    private var count = 0
    private var next = 0

    @Synchronized
    fun add(valueMs: Long) {
        values[next] = valueMs
        next = (next + 1) % capacity
        if (count < capacity) count++
    }

    @Synchronized
    fun snapshot(): LatencyStats {
        if (count == 0) return LatencyStats.Empty
        val sorted = values.copyOf(count).also { it.sort() }
        return LatencyStats(
            count = count,
            p50 = percentile(sorted, 0.50),
            p95 = percentile(sorted, 0.95),
            max = sorted.last(),
        )
    }

    private fun percentile(sorted: LongArray, q: Double): Long {
        // 最近傍順位法: ceil(q * n) 番目
        val rank = kotlin.math.ceil(q * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }
}

data class LatencyStats(val count: Int, val p50: Long, val p95: Long, val max: Long) {
    companion object {
        val Empty = LatencyStats(0, 0, 0, 0)
    }
}

enum class LogCategory { LINK, HUD, INPUT, IMU, BRIDGE, COMMAND, APP, ERROR }

data class LogEntry(
    /** 端末の単調時刻 ms。異なる端末の時刻とは直接比較しない。 */
    val monoMs: Long,
    val category: LogCategory,
    val message: String,
    val fields: Map<String, String> = emptyMap(),
) {
    /** JSONL 1行（外部ライブラリに依存しない最小実装）。 */
    fun toJsonLine(): String {
        val sb = StringBuilder()
        sb.append("{\"monoMs\":").append(monoMs)
        sb.append(",\"category\":\"").append(category.name).append('"')
        sb.append(",\"message\":").append(jsonString(message))
        if (fields.isNotEmpty()) {
            sb.append(",\"fields\":{")
            fields.entries.joinTo(sb, ",") { (k, v) -> "${jsonString(k)}:${jsonString(v)}" }
            sb.append('}')
        }
        return sb.append('}').toString()
    }

    companion object {
        fun jsonString(s: String): String {
            val sb = StringBuilder("\"")
            for (c in s) {
                when {
                    c == '"' -> sb.append("\\\"")
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c == '\r' -> sb.append("\\r")
                    c == '\t' -> sb.append("\\t")
                    c < ' ' -> sb.append(String.format("\\u%04x", c.code))
                    else -> sb.append(c)
                }
            }
            return sb.append('"').toString()
        }
    }
}

/**
 * アプリ内のイベントログ（リングバッファ）。画面表示と JSONL 書き出しに使う。
 */
class EventLog(private val capacity: Int = 2000, private val clock: () -> Long) {
    private val entries = ArrayDeque<LogEntry>()
    private val listeners = mutableListOf<(LogEntry) -> Unit>()

    @Synchronized
    fun log(category: LogCategory, message: String, fields: Map<String, String> = emptyMap()): LogEntry {
        val e = LogEntry(clock(), category, message, fields)
        entries.addLast(e)
        while (entries.size > capacity) entries.removeFirst()
        listeners.toList().forEach { it(e) }
        return e
    }

    @Synchronized
    fun snapshot(): List<LogEntry> = entries.toList()

    @Synchronized
    fun addListener(listener: (LogEntry) -> Unit) {
        listeners += listener
    }

    @Synchronized
    fun removeListener(listener: (LogEntry) -> Unit) {
        listeners -= listener
    }

    fun toJsonLines(): String = snapshot().joinToString("\n") { it.toJsonLine() }
}

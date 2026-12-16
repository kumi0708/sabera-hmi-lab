package dev.saberahmilab.core.metrics

import kotlin.test.Test
import kotlin.test.assertEquals

class MetricsTest {
    @Test
    fun `p50 と p95 を最近傍順位で求める`() {
        val w = LatencyWindow()
        (1L..100L).forEach(w::add)
        val s = w.snapshot()
        assertEquals(50, s.p50)
        assertEquals(95, s.p95)
        assertEquals(100, s.max)
    }

    @Test
    fun `容量を超えたら古い値を捨てる`() {
        val w = LatencyWindow(capacity = 4)
        listOf(1000L, 1, 2, 3, 4).forEach(w::add)
        assertEquals(4, w.snapshot().max)
    }

    @Test
    fun `ログは JSONL で制御文字をエスケープする`() {
        var t = 0L
        val log = EventLog(clock = { t++ })
        log.log(LogCategory.COMMAND, "start \"A\"\n", mapOf("id" to "c1"))
        assertEquals(
            "{\"monoMs\":0,\"category\":\"COMMAND\",\"message\":\"start \\\"A\\\"\\n\",\"fields\":{\"id\":\"c1\"}}",
            log.toJsonLines(),
        )
    }
}

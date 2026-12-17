package dev.saberahmilab.gesturestudio.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GestureRecordTest {

    private fun makeFrames(yaws: List<Float>, pitches: List<Float>? = null): List<GestureFrame> =
        yaws.mapIndexed { i, y ->
            GestureFrame(y, pitches?.getOrNull(i) ?: 0f, i * 50L)
        }

    @Test
    fun resampleProducesCorrectLength() {
        val frames = makeFrames((0 until 60).map { it.toFloat() })
        val r = DtwMatcher.resample(frames)
        assertEquals(DtwMatcher.RESAMPLE_LEN, r.size)
    }

    @Test
    fun resampleStartsAtOrigin() {
        val frames = makeFrames(listOf(10f, 20f, 30f), listOf(5f, 15f, 25f))
        val r = DtwMatcher.resample(frames)
        assertEquals(0f, r[0].first, 0.001f)
        assertEquals(0f, r[0].second, 0.001f)
    }

    @Test
    fun dtwSameSequenceIsZero() {
        val seq = List(DtwMatcher.RESAMPLE_LEN) { i -> (i * 1f) to (i * 0.5f) }
        val d = DtwMatcher.distance(seq, seq)
        assertEquals(0f, d, 0.001f)
    }

    @Test
    fun dtwDifferentSequencesArePositive() {
        val a = List(DtwMatcher.RESAMPLE_LEN) { i -> (i * 1f) to 0f }
        val b = List(DtwMatcher.RESAMPLE_LEN) { i -> (i * -1f) to 0f }
        assertTrue(DtwMatcher.distance(a, b) > 0f)
    }

    @Test
    fun selectTemplatePicksCentralSample() {
        fun rightNod(scale: Float) = GestureSample(
            (0 until 20).map { i -> GestureFrame(i * scale, 0f, i * 50L) }, 0
        )
        val samples = listOf(rightNod(1f), rightNod(1.05f), rightNod(5f))
        val (tmplIdx, _) = DtwMatcher.selectTemplate(samples)
        // 外れ値（index 2）以外が選ばれる
        assertTrue(tmplIdx in 0..1)
    }

    @Test
    fun thresholdUsesDefault() {
        val g = TrainedGesture("x", "X", false, true, emptyList(), 0, withinClassMaxDist = 4f, threshold = 0f)
        assertTrue(DtwMatcher.threshold(g) >= 4f * 1.5f)
    }

    @Test
    fun thresholdUsesCustom() {
        val g = TrainedGesture("x", "X", false, true, emptyList(), 0, withinClassMaxDist = 4f, threshold = 10f)
        assertEquals(10f, DtwMatcher.threshold(g))
    }
}

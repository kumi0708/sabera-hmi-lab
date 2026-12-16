package dev.saberahmilab.core.input

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassGesture
import dev.saberahmilab.core.glass.InputSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GestureFilterTest {
    private fun g(kind: GestureKind, at: Long) = GlassGesture(kind, at, InputSource.SIMULATOR)

    @Test
    fun `チャタリングを捨てる`() {
        val f = GestureFilter(chatterWindowMs = 120)
        val out = listOf(g(GestureKind.TAP, 0), g(GestureKind.TAP, 50), g(GestureKind.TAP, 200)).flatMap(f::accept)
        assertEquals(listOf(0L, 200L), out.map { it.atMs })
    }

    @Test
    fun `種類が違えば間隔が短くても通す`() {
        val f = GestureFilter(chatterWindowMs = 120)
        val out = listOf(g(GestureKind.TAP, 0), g(GestureKind.HOLD, 10)).flatMap(f::accept)
        assertEquals(listOf(GestureKind.TAP, GestureKind.HOLD), out.map { it.kind })
    }

    @Test
    fun `保留モードではダブルタップ直前のシングルタップを捨てる`() {
        val f = GestureFilter(chatterWindowMs = 0, deferTapForDoubleTapMs = 300)
        assertEquals(emptyList(), f.accept(g(GestureKind.TAP, 0)))
        val out = f.accept(g(GestureKind.DOUBLE_TAP, 150))
        assertEquals(listOf(GestureKind.DOUBLE_TAP), out.map { it.kind })
        assertNull(f.nextDeadlineMs())
    }

    @Test
    fun `保留モードで期限を過ぎたシングルタップは確定する`() {
        val f = GestureFilter(chatterWindowMs = 0, deferTapForDoubleTapMs = 300)
        f.accept(g(GestureKind.TAP, 0))
        assertEquals(300L, f.nextDeadlineMs())
        assertEquals(emptyList(), f.flush(299))
        assertEquals(listOf(GestureKind.TAP), f.flush(300).map { it.kind })
    }
}

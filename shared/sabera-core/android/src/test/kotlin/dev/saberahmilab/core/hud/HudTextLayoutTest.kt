package dev.saberahmilab.core.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudTextLayoutTest {
    private val p = GlassFontProfile("test", lineHeightPx = 30, wideAdvancePx = 20, narrowAdvancePx = 10, isMeasured = false)

    @Test
    fun `全角は文字単位で折り返す`() {
        val r = HudTextLayout.layout("あいうえおかきくけこ", widthPx = 100, heightPx = 60, profile = p)
        assertEquals(listOf("あいうえお", "かきくけこ"), r.lines)
        assertFalse(r.overflow)
    }

    @Test
    fun `英単語は単語単位で折り返し 長すぎる語は文字で割る`() {
        val r = HudTextLayout.layout("RUN SPEED ABCDEFGHIJKL", widthPx = 100, heightPx = 120, profile = p)
        assertEquals(listOf("RUN SPEED", "ABCDEFGHIJ", "KL"), r.lines)
    }

    @Test
    fun `高さに入らない行があれば overflow`() {
        val r = HudTextLayout.layout("1\n2\n3", widthPx = 100, heightPx = 70, profile = p)
        assertEquals(2, r.visibleLines)
        assertTrue(r.overflow)
    }

    @Test
    fun `1行に収まるかを判定する`() {
        assertTrue(HudTextLayout.fitsOneLine("75%", 30, p))
        assertFalse(HudTextLayout.fitsOneLine("100%", 30, p))
    }

    @Test
    fun `グリッドの各段は安全余白の内側`() {
        listOf(HudGrid.header, HudGrid.main, HudGrid.footer).forEach { r ->
            val issues = HudValidator.validate(HudScene.of(listOf(r.text(0, "x"))))
            assertTrue(issues.isEmpty(), "$r: $issues")
        }
    }
}

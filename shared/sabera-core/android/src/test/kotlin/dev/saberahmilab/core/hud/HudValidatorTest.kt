package dev.saberahmilab.core.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudValidatorTest {

    @Test
    fun `正しいシーンにはエラーが無い`() {
        val scene = HudScene.of(listOf(HudText(0, 16, 16, 300, 34, "MACHINE LINK")))
        assertFalse(HudValidator.hasErrors(scene))
    }

    @Test
    fun `キャンバス外 id 範囲外 長すぎる本文 空本文はエラー`() {
        val scene = HudScene(
            texts = mapOf(
                0 to HudText(0, 500, 16, 100, 30, "x"),
                8 to HudText(8, 16, 16, 100, 30, "x"),
                1 to HudText(1, 16, 60, 100, 30, "あ".repeat(60)),
                2 to HudText(2, 16, 100, 100, 30, ""),
            ),
        )
        val codes = HudValidator.validate(scene).filter { it.severity == HudIssueSeverity.ERROR }.map { it.code }.toSet()
        assertEquals(setOf("TEXT_OUT_OF_CANVAS", "TEXT_ID_RANGE", "TEXT_TOO_LONG", "TEXT_EMPTY"), codes)
    }

    @Test
    fun `安全余白に入る要素は警告だけ`() {
        val scene = HudScene.of(listOf(HudText(0, 4, 4, 100, 30, "edge")))
        val issues = HudValidator.validate(scene)
        assertTrue(issues.all { it.severity == HudIssueSeverity.WARNING })
        assertTrue(issues.any { it.code == "TEXT_OUTSIDE_SAFE_AREA" })
    }

    @Test
    fun `画像バッファ上限を超えるとエラー`() {
        // 576x340x2 = 391,680 > 380,000
        val img = HudImage(0, 0, 0, 576, 340, ByteArray(576 * 340), "big")
        val codes = HudValidator.validate(HudScene(images = mapOf(0 to img))).map { it.code }
        assertTrue("IMAGE_BUFFER" in codes)
    }

    @Test
    fun `UTF8 切り詰めは文字境界を守り 上限以内に収める`() {
        val s = "温度🌡".repeat(40)
        val fitted = Utf8Text.fit(s, 50)
        assertTrue(fitted.encodeToByteArray().size <= 50)
        assertTrue(fitted.endsWith("…"))
        // サロゲートペアを壊していない
        assertEquals(fitted, String(fitted.encodeToByteArray()))
        assertEquals("short", Utf8Text.fit("short", 50))
    }
}

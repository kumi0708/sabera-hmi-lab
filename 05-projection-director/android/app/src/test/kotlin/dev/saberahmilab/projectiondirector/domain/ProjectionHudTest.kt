package dev.saberahmilab.projectiondirector.domain

import dev.saberahmilab.core.hud.CanvasLimits
import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudValidator
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ProjectionHudTest {
    private fun state(
        corners: List<Pt> = listOf(Pt(0, 0), Pt(1920, 0), Pt(1920, 1080), Pt(0, 1080)),
        w: Int = 1920,
        h: Int = 1080,
        selected: Int = 0,
        locked: Boolean = false,
        blackout: Boolean = false,
        step: StepMode = StepMode.COARSE,
    ) = ProjectionState(
        revision = 1, outputWidth = w, outputHeight = h, corners = corners,
        cornersNorm = corners.map { NormPt(it.x.toDouble() / w, it.y.toDouble() / h) },
        selectedCorner = selected, stepMode = step, stepPx = if (step == StepMode.COARSE) 8 else 1, coarsePx = 8, finePx = 1,
        locked = locked, blackout = blackout, scene = Scene.GRID, params = emptyMap(), canUndo = false, canRedo = false,
        historySize = 0, presets = emptyList(), directorConnected = true, lastRejectText = null,
    )

    private fun errors(sceneTexts: dev.saberahmilab.core.hud.HudScene) =
        HudValidator.validate(sceneTexts).filter { it.severity == HudIssueSeverity.ERROR }

    @Test
    fun `上段にモードと接続 中央に頂点と座標と増分 下段に操作の案内`() {
        val scene = ProjectionHud.compose(state(selected = 2), HudContext(pcReady = true, headArmed = false, notice = null))
        val t = scene.texts.mapValues { it.value.text }
        assertEquals("PROJECTOR  EDIT  PC:OK", t[0])
        assertEquals("頂点 3 右下", t[1])
        assertEquals("X 1920  Y 1080", t[2])
        assertEquals("増分 粗 8px", t[3])
        assertEquals("タップ:次の頂点 ダブル:粗/細 長押し:頭で移動", t[5])
        assertEquals(1, scene.images.size)
        assertEquals(emptyList(), errors(scene))
    }

    @Test
    fun `ロック 暗転 切断 頭で移動中を文字で示す`() {
        val locked = ProjectionHud.compose(state(locked = true, blackout = true), HudContext(true, false, null)).texts
        assertEquals("PROJECTOR  LOCK  暗転  PC:OK", locked[0]!!.text)
        assertEquals("編集ロック中", locked[4]!!.text)
        val off = ProjectionHud.compose(state(), HudContext(false, false, null)).texts
        assertEquals("PROJECTOR  EDIT  PC:--", off[0]!!.text)
        assertEquals("PC 未接続: 調整停止", off[4]!!.text)
        val armed = ProjectionHud.compose(state(), HudContext(true, true, null)).texts
        assertEquals("頭の向きで移動中", armed[4]!!.text)
        assertEquals("長押し:確定  タップ:次の頂点", armed[5]!!.text)
        val none = ProjectionHud.compose(null, HudContext(false, false, null))
        assertEquals(emptyList(), errors(none))
    }

    @Test
    fun `略図の選択頂点は白く 切断中は暗くなる`() {
        val s = state(selected = 1)
        val img = ProjectionHud.thumbnail(s, HudContext(true, false, null))
        val max = img.pixels.maxOf { it.toInt() and 0xFF }
        assertEquals(255, max, "選択中の頂点は最大の明るさ")
        // 選択中の頂点は右上（略図の右上寄り）にある
        val brightest = img.pixels.indices.filter { (img.pixels[it].toInt() and 0xFF) == 255 }
        val avgX = brightest.map { it % img.width }.average()
        val avgY = brightest.map { it / img.width }.average()
        assertTrue(avgX > img.width * 0.7 && avgY < img.height * 0.3, "右上: $avgX,$avgY")
        val dim = ProjectionHud.thumbnail(s, HudContext(false, false, null))
        assertTrue(dim.pixels.maxOf { it.toInt() and 0xFF } < 200)
        assertNotEquals(img.contentKey, dim.contentKey)
    }

    @Test
    fun `いろいろな形と解像度で HUD がキャンバスと文字数の上限に収まる`() {
        val rnd = Random(5)
        val sizes = listOf(1280 to 720, 1280 to 800, 1920 to 1080, 1920 to 1200, 3840 to 2160)
        repeat(300) {
            val (w, h) = sizes[rnd.nextInt(sizes.size)]
            // 範囲外への張り出し（出力の 25% まで）も含める
            val corners = List(4) { Pt(rnd.nextInt(-w / 4, w + w / 4), rnd.nextInt(-h / 4, h + h / 4)) }
            val s = state(corners, w, h, rnd.nextInt(4), rnd.nextBoolean(), rnd.nextBoolean(), StepMode.entries.random(rnd))
            val ctx = HudContext(rnd.nextBoolean(), rnd.nextBoolean(), if (rnd.nextBoolean()) "四角形が不正です（交差・凹み・小さすぎる・範囲外）。直前の形を保ちます" else null)
            val scene = ProjectionHud.compose(s, ctx)
            assertEquals(emptyList(), errors(scene), "w=$w h=$h corners=$corners")
            scene.texts.values.forEach { assertTrue(it.bodyBytes <= CanvasLimits.MAX_TEXT_BODY_BYTES, it.text) }
            val img = scene.images.values.single()
            assertEquals(img.width * img.height, img.pixels.size)
        }
    }
}

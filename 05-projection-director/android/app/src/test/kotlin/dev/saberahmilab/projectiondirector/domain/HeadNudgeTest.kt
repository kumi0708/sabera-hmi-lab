package dev.saberahmilab.projectiondirector.domain

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeadNudgeTest {
    private val c = HeadNudgeConfig()

    @Test
    fun `デッドゾーン内は動かない`() {
        assertEquals(0.0 to 0.0, HeadNudge.velocity(3.9f, -3.9f, 1920, c))
    }

    @Test
    fun `右を向くと右へ 上を向くと上へ 速度は傾きに比例`() {
        val (vx, vy) = HeadNudge.velocity(9f, 0f, 1920, c)
        assertEquals((9 - 4) * 6.0, vx, 1e-9)
        assertEquals(0.0, vy, 1e-9)
        val (_, up) = HeadNudge.velocity(0f, 10f, 1920, c)
        assertTrue(up < 0, "上を向くと y は減る（画面座標は下向き）")
    }

    @Test
    fun `最大速度で頭打ちし 斜めでも速くならない 解像度に比例する`() {
        val (vx, vy) = HeadNudge.velocity(60f, 60f, 1920, c)
        assertEquals(120.0, hypot(vx, vy), 1e-6)
        val (vx4k, _) = HeadNudge.velocity(60f, 0f, 3840, c)
        assertEquals(240.0, vx4k, 1e-6)
    }

    @Test
    fun `反転設定と 時間差の上限`() {
        val inv = c.copy(invertX = true, invertY = true)
        val (vx, vy) = HeadNudge.velocity(10f, 10f, 1920, inv)
        assertTrue(vx < 0 && vy > 0)
        val d = HeadNudge.displacement(100.0 to 0.0, 5_000, c)
        assertEquals(10.0, d.first, 1e-9, "欠落で 5 秒空いても 100ms 分しか動かない")
        assertEquals(0.0 to 0.0, HeadNudge.displacement(100.0 to 50.0, -5, c))
    }
}

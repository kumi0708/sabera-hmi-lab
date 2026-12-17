package dev.saberahmilab.projectiondirector.domain

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * 頭の向きによる頂点の微調整の設定（SPEC: 編集を確定した間だけ、デッドゾーン・レート制限・最大速度付き）。
 * 速度は 1920 幅の出力を基準にし、出力解像度に比例させる。
 *
 * ヨー・ピッチの符号（右・上が正か）は実機で未確認。invertX / invertY で反転できるようにしている。
 */
data class HeadNudgeConfig(
    /** これより小さい傾きは無視する（静止時のふらつき・ドリフト対策）。 */
    val deadzoneDeg: Float = 4f,
    /** デッドゾーンを超えた 1° あたりの速度 px/s（1920 幅基準）。 */
    val gainPxPerDegSec: Float = 6f,
    /** 最大速度 px/s（1920 幅基準）。大きく傾けても急に飛ばない。 */
    val maxPxPerSec: Float = 120f,
    /** PC へ送る最短間隔 ms（その間の移動はまとめて送る）。 */
    val sendIntervalMs: Long = 100,
    /** 1 回の積分に使う最大の時間差 ms（サンプル欠落で一気に動かない）。 */
    val maxDtMs: Long = 100,
    /** 頭で調整する状態の上限 ms。付けっぱなしで意図せず動き続けないよう自動で解除する。 */
    val maxArmedMs: Long = 60_000,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
)

object HeadNudge {
    /**
     * 相対ヨー・ピッチ（リセンターからの角度）を出力画素の速度 px/s にする。
     * 右を向く→右へ、上を向く→上へ（画面座標の y は下向きなので符号を反転）。
     */
    fun velocity(relYawDeg: Float, relPitchDeg: Float, outputWidth: Int, c: HeadNudgeConfig): Pair<Double, Double> {
        val k = outputWidth / 1920.0
        fun axis(deg: Float): Double {
            val over = abs(deg) - c.deadzoneDeg
            if (over <= 0f) return 0.0
            return sign(deg) * over * c.gainPxPerDegSec * k
        }
        // + 0.0 で -0.0 を 0.0 にそろえる
        var vx = axis(relYawDeg) * (if (c.invertX) -1 else 1) + 0.0
        var vy = -axis(relPitchDeg) * (if (c.invertY) -1 else 1) + 0.0
        // 合成速度で最大速度を制限する（斜めでも速くならない）
        val max = c.maxPxPerSec * k
        val n = sqrt(vx * vx + vy * vy)
        if (n > max) {
            vx *= max / n
            vy *= max / n
        }
        return vx to vy
    }

    /** 時間差 dtMs の間の移動量 px。dt は上限で切る。 */
    fun displacement(v: Pair<Double, Double>, dtMs: Long, c: HeadNudgeConfig): Pair<Double, Double> {
        val dt = dtMs.coerceIn(0, c.maxDtMs) / 1000.0
        return v.first * dt to v.second * dt
    }
}

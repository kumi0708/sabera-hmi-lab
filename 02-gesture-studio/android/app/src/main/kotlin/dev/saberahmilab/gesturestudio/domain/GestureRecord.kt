package dev.saberahmilab.gesturestudio.domain

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

// ジェスチャーサンプルの記録と DTW 距離による分類。
// スコアは確率ではなく正規化距離（0 に近いほど一致）。GS-04 の合格条件を参照。

/** IMU 由来の 1 フレーム（ヨー・ピッチ相対角 deg）。 */
data class GestureFrame(val yawDeg: Float, val pitchDeg: Float, val deviceMs: Long)

/** 1 回の記録サンプル（N フレーム）。 */
data class GestureSample(
    val frames: List<GestureFrame>,
    val recordedAtMs: Long,
)

/** 訓練済みジェスチャー。テンプレートは最も中心的なサンプルを選ぶ。 */
data class TrainedGesture(
    val id: String,
    val name: String,
    val isPreset: Boolean,
    val enabled: Boolean,
    val samples: List<GestureSample>,
    /** DTW 距離の中央値（複数サンプルの代表距離）。検出閾値の基準値。 */
    val templateIndex: Int = 0,
    /** テンプレート間の最大ペアワイズ距離（ばらつきの目安）。 */
    val withinClassMaxDist: Float = 0f,
    /** 閾値。0 ならデフォルト（withinClassMaxDist * 1.5）を使う。 */
    val threshold: Float = 0f,
    val cooldownMs: Long = 400,
)

// --- DTW ---

object DtwMatcher {
    /** 再サンプル後のフレーム数。 */
    const val RESAMPLE_LEN = 24

    /**
     * 2 つのシーケンスの DTW 距離を返す。
     * 入力は RESAMPLE_LEN 個の (yaw, pitch) ペア。
     * 戻り値はフレーム数で正規化した平均距離。
     */
    fun distance(a: List<Pair<Float, Float>>, b: List<Pair<Float, Float>>): Float {
        val n = a.size
        val m = b.size
        if (n == 0 || m == 0) return Float.MAX_VALUE
        // DP テーブル
        val dp = Array(n) { FloatArray(m) { Float.MAX_VALUE } }
        dp[0][0] = frameDist(a[0], b[0])
        for (i in 1 until n) dp[i][0] = dp[i - 1][0] + frameDist(a[i], b[0])
        for (j in 1 until m) dp[0][j] = dp[0][j - 1] + frameDist(a[0], b[j])
        for (i in 1 until n) {
            for (j in 1 until m) {
                dp[i][j] = frameDist(a[i], b[j]) + minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
            }
        }
        return dp[n - 1][m - 1] / (n + m).toFloat()
    }

    /** ユークリッド距離（deg 単位）。 */
    private fun frameDist(a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dy = a.first - b.first
        val dp = a.second - b.second
        return sqrt(dy * dy + dp * dp)
    }

    /** サンプルフレームを等間隔に RESAMPLE_LEN 個に再サンプルして正規化する。 */
    fun resample(frames: List<GestureFrame>): List<Pair<Float, Float>> {
        if (frames.isEmpty()) return emptyList()
        if (frames.size == 1) return List(RESAMPLE_LEN) { frames[0].yawDeg to frames[0].pitchDeg }
        val result = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until RESAMPLE_LEN) {
            val t = i.toFloat() / (RESAMPLE_LEN - 1).toFloat()
            val fi = t * (frames.size - 1)
            val lo = fi.toInt().coerceIn(0, frames.size - 2)
            val hi = lo + 1
            val frac = fi - lo
            val y = frames[lo].yawDeg + (frames[hi].yawDeg - frames[lo].yawDeg) * frac
            val p = frames[lo].pitchDeg + (frames[hi].pitchDeg - frames[lo].pitchDeg) * frac
            result.add(y to p)
        }
        // 開始点を原点に正規化
        val y0 = result[0].first
        val p0 = result[0].second
        return result.map { (y, p) -> (y - y0) to (p - p0) }
    }

    /**
     * サンプルセットからテンプレートを選ぶ（他サンプルへの平均距離が最小のもの）。
     * テンプレートインデックスと withinClass 最大距離を返す。
     */
    fun selectTemplate(samples: List<GestureSample>): Pair<Int, Float> {
        if (samples.size <= 1) return 0 to 0f
        val resampled = samples.map { resample(it.frames) }
        var bestIdx = 0
        var bestAvg = Float.MAX_VALUE
        for (i in resampled.indices) {
            var sum = 0f
            var mx = 0f
            for (j in resampled.indices) {
                if (i == j) continue
                val d = distance(resampled[i], resampled[j])
                sum += d
                if (d > mx) mx = d
            }
            val avg = sum / (resampled.size - 1)
            if (avg < bestAvg) {
                bestAvg = avg
                bestIdx = i
            }
        }
        var maxDist = 0f
        val template = resampled[bestIdx]
        for (j in resampled.indices) {
            if (j == bestIdx) continue
            val d = distance(template, resampled[j])
            if (d > maxDist) maxDist = d
        }
        return bestIdx to maxDist
    }

    /** テンプレートとの DTW 距離を返す。 */
    fun matchScore(trained: TrainedGesture, candidate: List<GestureFrame>): Float {
        if (trained.samples.isEmpty()) return Float.MAX_VALUE
        val tmpl = resample(trained.samples[trained.templateIndex].frames)
        val cand = resample(candidate)
        return distance(tmpl, cand)
    }

    /** 閾値を返す（カスタム閾値が設定されていればそちらを使う）。 */
    fun threshold(trained: TrainedGesture): Float =
        if (trained.threshold > 0f) trained.threshold
        else (trained.withinClassMaxDist * 1.5f).coerceAtLeast(4f)
}

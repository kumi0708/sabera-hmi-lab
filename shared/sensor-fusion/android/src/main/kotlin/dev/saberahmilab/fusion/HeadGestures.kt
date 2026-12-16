package dev.saberahmilab.fusion

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class HeadGestureKind {
    /** うなずき（下を向いて戻る）。 */
    NOD,

    /** 首振り（左右に振る）。 */
    SHAKE,
}

data class HeadGesture(val kind: HeadGestureKind, val atDeviceMs: Long, val amplitudeDeg: Float)

data class HeadGestureConfig(
    /** うなずきと判定するピッチ振幅 deg。 */
    val nodAmplitudeDeg: Float = 12f,
    /** 首振りと判定するヨー振幅 deg（片側）。 */
    val shakeAmplitudeDeg: Float = 12f,
    /** 動作全体の最大時間 ms。 */
    val windowMs: Long = 900,
    /** 判定後に次の判定を止める時間 ms（連続誤認識の抑止）。 */
    val cooldownMs: Long = 700,
    /** 主軸以外の振れの許容比率（うなずき中に首を振っていたら除外）。 */
    val crossAxisRatio: Float = 0.6f,
)

/**
 * 相対姿勢の時系列から、うなずき・首振りを検出する FSM。
 * 重大操作を頭部ジェスチャーだけで起動しないこと（MASTER_SPEC 5.1）。確認や候補移動の補助に使う。
 */
class HeadGestureDetector(private val config: HeadGestureConfig = HeadGestureConfig()) {
    private data class Point(val t: Long, val yaw: Float, val pitch: Float)

    private val window = ArrayDeque<Point>()
    private var cooldownUntil = Long.MIN_VALUE

    fun reset() {
        window.clear()
        cooldownUntil = Long.MIN_VALUE
    }

    /** 姿勢を1件取り込み、検出したジェスチャーを返す。STALE の姿勢は捨てて状態を初期化する。 */
    fun accept(pose: HeadPose): HeadGesture? {
        if (!pose.isUsable) {
            window.clear()
            return null
        }
        val t = pose.deviceTimestampMs
        window.addLast(Point(t, pose.relYawDeg, pose.relPitchDeg))
        while (window.isNotEmpty() && t - window.first().t > config.windowMs) window.removeFirst()
        if (t < cooldownUntil || window.size < 3) return null

        val start = window.first()
        val end = window.last()
        var minP = Float.MAX_VALUE
        var maxP = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in window) {
            minP = min(minP, p.pitch - start.pitch); maxP = max(maxP, p.pitch - start.pitch)
            minY = min(minY, p.yaw - start.yaw); maxY = max(maxY, p.yaw - start.yaw)
        }
        val pitchSpan = maxP - minP
        val yawSpan = maxY - minY
        val returnedPitch = abs(end.pitch - start.pitch) < config.nodAmplitudeDeg / 3
        val returnedYaw = abs(end.yaw - start.yaw) < config.shakeAmplitudeDeg / 2

        // うなずき: どちらか一方向へ振幅以上動いて戻る。首振りより縦の動きが優勢。
        val nodPeak = max(abs(minP), abs(maxP))
        if (nodPeak >= config.nodAmplitudeDeg && returnedPitch && yawSpan < pitchSpan * config.crossAxisRatio) {
            return emit(HeadGestureKind.NOD, t, nodPeak)
        }
        // 首振り: 左右両方向へ振幅以上動く。
        if (maxY >= config.shakeAmplitudeDeg && minY <= -config.shakeAmplitudeDeg && returnedYaw &&
            pitchSpan < yawSpan * config.crossAxisRatio
        ) {
            return emit(HeadGestureKind.SHAKE, t, yawSpan / 2)
        }
        return null
    }

    private fun emit(kind: HeadGestureKind, t: Long, amp: Float): HeadGesture {
        cooldownUntil = t + config.cooldownMs
        window.clear()
        return HeadGesture(kind, t, amp)
    }
}

/**
 * 相対ヨーを N 個の候補スロットに割り当てる（ヒステリシス付き）。ML-02 などの選択候補移動に使う。
 * 確定はタップで行い、ここでは候補を動かすだけ。
 */
class YawSlotSelector(
    private val slotCount: Int,
    private val degPerSlot: Float = 14f,
    private val hysteresisDeg: Float = 3f,
) {
    var current: Int = slotCount / 2
        private set

    fun reset(center: Int = slotCount / 2) {
        current = center
    }

    fun update(pose: HeadPose): Int {
        if (!pose.isUsable) return current
        val centerIndex = (slotCount - 1) / 2f
        val target = (pose.relYawDeg / degPerSlot + centerIndex)
        val lower = current - 0.5f - hysteresisDeg / degPerSlot
        val upper = current + 0.5f + hysteresisDeg / degPerSlot
        if (target < lower || target > upper) {
            current = kotlin.math.round(target).toInt().coerceIn(0, slotCount - 1)
        }
        return current
    }
}

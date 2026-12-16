package dev.saberahmilab.fusion

import dev.saberahmilab.core.glass.ImuSample
import kotlin.math.abs
import kotlin.math.sqrt

/** 角度を [-180, 180) に正規化する。 */
fun wrapDeg(deg: Float): Float {
    var d = (deg + 180f) % 360f
    if (d < 0) d += 360f
    return d - 180f
}

enum class PoseValidity {
    /** まだサンプルが無い。 */
    NO_DATA,
    VALID,

    /** 一定時間サンプルが届いていない（センサー欠落）。値を操作に使わない。 */
    STALE,
}

/**
 * 頭部姿勢（相対値）。SDK のピッチ・ヨーはグラス単体の相対推定で、ヨーはドリフトする（MASTER_SPEC 4章）。
 * 絶対方位としては使わない。
 */
data class HeadPose(
    val validity: PoseValidity,
    /** リセンター基準からの相対ヨー deg（右が正かどうかは実機未確認。設定で反転できる）。 */
    val relYawDeg: Float,
    /** リセンター基準からの相対ピッチ deg。 */
    val relPitchDeg: Float,
    /** 補正前の SDK 値。 */
    val rawYawDeg: Float,
    val rawPitchDeg: Float,
    /** バイアス補正後の角速度 deg/s。 */
    val gyroDps: Triple<Float, Float, Float>,
    val stationary: Boolean,
    val deviceTimestampMs: Long,
    val receivedAtMs: Long,
) {
    val isUsable: Boolean get() = validity == PoseValidity.VALID

    companion object {
        val None = HeadPose(PoseValidity.NO_DATA, 0f, 0f, 0f, 0f, Triple(0f, 0f, 0f), false, 0, 0)
    }
}

data class ImuStreamStats(
    val received: Long = 0,
    /** 時刻が戻った・重複したため捨てた数。 */
    val discardedOutOfOrder: Long = 0,
    /** 推定周期の 1.8 倍を超えた間隔の数（グラス側の間引き・BLE 欠落の目安）。 */
    val gaps: Long = 0,
    /** 中央値から求めた推定サンプル周期 ms（SDK 資料に周期の記載が無いため実測する）。 */
    val estimatedIntervalMs: Float? = null,
    /** 静止中に測ったヨードリフト deg/分。 */
    val yawDriftDegPerMin: Float? = null,
    val gyroBiasDps: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
)

data class ImuTrackerConfig(
    /** この時間サンプルが無ければ STALE。 */
    val staleAfterMs: Long = 500,
    /** 静止判定の角速度上限 deg/s（補正後のノルム）。 */
    val stationaryGyroDps: Float = 3f,
    /** 静止判定に必要な継続時間 ms。 */
    val stationaryHoldMs: Long = 800,
    /** ヨーの符号を反転する（実機で向きを確認して設定する）。 */
    val invertYaw: Boolean = false,
    val invertPitch: Boolean = false,
)

/**
 * IMU サンプルを順序検査・欠落検出・バイアス補正・リセンターして HeadPose にする。
 * 生値（raw）と補正値を分けて保持する。時刻は呼び出し側から渡す（決定的にテストするため）。
 */
class ImuTracker(private val config: ImuTrackerConfig = ImuTrackerConfig()) {
    private var last: ImuSample? = null
    private var yaw0 = 0f
    private var pitch0 = 0f
    private var hasCenter = false
    private val intervals = ArrayDeque<Long>()
    private var stats = ImuStreamStats()
    private var stationarySinceMs: Long? = null
    private var stationaryStartYaw = 0f
    private var biasX = 0f
    private var biasY = 0f
    private var biasZ = 0f
    private var biasSamples = 0
    private var pose = HeadPose.None

    val currentStats: ImuStreamStats get() = stats

    /** 現在の向きを正面（相対 0,0）にする。 */
    fun recenter() {
        val l = last ?: return
        yaw0 = l.yawDeg
        pitch0 = l.pitchDeg
        hasCenter = true
        pose = computePose(l, pose.stationary)
    }

    /** サンプルを取り込み、更新後の姿勢を返す。順序が戻ったサンプルは捨てて null を返す。 */
    fun accept(s: ImuSample): HeadPose? {
        val prev = last
        if (prev != null && s.deviceTimestampMs <= prev.deviceTimestampMs) {
            stats = stats.copy(discardedOutOfOrder = stats.discardedOutOfOrder + 1)
            return null
        }
        if (prev != null) trackInterval(s.deviceTimestampMs - prev.deviceTimestampMs)
        last = s
        if (!hasCenter) {
            yaw0 = s.yawDeg
            pitch0 = s.pitchDeg
            hasCenter = true
        }
        val stationary = updateStationary(s)
        stats = stats.copy(received = stats.received + 1)
        pose = computePose(s, stationary)
        return pose
    }

    /** 時刻経過で STALE を反映した姿勢。描画や操作の前に呼ぶ。 */
    fun poseAt(nowMs: Long): HeadPose {
        val l = last ?: return HeadPose.None
        return if (nowMs - l.receivedAtMs > config.staleAfterMs) pose.copy(validity = PoseValidity.STALE) else pose
    }

    private fun computePose(s: ImuSample, stationary: Boolean): HeadPose {
        val ySign = if (config.invertYaw) -1f else 1f
        val pSign = if (config.invertPitch) -1f else 1f
        return HeadPose(
            validity = PoseValidity.VALID,
            relYawDeg = ySign * wrapDeg(s.yawDeg - yaw0),
            relPitchDeg = pSign * wrapDeg(s.pitchDeg - pitch0),
            rawYawDeg = s.yawDeg,
            rawPitchDeg = s.pitchDeg,
            gyroDps = Triple(s.gyroXdps - biasX, s.gyroYdps - biasY, s.gyroZdps - biasZ),
            stationary = stationary,
            deviceTimestampMs = s.deviceTimestampMs,
            receivedAtMs = s.receivedAtMs,
        )
    }

    private fun trackInterval(dt: Long) {
        val median = stats.estimatedIntervalMs
        if (median != null && dt > median * 1.8f) stats = stats.copy(gaps = stats.gaps + 1)
        intervals.addLast(dt)
        while (intervals.size > 64) intervals.removeFirst()
        val sorted = intervals.sorted()
        stats = stats.copy(estimatedIntervalMs = sorted[sorted.size / 2].toFloat())
    }

    private fun updateStationary(s: ImuSample): Boolean {
        val gx = s.gyroXdps - biasX
        val gy = s.gyroYdps - biasY
        val gz = s.gyroZdps - biasZ
        val norm = sqrt(gx * gx + gy * gy + gz * gz)
        if (norm > config.stationaryGyroDps) {
            stationarySinceMs = null
            return false
        }
        val since = stationarySinceMs
        if (since == null) {
            stationarySinceMs = s.deviceTimestampMs
            stationaryStartYaw = s.yawDeg
            return false
        }
        val held = s.deviceTimestampMs - since
        if (held < config.stationaryHoldMs) return false
        // 静止中: ジャイロバイアスを指数移動平均で推定し、ヨーの変化からドリフト率を測る。
        val a = if (biasSamples < 50) 1f / (biasSamples + 1) else 0.02f
        biasX += a * (s.gyroXdps - biasX)
        biasY += a * (s.gyroYdps - biasY)
        biasZ += a * (s.gyroZdps - biasZ)
        biasSamples++
        if (held >= 5_000) {
            val drift = wrapDeg(s.yawDeg - stationaryStartYaw) / (held / 60_000f)
            if (abs(drift) < 120f) stats = stats.copy(yawDriftDegPerMin = drift)
        }
        stats = stats.copy(gyroBiasDps = Triple(biasX, biasY, biasZ))
        return true
    }
}

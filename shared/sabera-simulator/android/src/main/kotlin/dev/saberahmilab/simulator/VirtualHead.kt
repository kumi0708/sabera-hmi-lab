package dev.saberahmilab.simulator

import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.core.glass.InputSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 仮想の頭部。UI のドラッグで目標姿勢を動かし、うなずき・首振りのマクロも再生できる。
 * ノイズとヨードリフトを足して、実機で起きる問題（相対推定のずれ）を再現する。
 * 加速度は重力のみの簡易モデルで、軸の向きは実機と一致する保証が無い（未確認）。
 */
class VirtualHead(seed: Long = 7) {
    private val random = Random(seed)

    @Volatile var targetYawDeg = 0f
    @Volatile var targetPitchDeg = 0f
    @Volatile var noiseDeg = 0.15f
    @Volatile var yawDriftDegPerMin = 1.5f

    private var yaw = 0f
    private var pitch = 0f
    private var drift = 0f
    private var macro: Macro? = null
    private var macroT = 0L

    private enum class Macro(val durationMs: Long) { NOD(600), SHAKE(800) }

    fun nod() { macro = Macro.NOD; macroT = 0 }
    fun shake() { macro = Macro.SHAKE; macroT = 0 }

    fun sample(deviceTimestampMs: Long, receivedAtMs: Long, dtMs: Long): ImuSample {
        var offYaw = 0f
        var offPitch = 0f
        macro?.let { m ->
            val ph = macroT.toDouble() / m.durationMs
            when (m) {
                Macro.NOD -> offPitch = (-20 * sin(PI * ph)).toFloat()
                Macro.SHAKE -> offYaw = (18 * sin(2 * PI * ph)).toFloat()
            }
            macroT += dtMs
            if (macroT > m.durationMs) macro = null
        }
        // 目標へ一次遅れで追従（人の頭の動きの粗い近似）
        val k = (dtMs / 120f).coerceAtMost(1f)
        val prevYaw = yaw
        val prevPitch = pitch
        yaw += (targetYawDeg - yaw) * k
        pitch += (targetPitchDeg - pitch) * k
        drift += yawDriftDegPerMin * dtMs / 60_000f
        val outYaw = yaw + offYaw + drift + noise()
        val outPitch = pitch + offPitch + noise()
        val dt = dtMs / 1000f
        val gyroYaw = (yaw - prevYaw) / dt
        val gyroPitch = (pitch - prevPitch) / dt
        val pr = Math.toRadians(outPitch.toDouble())
        return ImuSample(
            deviceTimestampMs = deviceTimestampMs,
            receivedAtMs = receivedAtMs,
            accelXmg = (1000 * sin(pr)).toInt(),
            accelYmg = 0,
            accelZmg = (1000 * cos(pr)).toInt(),
            gyroXdps = gyroPitch + noise() * 2,
            gyroYdps = noise() * 2,
            gyroZdps = gyroYaw + noise() * 2,
            pitchDeg = outPitch,
            yawDeg = wrap(outYaw),
            source = InputSource.SIMULATOR,
        )
    }

    private fun noise(): Float = (random.nextFloat() * 2 - 1) * noiseDeg

    private fun wrap(d: Float): Float {
        var x = (d + 180f) % 360f
        if (x < 0) x += 360f
        return x - 180f
    }
}

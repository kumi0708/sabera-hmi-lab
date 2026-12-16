package dev.saberahmilab.simulator

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassGesture
import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.core.glass.InputSource

/**
 * 入力の記録（ジェスチャーと IMU）。実機で記録した入力をシミュレーターで再生し、
 * 同じドメインロジックの挙動を再現する。形式は1行1イベントの CSV 風テキスト（依存を増やさないため）。
 *
 * 行形式:
 *   G,<相対ms>,<TAP|DOUBLE_TAP|HOLD>,<source>
 *   I,<相対ms>,<deviceTs>,<ax>,<ay>,<az>,<gx>,<gy>,<gz>,<pitch>,<yaw>,<source>
 */
class InputRecorder(private val clock: () -> Long) {
    private val lines = mutableListOf<String>()
    private var startMs: Long? = null

    val size: Int get() = synchronized(this) { lines.size }

    @Synchronized
    fun gesture(g: GlassGesture) {
        lines += "G,${rel()},${g.kind.name},${g.source.name}"
    }

    @Synchronized
    fun imu(s: ImuSample) {
        lines += "I,${rel()},${s.deviceTimestampMs},${s.accelXmg},${s.accelYmg},${s.accelZmg}," +
            "${s.gyroXdps},${s.gyroYdps},${s.gyroZdps},${s.pitchDeg},${s.yawDeg},${s.source.name}"
    }

    @Synchronized
    fun export(): String = (listOf(HEADER) + lines).joinToString("\n")

    private fun rel(): Long {
        val now = clock()
        val s = startMs ?: now.also { startMs = it }
        return now - s
    }

    companion object {
        const val HEADER = "# sabera-hmi-lab input recording v1"
    }
}

sealed interface RecordedEvent {
    val atMs: Long

    data class Gesture(override val atMs: Long, val kind: GestureKind, val originalSource: InputSource) : RecordedEvent
    data class Imu(override val atMs: Long, val sample: ImuSample) : RecordedEvent
}

object InputRecordingParser {
    /** 解釈できない行は理由付きで返す（黙って捨てない）。 */
    fun parse(text: String): Pair<List<RecordedEvent>, List<String>> {
        val events = mutableListOf<RecordedEvent>()
        val errors = mutableListOf<String>()
        text.lineSequence().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val f = line.split(',')
            try {
                when (f[0]) {
                    "G" -> events += RecordedEvent.Gesture(f[1].toLong(), GestureKind.valueOf(f[2]), InputSource.valueOf(f[3]))
                    "I" -> events += RecordedEvent.Imu(
                        f[1].toLong(),
                        ImuSample(
                            deviceTimestampMs = f[2].toLong(), receivedAtMs = 0,
                            accelXmg = f[3].toInt(), accelYmg = f[4].toInt(), accelZmg = f[5].toInt(),
                            gyroXdps = f[6].toFloat(), gyroYdps = f[7].toFloat(), gyroZdps = f[8].toFloat(),
                            pitchDeg = f[9].toFloat(), yawDeg = f[10].toFloat(), source = InputSource.REPLAY,
                        ),
                    )
                    else -> errors += "${i + 1}行目: 種別 ${f[0]} は不明です"
                }
            } catch (e: Exception) {
                errors += "${i + 1}行目: ${e.javaClass.simpleName}"
            }
        }
        return events.sortedBy { it.atMs } to errors
    }
}

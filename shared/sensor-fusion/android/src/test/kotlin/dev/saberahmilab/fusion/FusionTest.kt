package dev.saberahmilab.fusion

import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.core.glass.InputSource
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FusionTest {
    private fun sample(t: Long, yaw: Float = 0f, pitch: Float = 0f, gz: Float = 0f, recv: Long = t) = ImuSample(
        deviceTimestampMs = t, receivedAtMs = recv,
        accelXmg = 0, accelYmg = 0, accelZmg = 1000,
        gyroXdps = 0f, gyroYdps = 0f, gyroZdps = gz,
        pitchDeg = pitch, yawDeg = yaw, source = InputSource.SIMULATOR,
    )

    @Test
    fun `角度の正規化は 180 をまたいでも連続`() {
        assertEquals(-170f, wrapDeg(190f))
        assertEquals(170f, wrapDeg(-190f))
        assertEquals(-180f, wrapDeg(180f))
    }

    @Test
    fun `リセンターで相対角が 0 になり ヨーの境界をまたいでも正しい`() {
        val tr = ImuTracker()
        tr.accept(sample(0, yaw = 175f))
        tr.recenter()
        val p = assertNotNull(tr.accept(sample(20, yaw = -175f)))
        assertEquals(10f, p.relYawDeg, 0.001f)
    }

    @Test
    fun `時刻が戻ったサンプルは捨てる`() {
        val tr = ImuTracker()
        tr.accept(sample(100))
        assertNull(tr.accept(sample(100)))
        assertNull(tr.accept(sample(90)))
        assertEquals(2, tr.currentStats.discardedOutOfOrder)
    }

    @Test
    fun `周期を推定し 欠落を数える`() {
        val tr = ImuTracker()
        var t = 0L
        repeat(30) { tr.accept(sample(t)); t += 20 }
        tr.accept(sample(t + 100)) // 120ms の穴
        assertEquals(20f, tr.currentStats.estimatedIntervalMs)
        assertEquals(1, tr.currentStats.gaps)
    }

    @Test
    fun `サンプルが途絶えたら STALE で操作に使えない`() {
        val tr = ImuTracker(ImuTrackerConfig(staleAfterMs = 500))
        tr.accept(sample(0, recv = 1_000))
        assertTrue(tr.poseAt(1_400).isUsable)
        assertEquals(PoseValidity.STALE, tr.poseAt(1_600).validity)
        assertEquals(PoseValidity.NO_DATA, ImuTracker().poseAt(0).validity)
    }

    @Test
    fun `静止中にジャイロバイアスを推定し補正する`() {
        val tr = ImuTracker()
        var t = 0L
        repeat(200) { tr.accept(sample(t, gz = 1.5f)); t += 20 }
        assertEquals(1.5f, tr.currentStats.gyroBiasDps.third, 0.05f)
        val p = assertNotNull(tr.accept(sample(t, gz = 1.5f)))
        assertEquals(0f, p.gyroDps.third, 0.05f)
        assertTrue(p.stationary)
    }

    @Test
    fun `静止中のヨー変化からドリフト率を測る`() {
        val tr = ImuTracker()
        var t = 0L
        // 6 秒で 0.6 度 = 6 度/分
        repeat(301) { i -> tr.accept(sample(t, yaw = i * 0.002f)); t += 20 }
        val drift = assertNotNull(tr.currentStats.yawDriftDegPerMin)
        assertEquals(6f, drift, 0.6f)
    }

    private fun feed(det: HeadGestureDetector, tracker: ImuTracker, yawOf: (Long) -> Float, pitchOf: (Long) -> Float, durationMs: Long): List<HeadGesture> {
        val out = mutableListOf<HeadGesture>()
        var t = 1_000L
        val end = t + durationMs
        while (t <= end) {
            tracker.accept(sample(t, yaw = yawOf(t - 1_000), pitch = pitchOf(t - 1_000), gz = 50f))?.let { p ->
                det.accept(p)?.let(out::add)
            }
            t += 20
        }
        return out
    }

    @Test
    fun `うなずきを1回だけ検出する`() {
        val det = HeadGestureDetector()
        val tr = ImuTracker()
        tr.accept(sample(980)); tr.recenter()
        val out = feed(det, tr, { 0f }, { t -> if (t < 600) (-20 * sin(PI * t / 600)).toFloat() else 0f }, 1_500)
        assertEquals(listOf(HeadGestureKind.NOD), out.map { it.kind })
    }

    @Test
    fun `首振りを検出し うなずきと取り違えない`() {
        val det = HeadGestureDetector()
        val tr = ImuTracker()
        tr.accept(sample(980)); tr.recenter()
        val out = feed(det, tr, { t -> if (t < 800) (18 * sin(2 * PI * t / 800)).toFloat() else 0f }, { 0f }, 1_500)
        assertEquals(listOf(HeadGestureKind.SHAKE), out.map { it.kind })
    }

    @Test
    fun `小さな揺れは検出しない`() {
        val det = HeadGestureDetector()
        val tr = ImuTracker()
        tr.accept(sample(980)); tr.recenter()
        val out = feed(det, tr, { t -> (4 * sin(2 * PI * t / 500)).toFloat() }, { t -> (5 * sin(2 * PI * t / 700)).toFloat() }, 5_000)
        assertTrue(out.isEmpty())
    }

    @Test
    fun `ヨーのスロット選択はヒステリシスで境界のばたつきを抑える`() {
        val sel = YawSlotSelector(slotCount = 3, degPerSlot = 14f, hysteresisDeg = 3f)
        fun pose(yaw: Float) = HeadPose.None.copy(validity = PoseValidity.VALID, relYawDeg = yaw)
        assertEquals(1, sel.update(pose(0f)))
        assertEquals(1, sel.update(pose(8f)))   // 境界 7 度を越えたがヒステリシス内
        assertEquals(2, sel.update(pose(11f)))
        assertEquals(2, sel.update(pose(5f)))   // 戻りもヒステリシス内
        assertEquals(1, sel.update(pose(2f)))
        assertEquals(1, sel.update(HeadPose.None)) // 無効な姿勢では動かさない
    }
}

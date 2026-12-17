package dev.saberahmilab.gesturestudio.domain

import dev.saberahmilab.fusion.HeadPose
import dev.saberahmilab.fusion.PoseValidity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GestureEngineTest {

    // ---- ヘルパー ----

    private fun makePose(
        yaw: Float = 0f, pitch: Float = 0f,
        stationary: Boolean = false, ts: Long = 0
    ) = HeadPose(
        validity = PoseValidity.VALID,
        relYawDeg = yaw, relPitchDeg = pitch,
        rawYawDeg = yaw, rawPitchDeg = pitch,
        gyroDps = Triple(0f, 0f, 0f),
        stationary = stationary,
        deviceTimestampMs = ts,
        receivedAtMs = ts,
    )

    private fun stationaryPose(ts: Long) = makePose(stationary = true, ts = ts)

    private fun driveCalibration(engine: GestureEngine, durationMs: Long, startMs: Long = 0): Long {
        var t = startMs
        while (t - startMs < durationMs) {
            engine.acceptPose(stationaryPose(t), t)
            t += 50
        }
        return t
    }

    // ---- 校正テスト ----

    @Test
    fun calibrationReadyAfter3Seconds() {
        val engine = GestureEngine(GestureEngineConfig(calibrationSecs = 3f))
        engine.startCalibrate(0)
        assertEquals(EngineState.CALIBRATING, engine.status(0).state)
        driveCalibration(engine, 3100)
        assertEquals(EngineState.READY, engine.status(3100).state)
    }

    @Test
    fun calibrationResetsOnMovement() {
        val engine = GestureEngine(GestureEngineConfig(calibrationSecs = 3f))
        engine.startCalibrate(0)
        driveCalibration(engine, 2000)
        // 動作（非静止）
        engine.acceptPose(makePose(yaw = 20f, stationary = false, ts = 2100), 2100)
        // 再び静止
        val endMs = driveCalibration(engine, 3100, startMs = 2200)
        assertEquals(EngineState.READY, engine.status(endMs).state)
    }

    // ---- 記録テスト ----

    @Test
    fun recordAndSave5Samples() {
        val engine = GestureEngine(GestureEngineConfig(calibrationSecs = 1f))
        engine.startCalibrate(0)
        driveCalibration(engine, 1100)

        engine.startRecord("custom1", 1200)
        assertEquals(EngineState.RECORDING, engine.status(1200).state)

        var t = 1200L
        repeat(5) {
            repeat(5) {
                engine.acceptPose(makePose(yaw = (it * 5).toFloat(), ts = t), t)
                t += 50
            }
            repeat(13) {
                engine.acceptPose(stationaryPose(t), t)
                t += 50
            }
        }
        engine.stopRecord()
        assertEquals(EngineState.VALIDATING, engine.status(t).state)
        assertTrue(engine.saveGesture())
        assertEquals(EngineState.READY, engine.status(t).state)
    }

    @Test
    fun saveGestureFailsWithTooFewSamples() {
        val engine = GestureEngine()
        engine.startRecord("g1", 0)
        engine.stopRecord()
        assertEquals(false, engine.saveGesture())
    }

    // ---- ARMED / DISARM ----

    @Test
    fun armDisarmReturnsToReady() {
        val engine = GestureEngine()
        engine.arm()
        assertEquals(EngineState.ARMED, engine.status(0).state)
        engine.disarm()
        assertEquals(EngineState.READY, engine.status(0).state)
    }

    @Test
    fun pauseAndResume() {
        val engine = GestureEngine()
        engine.arm()
        engine.pause()
        assertEquals(EngineState.PAUSED, engine.status(0).state)
        engine.resume()
        assertEquals(EngineState.ARMED, engine.status(0).state)
    }

    // ---- プリセット検出 ----

    @Test
    fun tiltRightDetected() {
        val engine = GestureEngine(GestureEngineConfig(tiltThresholdDeg = 15f))
        engine.arm()
        val notDetected = engine.acceptPose(makePose(yaw = 10f, ts = 0), 0)
        assertNull(notDetected)
        val detected = engine.acceptPose(makePose(yaw = 20f, ts = 100), 100)
        assertNotNull(detected)
        assertEquals(PresetKind.TILT_RIGHT.id, detected.gestureId)
    }

    @Test
    fun tiltLeftDetected() {
        val engine = GestureEngine(GestureEngineConfig(tiltThresholdDeg = 15f))
        engine.arm()
        val detected = engine.acceptPose(makePose(yaw = -20f, ts = 0), 0)
        assertNotNull(detected)
        assertEquals(PresetKind.TILT_LEFT.id, detected.gestureId)
    }

    @Test
    fun disabledGestureNotDetected() {
        val engine = GestureEngine(GestureEngineConfig(tiltThresholdDeg = 15f))
        engine.setEnabled(PresetKind.TILT_RIGHT.id, false)
        engine.arm()
        val det = engine.acceptPose(makePose(yaw = 20f, ts = 0), 0)
        assertNull(det)
    }

    @Test
    fun stalePoseNotDetected() {
        val engine = GestureEngine()
        engine.arm()
        val stalePose = HeadPose(PoseValidity.STALE, 20f, 0f, 20f, 0f, Triple(0f,0f,0f), false, 0, 0)
        val det = engine.acceptPose(stalePose, 0)
        assertNull(det)
    }
}

package dev.saberahmilab.gesturestudio.domain

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GestureHudTest {

    private fun makeStatus(state: EngineState, lastDetected: LastDetected? = null) = EngineStatus(
        state = state,
        calibration = null,
        recordingGestureId = null,
        recordedCount = 0,
        lastDetected = lastDetected,
        gestures = emptyList(),
        candidate = null,
        candidateScore = -1f,
    )

    @Test
    fun armedStateBuildsScene() {
        val scene = GestureHud.build(makeStatus(EngineState.ARMED), null, 0)
        assertNotNull(scene)
        assertTrue(scene.texts.isNotEmpty())
    }

    @Test
    fun text0PresentForAllStates() {
        for (s in EngineState.entries) {
            val scene = GestureHud.build(makeStatus(s), null, 0)
            assertNotNull(scene.texts[0], "id=0 missing for state $s")
        }
    }

    @Test
    fun calibratingShowsProgressText() {
        val scene = GestureHud.build(makeStatus(EngineState.CALIBRATING), null, 0)
        val t3 = scene.texts[3]
        assertNotNull(t3)
        assertTrue(t3.text.contains("校正"))
    }

    @Test
    fun armedWithFiredShowsFiredInBinding() {
        val det = LastDetected("nod", 0.1f, 400, "cal1")
        val binding = MappingBinding("nod", MappingTarget.PC_KEY, action = "Space")
        val scene = GestureHud.build(makeStatus(EngineState.ARMED, det), binding, 0)
        val t2 = scene.texts[2]
        assertNotNull(t2)
        assertTrue(t2.text.contains("FIRED"))
    }
}

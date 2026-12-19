package dev.saberahmilab.hiddenworld.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassAudioGateTest {
    @Test fun ignoredPipeDoesNotAuthorizeRecognition() {
        val gate = GlassAudioGate(0)
        gate.written(6400)
        gate.observe(6400, 500)
        assertFalse(gate.accepts(500))
        assertTrue(gate.stalled(3500))
    }

    @Test fun checksConsumptionAndFreshnessPerUtterance() {
        val gate = GlassAudioGate(100)
        gate.written(640 * 6)
        gate.observe(1280, 200)
        assertFalse(gate.accepts(200))
        gate.observe(640, 250)
        assertTrue(gate.accepts(250))
        gate.written(640)
        gate.observe(1280, 3500)
        assertFalse(gate.accepts(3750))
        assertFalse(GlassAudioGate(3750).accepts(3750))
    }
}

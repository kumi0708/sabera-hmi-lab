package dev.saberahmilab.vjconductor

import dev.saberahmilab.vjconductor.domain.InputLock
import dev.saberahmilab.vjconductor.domain.VjEngine
import dev.saberahmilab.vjconductor.domain.VjHud
import dev.saberahmilab.vjconductor.domain.VjScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VjEngineTest {

    @Test
    fun initialSceneIsParticles() {
        val engine = VjEngine()
        assertEquals(VjScene.PARTICLES, engine.currentScene)
    }

    @Test
    fun initialBpmIs120() {
        val engine = VjEngine()
        assertEquals(120f, engine.bpm, 0.01f)
    }

    @Test
    fun initialLockIsUnlocked() {
        val engine = VjEngine()
        assertEquals(InputLock.UNLOCKED, engine.inputLock)
    }

    @Test
    fun imuUpdateChangesParams() {
        val engine = VjEngine()
        // EMAスムージングがあるため、繰り返し更新してパラメータが動くことを確認する
        repeat(20) { engine.updateFromImu(yawDeg = 45f, pitchDeg = 30f, rollDeg = 0f) }
        assertNotEquals(0.5f, engine.currentParams.intensity, 0.05f)
    }

    @Test
    fun deadzoneIgnoresSmallMovement() {
        val engine = VjEngine()
        val before = engine.currentParams.intensity
        engine.updateFromImu(yawDeg = 2f, pitchDeg = 0f, rollDeg = 0f)
        assertEquals(before, engine.currentParams.intensity, 0.02f)
    }

    @Test
    fun triggerTransitionAdvancesScene() {
        val engine = VjEngine()
        engine.cueScene(VjScene.RIPPLE)
        engine.triggerTransition()
        assertEquals(VjScene.RIPPLE, engine.currentScene)
    }

    @Test
    fun toggleLockSwitchesState() {
        val engine = VjEngine()
        assertEquals(InputLock.UNLOCKED, engine.inputLock)
        engine.toggleLock()
        assertEquals(InputLock.LOCKED, engine.inputLock)
        engine.toggleLock()
        assertEquals(InputLock.UNLOCKED, engine.inputLock)
    }

    @Test
    fun lockedEngineIgnoresImu() {
        val engine = VjEngine()
        engine.toggleLock()
        val before = engine.currentParams.intensity
        engine.updateFromImu(90f, 90f, 90f)
        assertEquals(before, engine.currentParams.intensity, 0.001f)
    }

    @Test
    fun tapTempoUpdatesBpm() {
        val engine = VjEngine()
        val t = 0L
        engine.tapBeat(t)
        engine.tapBeat(t + 500)
        engine.tapBeat(t + 1000)
        assertTrue(engine.bpm in 110f..130f)
    }

    @Test
    fun controlPayloadHasRequiredFields() {
        val engine = VjEngine()
        val payload = engine.controlPayload()
        assertTrue(payload.containsKey("scene"))
        assertTrue(payload.containsKey("bpm"))
        assertTrue(payload.containsKey("intensity"))
        assertTrue(payload.containsKey("speed"))
        assertTrue(payload.containsKey("transitionMode"))
    }

    @Test
    fun hudBuildReturnsSeven() {
        val engine = VjEngine()
        val hud = VjHud.build(
            engine.currentScene, engine.nextScene, engine.bpm,
            engine.currentParams, engine.inputLock, engine.beatCountForDisplay(),
        )
        assertEquals(7, hud.texts.size)
    }

    @Test
    fun hudIdleReturnsSeven() {
        val hud = VjHud.idle()
        assertEquals(7, hud.texts.size)
    }

    @Test
    fun resetRestoresDefaults() {
        val engine = VjEngine()
        engine.setBpm(160f)
        engine.toggleLock()
        engine.reset()
        assertEquals(120f, engine.bpm, 0.01f)
        assertEquals(InputLock.UNLOCKED, engine.inputLock)
        assertEquals(VjScene.PARTICLES, engine.currentScene)
    }
}

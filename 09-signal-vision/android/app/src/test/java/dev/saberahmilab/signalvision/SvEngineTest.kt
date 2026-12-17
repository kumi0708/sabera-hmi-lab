package dev.saberahmilab.signalvision

import dev.saberahmilab.signalvision.domain.FaultKind
import dev.saberahmilab.signalvision.domain.FreshnessState
import dev.saberahmilab.signalvision.domain.SignalFrame
import dev.saberahmilab.signalvision.domain.SignalPhase
import dev.saberahmilab.signalvision.domain.SourceMode
import dev.saberahmilab.signalvision.domain.SvEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SvEngineTest {
    private lateinit var engine: SvEngine
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        engine = SvEngine()
    }

    private fun frame(
        id: String = "f1",
        intersectionId: String = "i1",
        phase: SignalPhase = SignalPhase.GREEN,
        ts: Long = now,
        received: Long = now,
    ) = SignalFrame(id, intersectionId, phase, ts, received, SourceMode.SIM)

    @Test
    fun initialStateNoSource() {
        engine.updateFreshness(now)
        assertEquals(FreshnessState.NO_SOURCE, engine.freshnessState)
    }

    @Test
    fun receiveFrameStoresByIntersectionId() {
        engine.receiveFrame(frame(), now)
        assertEquals(1, engine.frames.size)
        assertNotNull(engine.frames["i1"])
    }

    @Test
    fun freshFrameIsMarkedFresh() {
        engine.receiveFrame(frame(received = now), now)
        engine.updateFreshness(now)
        assertEquals(FreshnessState.FRESH, engine.freshnessState)
    }

    @Test
    fun oldFrameIsMarkedStale() {
        engine.receiveFrame(frame(received = now - 10_000), now)
        engine.updateFreshness(now)
        assertEquals(FreshnessState.STALE, engine.freshnessState)
    }

    @Test
    fun unknownPhaseIsInvalid() {
        engine.receiveFrame(frame(phase = SignalPhase.UNKNOWN), now)
        engine.updateFreshness(now)
        assertEquals(FreshnessState.INVALID, engine.freshnessState)
    }

    @Test
    fun dropFaultPreventsStorage() {
        engine.setFault(FaultKind.DROP)
        val result = engine.receiveFrame(frame(), now)
        assertFalse(result)
        assertTrue(engine.frames.isEmpty())
    }

    @Test
    fun wrongIdFaultChangesIntersectionId() {
        engine.setFault(FaultKind.WRONG_ID)
        engine.receiveFrame(frame(intersectionId = "real"), now)
        assertNull(engine.frames["real"])
        assertNotNull(engine.frames["FAULT_real"])
    }

    @Test
    fun selectIntersectionFiltersSelectedFrame() {
        engine.receiveFrame(frame(intersectionId = "i1"), now)
        engine.receiveFrame(frame(id = "f2", intersectionId = "i2"), now)
        engine.selectIntersection("i1")
        assertEquals("i1", engine.selectedFrame?.intersectionId)
    }

    @Test
    fun ageMsReturnsElapsedTime() {
        engine.receiveFrame(frame(received = now - 2_000), now)
        val age = engine.ageMs(now)
        assertEquals(2_000L, age)
    }

    @Test
    fun ageMsMinusOneWhenNoFrames() {
        assertEquals(-1L, engine.ageMs(now))
    }

    @Test
    fun injectPayloadHasFaultKind() {
        val payload = engine.injectPayload(FaultKind.DELAY)
        assertEquals("DELAY", payload["faultKind"].toString().trim('"'))
    }

    @Test
    fun simNextFrameHasSimSource() {
        val f = engine.simNextFrame("i1", SignalPhase.RED, now)
        assertEquals(SourceMode.SIM, f.sourceMode)
        assertEquals(SignalPhase.RED, f.phase)
    }
}

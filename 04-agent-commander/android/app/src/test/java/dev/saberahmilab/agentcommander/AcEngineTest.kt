package dev.saberahmilab.agentcommander

import dev.saberahmilab.agentcommander.domain.AcEngine
import dev.saberahmilab.agentcommander.domain.ReviewRequest
import dev.saberahmilab.agentcommander.domain.RiskClass
import dev.saberahmilab.agentcommander.domain.WorkflowPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AcEngineTest {
    private lateinit var engine: AcEngine
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        engine = AcEngine()
    }

    @Test
    fun applyEventAddsSession() {
        engine.applyEvent("e1", "s1", "auth", WorkflowPhase.IMPLEMENT, now)
        assertEquals(1, engine.sessions.size)
        assertEquals("auth", engine.sessions[0].name)
    }

    @Test
    fun deduplicateEventById() {
        engine.applyEvent("e1", "s1", "auth", WorkflowPhase.IMPLEMENT, now)
        engine.applyEvent("e1", "s1", "auth-v2", WorkflowPhase.TEST, now + 1_000)
        assertEquals("auth", engine.sessions[0].name) // 重複は無視
    }

    @Test
    fun ignoreLaterEventWithOlderTimestamp() {
        engine.applyEvent("e1", "s1", "auth", WorkflowPhase.IMPLEMENT, now)
        engine.applyEvent("e2", "s1", "auth-old", WorkflowPhase.PLAN, now - 1_000)
        assertEquals(WorkflowPhase.IMPLEMENT, engine.sessions[0].phase)
    }

    @Test
    fun acceptNewerEventForSameSession() {
        engine.applyEvent("e1", "s1", "auth", WorkflowPhase.IMPLEMENT, now)
        engine.applyEvent("e2", "s1", "auth", WorkflowPhase.TEST, now + 1_000)
        assertEquals(WorkflowPhase.TEST, engine.sessions[0].phase)
    }

    @Test
    fun addReviewRequest() {
        val req = ReviewRequest("r1", "s1", RiskClass.HIGH, "大きな変更", 10, now + 3_600_000)
        engine.addReviewRequest(req)
        assertEquals(1, engine.pendingReviewCount)
    }

    @Test
    fun deduplicateReviewRequest() {
        val req = ReviewRequest("r1", "s1", RiskClass.HIGH, "大きな変更", 10, now + 3_600_000)
        engine.addReviewRequest(req)
        engine.addReviewRequest(req.copy(summary = "別の要約"))
        assertEquals(1, engine.reviews.size)
        assertEquals("大きな変更", engine.reviews[0].summary)
    }

    @Test
    fun acknowledgeReviewUpdatesState() {
        val req = ReviewRequest("r1", "s1", RiskClass.LOW, "小変更", 1, now + 3_600_000)
        engine.addReviewRequest(req)
        val result = engine.acknowledgeReview("r1", now)
        assertTrue(result)
        assertEquals(0, engine.pendingReviewCount) // 確認済みは pending から除外
    }

    @Test
    fun acknowledgeExpiredReviewReturnsFalse() {
        val req = ReviewRequest("r1", "s1", RiskClass.LOW, "小変更", 1, now - 1)
        engine.addReviewRequest(req)
        val result = engine.acknowledgeReview("r1", now)
        assertFalse(result)
    }

    @Test
    fun pruneExpiredRemovesExpiredUnacknowledged() {
        val req = ReviewRequest("r1", "s1", RiskClass.LOW, "小変更", 1, now - 1)
        engine.addReviewRequest(req)
        engine.pruneExpired(now)
        assertEquals(0, engine.reviews.size)
    }

    @Test
    fun sessionLookup() {
        engine.applyEvent("e1", "s1", "auth", WorkflowPhase.IMPLEMENT, now)
        assertNull(engine.session("unknown"))
        assertEquals("auth", engine.session("s1")?.name)
    }

    @Test
    fun sessionsSortedByTimestampDescending() {
        engine.applyEvent("e1", "s1", "old", WorkflowPhase.PLAN, now - 1_000)
        engine.applyEvent("e2", "s2", "new", WorkflowPhase.TEST, now)
        assertEquals("new", engine.sessions[0].name)
    }

    @Test
    fun loadDemoPopulatesData() {
        engine.loadDemo(now)
        assertTrue(engine.sessions.size >= 3)
        assertTrue(engine.pendingReviewCount >= 1)
    }

    @Test
    fun reviewNotePayloadHasRequiredFields() {
        val payload = engine.reviewNotePayload("r1", "acknowledged")
        assertEquals("r1", payload["requestId"]?.toString()?.trim('"'))
        assertEquals("acknowledged", payload["decision"]?.toString()?.trim('"'))
    }
}

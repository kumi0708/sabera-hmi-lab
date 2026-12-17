package dev.saberahmilab.agentcommander

import dev.saberahmilab.agentcommander.domain.AcProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AcProtocolTest {
    @Test
    fun bridgeUrlFormat() {
        assertEquals("ws://127.0.0.1:8708/bridge", AcProtocol.bridgeUrl(8708))
    }

    @Test
    fun defaultPortValue() {
        assertEquals(8708, AcProtocol.DEFAULT_PORT)
    }

    @Test
    fun appIdValue() {
        assertEquals("agentcommander", AcProtocol.APP_ID)
    }

    @Test
    fun messageTypeConstants() {
        assertTrue(AcProtocol.T_AGENT_EVENT.startsWith("agent."))
        assertTrue(AcProtocol.T_REVIEW_REQUEST.startsWith("review."))
        assertTrue(AcProtocol.T_REVIEW_NOTE.startsWith("review."))
    }
}

package dev.saberahmilab.signalvision

import dev.saberahmilab.signalvision.domain.SvProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SvProtocolTest {
    @Test
    fun bridgeUrlFormat() {
        assertEquals("ws://127.0.0.1:8710/bridge", SvProtocol.bridgeUrl(8710))
    }

    @Test
    fun defaultPortValue() {
        assertEquals(8710, SvProtocol.DEFAULT_PORT)
    }

    @Test
    fun appIdValue() {
        assertEquals("signalvision", SvProtocol.APP_ID)
    }

    @Test
    fun messageTypeConstants() {
        assertTrue(SvProtocol.T_SIGNAL_FRAME.startsWith("signal."))
        assertTrue(SvProtocol.T_SIGNAL_INJECT.startsWith("signal."))
        assertTrue(SvProtocol.T_SIGNAL_MODE.startsWith("signal."))
    }
}

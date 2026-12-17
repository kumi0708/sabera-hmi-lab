package dev.saberahmilab.urbanexplorer

import dev.saberahmilab.urbanexplorer.domain.UeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UeProtocolTest {
    @Test
    fun bridgeUrlFormat() {
        assertEquals("ws://127.0.0.1:8709/bridge", UeProtocol.bridgeUrl(8709))
    }

    @Test
    fun defaultPortValue() {
        assertEquals(8709, UeProtocol.DEFAULT_PORT)
    }

    @Test
    fun appIdValue() {
        assertEquals("urbanexplorer", UeProtocol.APP_ID)
    }

    @Test
    fun messageTypeConstants() {
        assertTrue(UeProtocol.T_URBAN_SELECTION.startsWith("urban."))
        assertTrue(UeProtocol.T_URBAN_STATS.startsWith("urban."))
    }
}

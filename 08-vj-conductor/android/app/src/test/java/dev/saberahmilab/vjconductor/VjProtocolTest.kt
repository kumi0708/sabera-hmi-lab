package dev.saberahmilab.vjconductor

import dev.saberahmilab.vjconductor.domain.VjProtocol
import dev.saberahmilab.vjconductor.domain.VjScene
import dev.saberahmilab.vjconductor.domain.TransitionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VjProtocolTest {

    @Test
    fun defaultPort() {
        assertEquals(8707, VjProtocol.DEFAULT_PORT)
    }

    @Test
    fun bridgeUrl() {
        assertEquals("ws://127.0.0.1:8707/bridge", VjProtocol.bridgeUrl(8707))
    }

    @Test
    fun sceneCount() {
        assertEquals(5, VjScene.entries.size)
    }

    @Test
    fun sceneIds() {
        val ids = VjScene.entries.map { it.id }
        assertTrue(ids.contains("particles"))
        assertTrue(ids.contains("ripple"))
        assertTrue(ids.contains("tunnel"))
        assertTrue(ids.contains("fluid"))
        assertTrue(ids.contains("dot_grid"))
    }

    @Test
    fun transitionModeCount() {
        assertEquals(3, TransitionMode.entries.size)
    }

    @Test
    fun messageTypes() {
        assertEquals("vj.control", VjProtocol.T_CONTROL)
        assertEquals("vj.trigger", VjProtocol.T_TRIGGER)
        assertEquals("vj.state", VjProtocol.T_STATE)
    }
}

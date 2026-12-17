package dev.saberahmilab.gesturestudio.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class GsProtocolTest {

    @Test
    fun sixPresets() {
        assertEquals(6, PresetKind.entries.size)
    }

    @Test
    fun mappingTargetIds() {
        assertEquals("pc_key",  MappingTarget.PC_KEY.id)
        assertEquals("local",   MappingTarget.LOCAL.id)
        assertEquals("osc",     MappingTarget.OSC.id)
        assertEquals("none",    MappingTarget.NONE.id)
    }

    @Test
    fun defaultPort() {
        assertEquals(8704, GsProtocol.DEFAULT_PORT)
    }

    @Test
    fun trainPayloadHasOp() {
        val p = GsCodec.trainPayload(TrainOp.ARM)
        assertNotNull(p["op"])
        assertEquals("arm", p["op"]!!.toString().trim('"'))
    }

    @Test
    fun detectedPayloadHasGestureId() {
        val det = LastDetected("nod", 0.1f, 400, "cal1")
        val p = GsCodec.detectedPayload(det)
        assertNotNull(p["gestureId"])
    }
}

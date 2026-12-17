package dev.saberahmilab.sensorfusionlab.domain

import org.junit.Test
import org.junit.Assert.*

class SflProtocolTest {

    @Test
    fun defaultPort() {
        assertEquals(8705, SflProtocol.DEFAULT_PORT)
    }

    @Test
    fun bridgeUrl() {
        assertEquals("ws://127.0.0.1:8705/bridge", SflProtocol.bridgeUrl(8705))
    }

    @Test
    fun sourceKindIds() {
        assertEquals("glass", SourceKind.GLASS.id)
        assertEquals("simulator", SourceKind.SIMULATOR.id)
        assertEquals("replay", SourceKind.REPLAY.id)
    }

    @Test
    fun sflCodecStatusPayload() {
        val status = SflEngineStatus(
            state = SflState.LIVE,
            sourceKind = SourceKind.SIMULATOR,
            pose = null,
            streamStats = dev.saberahmilab.fusion.ImuStreamStats(received = 10),
            calibrationId = "cal_1000",
            calibrationProgress = 1f,
            recordCount = 0,
            lastMeta = null,
        )
        val json = SflCodec.statusPayload(status)
        assertEquals("LIVE", json["state"]?.toString()?.trim('"'))
        assertEquals("simulator", json["sourceKind"]?.toString()?.trim('"'))
    }

    @Test
    fun imuRecordRoundTrip() {
        val r = ImuRecord(
            sourceKind = "glass",
            deviceTimestampMs = 1000L,
            receivedAtMs = 1001L,
            accelXmg = 10,
            accelYmg = -5,
            accelZmg = 980,
            gyroXdps = 0.1f,
            gyroYdps = -0.2f,
            gyroZdps = 0.05f,
            pitchDeg = 2.5f,
            yawDeg = -3.1f,
        )
        val json = SflCodec.samplePayload(r)
        assertNotNull(json["deviceMs"])
        assertNotNull(json["pitch"])
    }
}

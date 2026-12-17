package dev.saberahmilab.twinoperator.domain

import org.junit.Assert.*
import org.junit.Test

class ToProtocolTest {

    @Test
    fun defaultPort() {
        assertEquals(8706, ToProtocol.DEFAULT_PORT)
    }

    @Test
    fun bridgeUrl() {
        assertEquals("ws://127.0.0.1:8706/bridge", ToProtocol.bridgeUrl(8706))
    }

    @Test
    fun scenarioIdValues() {
        assertEquals("normal", ScenarioId.NORMAL.id)
        assertEquals("transport_delay", ScenarioId.TRANSPORT_DELAY.id)
        assertEquals("equipment_failure", ScenarioId.EQUIPMENT_FAILURE.id)
        assertEquals("demand_increase", ScenarioId.DEMAND_INCREASE.id)
    }

    @Test
    fun entityTypeIds() {
        assertEquals("agv", EntityType.AGV.id)
        assertEquals("storage", EntityType.STORAGE.id)
        assertEquals("charger", EntityType.CHARGER.id)
        assertEquals("conveyor", EntityType.CONVEYOR.id)
    }

    @Test
    fun selectPayload() {
        val json = ToCodec.selectPayload("agv_01")
        assertEquals("agv_01", json["entityId"].toString().trim('"'))
    }

    @Test
    fun scenarioPayload() {
        val json = ToCodec.scenarioPayload(ScenarioId.NORMAL, 42L, mapOf("speedMod" to 1.5f))
        assertEquals("normal", json["scenarioId"].toString().trim('"'))
        assertNotNull(json["seed"])
    }

    @Test
    fun replayPayload() {
        val json = ToCodec.replayPayload(ReplayState.PAUSED, 5000L)
        assertEquals("PAUSED", json["state"].toString().trim('"'))
        assertNotNull(json["cursorMs"])
    }
}

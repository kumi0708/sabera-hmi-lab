package dev.saberahmilab.machinelink.domain

import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.str
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText
import dev.saberahmilab.machinelink.Fixtures
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MachineProtocolTest {

    @Test
    fun `PC の machine_state を読み取る`() {
        val s = Fixtures.snapshot(
            eqs = mapOf(EquipmentId.TURNTABLE to Fixtures.Eq(Mode.FAULT, fault = "JAM", faultActive = true, revision = 4)),
        )
        assertEquals(10_000, s.serverTimeMs)
        assertEquals(EquipmentId.entries, s.equipment.map { it.id })
        val rt = s[EquipmentId.TURNTABLE]!!
        assertEquals(Mode.FAULT, rt.mode)
        assertEquals(FaultCode.JAM, rt.faultCode)
        assertTrue(rt.faultActive)
        assertEquals(4, rt.revision)
        assertEquals("RT-2 回転台", rt.name)
        assertEquals(3, s.passed)
    }

    @Test
    fun `不正な machine_state は受け取らない`() {
        val base = Fixtures.statePayload()
        fun withEquipment(transform: (List<JsonObject>) -> List<JsonObject>): JsonObject {
            val eqs = (base["equipment"] as JsonArray).map { it as JsonObject }
            return JsonObject(base + ("equipment" to JsonArray(transform(eqs))))
        }
        // 設備が欠けている・重複している
        assertNull(MachineCodec.parseState(withEquipment { it.drop(1) }))
        assertNull(MachineCodec.parseState(withEquipment { it + it.first() }))
        // 未知の状態・未知の異常コード
        assertNull(MachineCodec.parseState(withEquipment { l -> l.mapIndexed { i, o -> if (i == 0) JsonObject(o + ("mode" to jsonObj("x" to 1))) else o } }))
        assertNull(MachineCodec.parseState(withEquipment { l -> l.mapIndexed { i, o -> if (i == 0) JsonObject(o + jsonObj("faultCode" to "MELTDOWN")) else o } }))
        // serverTimeMs が無い
        assertNull(MachineCodec.parseState(JsonObject(base - "serverTimeMs")))
    }

    @Test
    fun `machine_result を読み取り 未知の理由コードも残す`() {
        val ok = MachineCodec.parseResult(
            jsonObj("commandId" to "c1", "accepted" to true, "reason" to null, "appliedRevision" to 3, "equipmentId" to "gate", "action" to "arm"),
        )!!
        assertTrue(ok.accepted)
        assertEquals(Action.ARM, ok.action)
        assertEquals(EquipmentId.GATE, ok.equipmentId)
        assertEquals(3, ok.appliedRevision)

        val ng = MachineCodec.parseResult(jsonObj("commandId" to "c2", "accepted" to false, "reason" to "NEW_REASON", "reasonText" to "新しい理由", "action" to "start"))!!
        assertNull(ng.reason)
        assertEquals("NEW_REASON", ng.reasonCode)
        assertEquals("新しい理由", ng.reasonText)

        assertNull(MachineCodec.parseResult(jsonObj("accepted" to true)))
    }

    @Test
    fun `命令の payload は PC の parseArm と parseCommand の形に合う`() {
        val arm = MachineCodec.armPayload("c1", EquipmentId.CONVEYOR, 7)
        assertEquals(setOf("commandId", "equipmentId", "expectedRevision"), arm.keys)
        assertEquals("conveyor", arm.str("equipmentId"))
        assertEquals(7, arm.long("expectedRevision"))

        val speed = MachineCodec.commandPayload("c2", EquipmentId.GATE, Action.SET_SPEED, 2, 75)
        assertEquals("setSpeed", speed.str("action"))
        assertEquals(75, speed.long("speedPct"))

        // 停止は revision を付けない（PC は常時受け付ける）
        val stop = MachineCodec.commandPayload("c3", EquipmentId.GATE, Action.STOP, null)
        assertFalse("expectedRevision" in stop)
        assertFalse("speedPct" in stop)
    }

    @Test
    fun `HUD ミラーは desktop の HudMirror 型の形`() {
        val scene = HudScene.of(listOf(HudText(1, 300, 16, 260, 34, "SIM"), HudText(0, 16, 16, 270, 34, "MACHINE LINK")))
        val p = MachineCodec.hudMirrorPayload(scene, "SIM")
        assertEquals("SIM", p.str("mode"))
        val texts = (p["texts"] as JsonArray).map { it as JsonObject }
        assertEquals(listOf(0L, 1L), texts.map { it.long("id") })
        assertEquals("MACHINE LINK", texts[0].str("text"))
    }

    /** PC 側の定義（protocol.ts）と値がずれていないかを確かめる契約テスト。 */
    @Test
    fun `protocol_ts と定数がそろっている`() {
        val file = Fixtures.protocolTs()
        assertNotNull(file, "desktop/server/protocol.ts が見つかりません（ML_REPO_ROOT を設定）")
        val ts = file.readText()
        fun tsList(name: String): List<String> {
            val m = Regex("""export const $name = \[(.*?)\] as const""").find(ts) ?: error("$name が見つかりません")
            return Regex("\"([^\"]+)\"|(\\d+)").findAll(m.groupValues[1]).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
        }
        assertEquals(tsList("EQUIPMENT_IDS"), EquipmentId.entries.map { it.wire })
        assertEquals(tsList("MODES"), Mode.entries.map { it.name })
        assertEquals(tsList("FAULT_CODES"), FaultCode.entries.map { it.name })
        assertEquals(tsList("ACTIONS"), Action.entries.filter { it != Action.ARM }.map { it.wire })
        assertEquals(tsList("SPEED_PRESETS"), MachineProtocol.SPEED_PRESETS.map { it.toString() })
        assertTrue(ts.contains("APP_ID = \"${MachineProtocol.APP_ID}\""))
        assertTrue(ts.contains("ROLE_OPERATOR = \"${MachineProtocol.ROLE_OPERATOR}\""))

        // 拒否理由: コードと日本語文がそろっている
        val block = Regex("""REJECT_REASONS = \{(.*?)\} as const""", RegexOption.DOT_MATCHES_ALL).find(ts)!!.groupValues[1]
        val tsReasons = Regex("""(\w+): "([^"]+)"""").findAll(block).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(tsReasons.keys, RejectReason.entries.map { it.name }.toSet())
        RejectReason.entries.forEach { assertEquals(tsReasons[it.name], it.ja, it.name) }
    }
}

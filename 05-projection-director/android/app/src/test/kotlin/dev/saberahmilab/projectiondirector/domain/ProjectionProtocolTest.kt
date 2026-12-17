package dev.saberahmilab.projectiondirector.domain

import dev.saberahmilab.comm.ProtocolJson
import dev.saberahmilab.comm.jsonObj
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PC（desktop/server）が実際に作った JSON（test/resources/pd-state-sample.json）で契約を確かめる。 */
class ProjectionProtocolTest {
    private val sample: JsonObject by lazy {
        val text = javaClass.getResource("/pd-state-sample.json")!!.readText()
        ProtocolJson.parseToJsonElement(text).jsonObject
    }
    private val statePayload get() = sample["state"]!!.jsonObject

    @Test
    fun `PC の状態をそのまま読める`() {
        val s = assertNotNull(PdCodec.parseState(statePayload))
        assertEquals(8, s.revision)
        assertEquals(1280 to 720, s.outputWidth to s.outputHeight)
        assertEquals(Pt(1253, 16), s.corners[1])
        assertEquals(0.97890625, s.cornersNorm[1].x, 1e-9)
        assertEquals(1, s.selectedCorner)
        assertEquals(StepMode.FINE, s.stepMode)
        assertEquals(1, s.stepPx)
        assertEquals(5, s.coarsePx)
        assertEquals(Scene.PHYSICS, s.scene)
        assertEquals(9.8, s.params[ParamKey.GRAVITY]!!, 1e-9)
        assertEquals(0.35, s.params[ParamKey.BRIGHTNESS]!!, 1e-9)
        assertFalse(s.locked)
        assertEquals(2, s.presets.size)
        // 解像度が違うプリセット（1920×1080）は適用候補に入らない
        assertEquals(listOf("720p"), s.applicablePresets.map { it.name })
        assertEquals("値が範囲外です", s.lastRejectText)
    }

    @Test
    fun `PC の拒否結果を読める`() {
        val r = assertNotNull(PdCodec.parseResult(sample["reject"]!!.jsonObject))
        assertFalse(r.accepted)
        assertEquals(RejectReason.OUT_OF_RANGE, r.reason)
        assertEquals("値が範囲外です", r.reasonText)
        assertEquals(8, r.revision)
    }

    @Test
    fun `形式が合わない状態は受け取らない`() {
        fun without(key: String) = JsonObject(statePayload - key)
        assertNull(PdCodec.parseState(without("corners")))
        assertNull(PdCodec.parseState(without("scene")))
        assertNull(PdCodec.parseState(without("locked")))
        val threeCorners = JsonObject(statePayload + ("corners" to jsonObj("x" to 1)))
        assertNull(PdCodec.parseState(threeCorners))
        assertNull(PdCodec.parseState(JsonObject(statePayload + ("scene" to JsonPrimitive("movie")))))
        assertNull(PdCodec.parseState(JsonObject(statePayload + ("selectedCorner" to JsonPrimitive(4)))))
        assertNull(PdCodec.parseState(JsonObject(statePayload + ("outputWidth" to JsonPrimitive(0)))))
    }

    @Test
    fun `送る payload は PC の検証（整数・文字列）に合う`() {
        val a = PdCodec.adjustPayload("c1", 2, -8, 1, 42)
        assertEquals(2, (a["cornerIndex"] as JsonPrimitive).intOrNull)
        assertEquals(-8, (a["dxPx"] as JsonPrimitive).intOrNull)
        assertEquals(1, (a["dyPx"] as JsonPrimitive).intOrNull)
        assertEquals("42", a["expectedRevision"].toString())
        val act = PdCodec.actionPayload("c2", "param", "key" to "gravity", "value" to 9.5, "on" to null)
        assertEquals("\"param\"", act["action"].toString())
        assertEquals("9.5", act["value"].toString())
        assertTrue("on" !in act, "null の項目は送らない")
    }

    @Test
    fun `パラメータ範囲と頂点名は PC と同じ`() {
        assertEquals(listOf("particles", "gravity", "hue", "brightness"), ParamKey.entries.map { it.wire })
        assertEquals(0.8, ParamKey.BRIGHTNESS.max)
        assertEquals(listOf("左上", "右上", "右下", "左下"), PdProtocol.CORNER_LABELS)
        assertEquals(listOf("grid", "bars", "visual", "physics"), Scene.entries.map { it.wire })
    }
}

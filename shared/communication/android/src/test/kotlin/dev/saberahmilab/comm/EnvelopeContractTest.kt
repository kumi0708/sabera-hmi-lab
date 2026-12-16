package dev.saberahmilab.comm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** shared/communication/fixtures の契約フィクスチャを TypeScript 実装と共有する。 */
class EnvelopeContractTest {
    private val fixtures: JsonObject by lazy {
        val f = File("../fixtures/envelopes.json")
        ProtocolJson.parseToJsonElement(f.readText()).jsonObject
    }

    @Test
    fun `valid フィクスチャをすべて受理する`() {
        val valid = fixtures["valid"] as JsonArray
        valid.forEach { e ->
            val r = EnvelopeCodec.decode(e.toString())
            assertIs<DecodeResult.Ok>(r, e.toString())
        }
    }

    @Test
    fun `invalid フィクスチャをすべて拒否する`() {
        (fixtures["invalid"] as JsonArray).forEach { c ->
            val o = c.jsonObject
            val r = EnvelopeCodec.decode(o["message"].toString())
            assertIs<DecodeResult.Invalid>(r, (o["case"] as JsonPrimitive).content)
        }
        (fixtures["invalidText"] as JsonArray).forEach { t ->
            assertIs<DecodeResult.Invalid>(EnvelopeCodec.decode((t as JsonPrimitive).content))
        }
    }

    @Test
    fun `エンコードしてデコードすると同じ値に戻る`() {
        val e = Envelope(sessionId = "s", seq = 3, id = "id", type = "x.y", source = "android", sentAtMs = 99, payload = jsonObj("a" to 1, "b" to listOf("c"), "n" to null))
        val back = assertIs<DecodeResult.Ok>(EnvelopeCodec.decode(EnvelopeCodec.encode(e))).envelope
        assertEquals(e, back)
        assertEquals(null, back.payload["n"])
    }
}

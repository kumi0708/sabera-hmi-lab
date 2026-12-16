package dev.saberahmilab.simulator

import dev.saberahmilab.core.hud.GlassFontProfile
import dev.saberahmilab.core.hud.HudTextLayout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** shared/sabera-simulator/fixtures/text-layout.json を TypeScript 実装と共有する。 */
class TextLayoutContractTest {
    @Test
    fun `折り返しの契約フィクスチャに一致する`() {
        val root = Json.parseToJsonElement(File("../fixtures/text-layout.json").readText()).jsonObject
        val pj = root["profile"]!!.jsonObject
        fun num(o: kotlinx.serialization.json.JsonObject, k: String) = o[k]!!.jsonPrimitive.int
        val profile = GlassFontProfile("fixture", num(pj, "lineHeightPx"), num(pj, "wideAdvancePx"), num(pj, "narrowAdvancePx"), false)
        for (e in root["cases"]!!.jsonArray) {
            val c = e.jsonObject
            val text = c["text"]!!.jsonPrimitive.content
            val r = HudTextLayout.layout(text, num(c, "width"), num(c, "height"), profile)
            val expected = c["lines"]!!.jsonArray.map { it.jsonPrimitive.content }
            assertEquals(expected, r.lines, text)
            assertEquals(c["overflow"]!!.jsonPrimitive.boolean, r.overflow, text)
        }
    }
}

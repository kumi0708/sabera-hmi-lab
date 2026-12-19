package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudText
import dev.saberahmilab.core.hud.HudValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * PC の開発用 Decoder 画面（desktop/src/decoder-hud.ts）と同じ HUD を作ることの契約テスト。
 * フィクスチャは desktop の `npm test` が実際のゲーム進行から作る（UPDATE_FIXTURES=1 で作り直し）。
 */
class HiddenHudTest {
    private data class Case(val name: String, val pub: JsonObject?, val secret: JsonObject?, val expected: List<HudText>)

    private fun fixtureFile(): File {
        // 単体テストの作業ディレクトリはモジュール（app/）。Windows でも同じ相対パスで読める
        val candidates = listOf("../../desktop/test/fixtures/hud-cases.json", "../desktop/test/fixtures/hud-cases.json")
        return candidates.map(::File).firstOrNull { it.isFile } ?: error("hud-cases.json が見つかりません（07-hidden-world/desktop で npm test を実行）: ${File(".").absolutePath}")
    }

    private fun cases(): List<Case> {
        val arr = Json.parseToJsonElement(fixtureFile().readText(Charsets.UTF_8)) as JsonArray
        return arr.map { el ->
            val o = el.jsonObject
            Case(
                name = o["name"]!!.jsonPrimitive.content,
                pub = o["public"].takeIf { it != JsonNull } as JsonObject?,
                secret = o["secret"].takeIf { it != JsonNull } as JsonObject?,
                expected = (o["expected"] as JsonArray).map { t ->
                    val x = t.jsonObject
                    HudText(x["id"]!!.jsonPrimitive.int, x["x"]!!.jsonPrimitive.int, x["y"]!!.jsonPrimitive.int, x["width"]!!.jsonPrimitive.int, x["height"]!!.jsonPrimitive.int, x["text"]!!.jsonPrimitive.content)
                },
            )
        }
    }

    @Test
    fun `PC と同じフィクスチャで同じ HUD を作る`() {
        val all = cases()
        assertTrue(all.size >= 50, "フィクスチャが少なすぎます: ${all.size}")
        val kinds = mutableSetOf<String>()
        for (c in all) {
            val pub = c.pub?.let { HiddenCodec.parsePublic(it) ?: error("${c.name}: public を解釈できません") }
            val secret = c.secret?.let {
                when (val m = HiddenCodec.parseSecret(it) ?: error("${c.name}: secret を解釈できません")) {
                    SecretMessage.NoPuzzle -> null
                    is SecretMessage.Puzzle -> m.secret.also { s -> kinds += s.kind.wire }
                }
            }
            val actual = HiddenHud.composeTexts(pub, secret)
            assertTrue(actual.all { it.y + it.height <= 260 }, c.name)
            assertEquals(c.expected, actual, "ケース「${c.name}」")
        }
        assertEquals(setOf("wiring", "route", "frequency"), kinds, "3 種類の問題がフィクスチャに含まれていること")
    }

    @Test
    fun `フィクスチャの全ケースで HUD の検証に通る`() {
        for (c in cases()) {
            val pub = c.pub?.let { HiddenCodec.parsePublic(it) }
            val secret = (c.secret?.let { HiddenCodec.parseSecret(it) } as? SecretMessage.Puzzle)?.secret
            val issues = HudValidator.validate(HiddenHud.compose(pub, secret)).filter { it.severity == HudIssueSeverity.ERROR }
            assertTrue(issues.isEmpty(), "ケース「${c.name}」: $issues")
        }
    }

    @Test
    fun `幅の切り詰めと時刻の表示`() {
        assertEquals("ABC", HiddenHud.fitWidth("ABC", 100))
        // 全角 28px: 100px には「…」(28) を除いて 2 文字まで
        assertEquals("あい…", HiddenHud.fitWidth("あいうえお", 100))
        assertEquals("10:00", HiddenHud.formatTime(600_000))
        assertEquals("00:01", HiddenHud.formatTime(1))
        assertEquals("00:00", HiddenHud.formatTime(-500))
    }

    @Test
    fun `ヒントは新しいものを残し ルート地図を優先する`() {
        val route = SecretState(
            puzzleId = "p", stage = 2, kind = PuzzleKind.ROUTE, hintPage = 0, pageCount = 2,
            payload = PuzzleSecret.Route(5, listOf("B2"), "A1", "E5", null),
            hints = listOf("一つ目", "二つ目"),
        )
        // 地図を独立させ、最新のヒントは説明ページに置く。
        val lines = HiddenHud.pageBody(route).split("\n")
        assertEquals(6, lines.size)
        assertEquals("ヒント: 二つ目", HiddenHud.pageBody(route.copy(hintPage = 1)).lines().last())
        assertEquals("　ＡＢＣＤＥ", lines.first())
        assertEquals("１Ｓ・・・・", lines[1])
        assertEquals("２・×・・・", lines[2])
    }

    @Test
    fun `グラスの入力はページと合図だけで ヒントには割り当てない`() {
        assertEquals(GlassIntent.NEXT_PAGE, GlassControls.intentFor(GestureKind.TAP))
        assertEquals(GlassIntent.PREVIOUS_PAGE, GlassControls.intentFor(GestureKind.DOUBLE_TAP))
        assertEquals(GlassIntent.PING, GlassControls.intentFor(GestureKind.HOLD))
    }
}

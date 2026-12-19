package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudValidator
import dev.saberahmilab.hiddenworld.domain.LocalMission.Stage
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalMissionTest {
    @Test
    fun solveUsingOnlyPanelAndClues() {
        for (course in LocalMission.Course.entries) for (minutes in listOf(10, 8, 6)) repeat(100) { seed ->
            val game = LocalMission(minutes, Random(seed), course)
            repeat(game.size * 3 + 1) {
                val panel = game.panel
                val scene = game.hud(false)
                assertTrue(HudValidator.validate(scene).none { it.severity == HudIssueSeverity.ERROR })
                assertTrue(scene.texts.size <= 4)
                assertTrue(scene.texts.values.sumOf { it.packetBytes } + 5 <= 190)
                for (t in scene.texts.values) {
                    assertTrue(t.x >= 80 && t.x + t.width <= 496 && t.y >= 40 && t.y + t.height <= 260)
                    assertTrue('\n' !in t.text && HiddenHud.fitWidth(t.text, t.width) == t.text)
                }
                val lines = scene.texts.toSortedMap().values.drop(1).flatMap { it.text.split("     ") }
                val answer = when (panel.stage) {
                    Stage.WIRE, Stage.RADIO -> lines.single { it.startsWith(panel.target) }.substringAfterLast(' ').toInt()
                    Stage.GRID -> panel.position + when (lines.first().first()) {
                        '右' -> 1; '左' -> -1; '上' -> -game.size; '下' -> game.size; else -> error("方向不明")
                    }
                    else -> error("想定外の終了")
                }
                game.enter(answer, LocalMission.Course.entries.single { it != course })
                assertEquals(panel, game.panel)
                if (course == LocalMission.Course.VOICE) {
                    val speech = when (panel.stage) {
                        Stage.WIRE -> "端子$answer"
                        Stage.GRID -> lines.first().first().toString()
                        else -> "コード$answer"
                    }
                    assertEquals(answer, (VoiceCommands.parse(speech, panel, game.size, false) as VoiceCommands.Choice).value)
                }
                game.enter(answer, course)
            }
            assertEquals(Stage.WIN, game.panel.stage)
            assertEquals(0, game.panel.mistakes)
            game.elapse(999999)
            assertEquals(Stage.WIN, game.panel.stage)
        }
    }

    @Test
    fun penaltyTimeoutAndTerminalState() {
        val game = LocalMission(6)
        val wrong = game.clues().first { !it.startsWith(game.panel.target) }.substringAfterLast(' ').toInt()
        game.enter(wrong)
        assertEquals(350000L, game.remaining)
        assertEquals(1, game.panel.mistakes)
        game.elapse(349999)
        game.enter(wrong)
        assertEquals(Stage.LOSS, game.panel.stage)
        assertEquals(0L, game.remaining)
        game.enter(1)
        assertEquals(2, game.panel.mistakes)
    }
}

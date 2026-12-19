package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.hiddenworld.domain.LocalMission.Panel
import dev.saberahmilab.hiddenworld.domain.LocalMission.Stage
import dev.saberahmilab.hiddenworld.domain.VoiceCommands.Choice
import dev.saberahmilab.hiddenworld.domain.VoiceCommands.Control
import kotlin.test.*

class VoiceCommandsTest {
    @Test fun resumeVariantsOnlyWhenPaused() {
        for (s in listOf("再開", "再会", "さいかい", "サイカイ", "ゲームを再開して", "スタート", "再開、再開。")) {
            assertEquals(Control.RESUME, parse(s, paused = true))
            assertNull(parse(s))
        }
        for (s in listOf("まだ再開しない", "スタートしないで", "再開できない", "端子1", "再開決定")) {
            assertNull(parse(s, paused = true))
        }
    }

    @Test fun waitForStableInterimAndResetWhenCorrected() {
        val start = VoiceCommands.Interim(Panel(), 4, true)
        start.update("再会", 100)
        start.update("再会", 350)
        assertNull(start.stable(599))
        assertEquals("再会", start.stable(600))
        start.update("再会したい", 700)
        assertNull(start.stable(3000))
        val answer = VoiceCommands.Interim(Panel(), 4, false)
        answer.update("端子2", 100)
        answer.update("端子3", 900)
        assertNull(answer.stable(1100))
        assertEquals("端子3", answer.stable(1900))
        answer.update("", 2000)
        assertNull(answer.stable(3100))
    }
    private fun parse(text: String, p: Panel = Panel(), paused: Boolean = false) =
        VoiceCommands.parse(text, p, 4, paused)

    @Test fun terminalsAndConversation() {
        for (s in listOf("端子３", "端子 三 番。", "端子番号3")) assertEquals(Choice(3, "端子 3"), parse(s))
        for (s in listOf("3", "端子5", "端子3かな", "端子3決定", "右", "再開")) assertNull(parse(s))
    }

    @Test fun routeBoundaries() {
        val p = Panel(Stage.GRID, position = 6)
        assertEquals(Choice(5, "左"), parse("左", p))
        assertEquals(Choice(2, "上"), parse("上", p))
        assertNull(parse("左", p.copy(position = 4)))
        assertNull(parse("上", p.copy(position = 2)))
        assertNull(parse("右下", p))
    }

    @Test fun frequencies() {
        val p = Panel(Stage.RADIO)
        assertEquals(Choice(523, "コード 523"), parse("コード ５２３", p))
        assertEquals(Choice(507, "コード 507"), parse("暗証番号五〇七", p))
        assertNull(parse("周波数523", p))
        for (s in listOf("周波数52", "周波数052", "周波数1234", "523", "端子3")) assertNull(parse(s, p))
    }

    @Test fun controlsAndPausedState() {
        assertEquals(Control.PAUSE, parse("一時停止"))
        assertEquals(Control.RESUME, parse("再開", paused = true))
        assertEquals(Control.CANCEL, parse("取り消し"))
        assertEquals(Control.CONFIRM, parse("決定"))
        assertNull(parse("決定", paused = true))
        assertNull(parse("停止", Panel(Stage.WIN)))
    }

    @Test fun staleAndDuplicateConfirmations() {
        val p = Panel()
        fun pending() = VoiceCommands.Pending(Choice(2, "端子 2"), p, 100L)
        assertNull(pending().confirm(p, 12100))
        assertNull(pending().confirm(p.copy(step = 1), 101))
        assertNull(pending().confirm(p.copy(mistakes = 1), 101))
        val candidate = pending()
        assertEquals(2, candidate.confirm(p, 101))
        assertNull(candidate.confirm(p, 102))
    }
}

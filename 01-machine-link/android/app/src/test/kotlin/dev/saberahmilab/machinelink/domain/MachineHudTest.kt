package dev.saberahmilab.machinelink.domain

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.hud.CanvasLimits
import dev.saberahmilab.core.hud.GlassFontProfile
import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudTextLayout
import dev.saberahmilab.core.hud.HudValidator
import dev.saberahmilab.machinelink.Fixtures
import dev.saberahmilab.machinelink.Fixtures.Eq
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MachineHudTest {
    private val cv = EquipmentId.CONVEYOR
    private val profile = GlassFontProfile.ASSUMED

    private fun ready(eq: Eq, at: Long = 1_000) = listOf(
        OperatorEvent.PcLinkChanged(PcLink.READY, at),
        OperatorEvent.Snapshot(Fixtures.snapshot(eqs = mapOf(cv to eq)), at),
    ).fold(OperatorState(), OperatorReducer::reduce)

    private fun texts(scene: HudScene) = scene.texts.values.associate { it.id to it.text }

    /** G4「HUD のクリッピングなし」: 推定（大きめ）プロファイルで全要素が 1 行・枠内・安全余白内に収まる。 */
    private fun assertClean(scene: HudScene, label: String) {
        val issues = HudValidator.validate(scene)
        assertTrue(issues.isEmpty(), "$label: $issues")
        scene.texts.values.forEach { t ->
            val l = HudTextLayout.layout(t.text, t.width, t.height, profile)
            assertEquals(1, l.lines.size, "$label: id ${t.id} が折り返す「${t.text}」")
            assertTrue(!l.overflow, "$label: id ${t.id} がはみ出す")
            assertTrue(t.bodyBytes <= CanvasLimits.MAX_TEXT_BODY_BYTES)
        }
        // 3 階層の帯に収まる（上段 16–50 / 中段 64–240 / 下段 260–344）
        scene.texts.values.forEach { t ->
            val inBand = (t.y >= 16 && t.y + t.height <= 50) || (t.y >= 64 && t.y + t.height <= 240) || (t.y >= 260 && t.y + t.height <= 344)
            assertTrue(inBand, "$label: id ${t.id} が帯の外 y=${t.y}")
        }
    }

    @Test
    fun `すべての状態と操作結果で HUD がはみ出さない`() {
        val eqs = buildList {
            Mode.entries.forEach { add(Eq(it, armExpires = if (it == Mode.ARMED) 40_000 else null)) }
            FaultCode.entries.forEach { add(Eq(Mode.FAULT, fault = it.name, faultActive = true)); add(Eq(Mode.FAULT, fault = it.name)) }
            add(Eq(Mode.STOPPED, stopReason = "WATCHDOG"))
            add(Eq(Mode.STOPPED, stopReason = "OPERATOR"))
            MachineProtocol.SPEED_PRESETS.forEach { add(Eq(Mode.RUNNING, speed = it, count = 99_999, revision = 9_999)) }
        }
        val feedbacks = buildList<OperatorEvent?> {
            add(null)
            RejectReason.entries.forEach {
                add(OperatorEvent.Result(MachineResult("c1", false, it, it.name, it.ja, null, cv, Action.SET_SPEED), 1_050))
            }
            add(OperatorEvent.Result(MachineResult("c1", true, null, null, null, 3, cv, Action.SET_SPEED), 1_050))
            add(OperatorEvent.Result(MachineResult("c1", true, null, null, null, 3, cv, Action.START), 1_050))
            add(OperatorEvent.SessionEnded(1_050))
            add(OperatorEvent.Tick(5_000))
        }
        for (eq in eqs) for (fb in feedbacks) for (mode in listOf("SIM", "LIVE")) {
            var s = ready(eq)
            if (fb != null) {
                val action = if (fb is OperatorEvent.Result) fb.result.action!! else Action.ARM
                s = OperatorReducer.reduce(s, OperatorEvent.Sent(PendingCommand("c1", cv, action, 100, 1_000)))
                s = OperatorReducer.reduce(s, fb)
            }
            assertClean(MachineHud.compose(s, 1_060, mode), "$eq / $fb / $mode")
        }
        // 状態が古い場合と PC 未接続の場合
        assertClean(MachineHud.compose(ready(Eq()), 99_000, "SIM"), "stale")
        PcLink.entries.forEach { assertClean(MachineHud.compose(OperatorState(pcLink = it), 0, "LIVE"), "pc $it") }
    }

    @Test
    fun `異常は点滅に頼らず FAULT と原因を文字で出す`() {
        val t = texts(MachineHud.compose(ready(Eq(Mode.FAULT, fault = "JAM", faultActive = true)), 1_000, "SIM"))
        assertEquals("FAULT JAM ジャム", t[MachineHud.Ids.STATE])
        assertEquals("原因あり 解消後にリセット", t[MachineHud.Ids.INFO])
    }

    @Test
    fun `要求中は PENDING 実行確認後のみ RUNNING`() {
        val sent = OperatorReducer.reduce(
            ready(Eq(Mode.ARMED, armExpires = 40_000)),
            OperatorEvent.Sent(PendingCommand("c1", cv, Action.START, null, 1_000)),
        )
        assertEquals("PENDING 開始要求中", texts(MachineHud.compose(sent, 1_010, "SIM"))[MachineHud.Ids.STATE])
        val acked = OperatorReducer.reduce(sent, OperatorEvent.Result(MachineResult("c1", true, null, null, null, 2, cv, Action.START), 1_020))
        val t = texts(MachineHud.compose(acked, 1_030, "SIM"))
        assertEquals("PENDING 実行確認待ち", t[MachineHud.Ids.STATE])
        assertEquals("CV-1 ACK 開始 実行待ち", t[MachineHud.Ids.RESULT])
    }

    @Test
    fun `SIM と LIVE と PC の接続状態を上段に常に出す`() {
        assertEquals("LIVE · PC 接続", texts(MachineHud.compose(ready(Eq()), 1_000, "LIVE"))[MachineHud.Ids.MODE])
        val off = texts(MachineHud.compose(OperatorState(), 0, "SIM"))
        assertEquals("SIM · PC 未接続", off[MachineHud.Ids.MODE])
        assertEquals("操作できません", off[MachineHud.Ids.STATE])
    }

    @Test
    fun `操作結果は一定時間後に消え 別の設備の結果は出さない`() {
        val s = OperatorReducer.reduce(
            OperatorReducer.reduce(ready(Eq()), OperatorEvent.Sent(PendingCommand("c1", cv, Action.ARM, null, 1_000))),
            OperatorEvent.Result(MachineResult("c1", true, null, null, null, 2, cv, Action.ARM), 1_000),
        )
        assertTrue(MachineHud.Ids.RESULT in texts(MachineHud.compose(s, 1_000 + MachineHud.FEEDBACK_SHOW_MS, "SIM")))
        assertTrue(MachineHud.Ids.RESULT !in texts(MachineHud.compose(s, 1_001 + MachineHud.FEEDBACK_SHOW_MS, "SIM")))
        val other = OperatorReducer.reduce(s, OperatorEvent.Select(EquipmentId.GATE))
        assertTrue(MachineHud.Ids.RESULT !in texts(MachineHud.compose(other, 1_000, "SIM")))
    }

    @Test
    fun `ゲージと幅の切り詰め`() {
        assertEquals("[----------]", MachineHud.gauge(0))
        assertEquals("[#####-----]", MachineHud.gauge(50))
        assertEquals("[##########]", MachineHud.gauge(100))
        val cut = MachineHud.fitWidth("あ".repeat(40), 200)
        assertTrue(cut.endsWith("…"))
        assertTrue(HudTextLayout.widthOf(cut, profile) <= 200)
        assertEquals("短い", MachineHud.fitWidth("短い", 200))
    }

    @Test
    fun `グラスの入力は選択と停止だけで 開始には割り当てない`() {
        assertEquals(GlassIntent.SELECT_NEXT, GlassControls.intentFor(GestureKind.TAP))
        assertEquals(GlassIntent.SELECT_PREVIOUS, GlassControls.intentFor(GestureKind.DOUBLE_TAP))
        assertEquals(GlassIntent.STOP_SELECTED, GlassControls.intentFor(GestureKind.HOLD))
        assertEquals(setOf(GlassIntent.SELECT_NEXT, GlassIntent.SELECT_PREVIOUS, GlassIntent.STOP_SELECTED), GlassIntent.entries.toSet())
    }
}

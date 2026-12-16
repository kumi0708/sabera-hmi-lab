package dev.saberahmilab.machinelink.domain

import dev.saberahmilab.machinelink.Fixtures
import dev.saberahmilab.machinelink.Fixtures.Eq
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OperatorReducerTest {
    private val cv = EquipmentId.CONVEYOR

    private fun ready(eqs: Map<EquipmentId, Eq> = emptyMap(), at: Long = 1_000, serverTime: Long = 10_000): OperatorState =
        listOf(
            OperatorEvent.PcLinkChanged(PcLink.READY, at),
            OperatorEvent.Snapshot(Fixtures.snapshot(serverTime, eqs), at),
        ).fold(OperatorState(), OperatorReducer::reduce)

    private fun OperatorState.then(vararg e: OperatorEvent) = e.fold(this, OperatorReducer::reduce)

    private fun result(id: String, accepted: Boolean, at: Long, reason: String? = null, action: Action = Action.START) =
        OperatorEvent.Result(MachineResult(id, accepted, RejectReason.fromWire(reason), reason, null, null, cv, action), at)

    @Test
    fun `開始は受理後も RUNNING を観測するまで PENDING`() {
        val armed = ready(mapOf(cv to Eq(Mode.ARMED, revision = 2, armExpires = 30_000)))
        val sent = armed.then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.START, null, 1_100)))
        assertEquals("PENDING", OperatorViews.view(sent, cv, 1_100)!!.displayMode)

        val acked = sent.then(result("c1", true, 1_150))
        assertEquals("PENDING", OperatorViews.view(acked, cv, 1_150)!!.displayMode)
        assertEquals(FeedbackKind.ACK, acked.feedback!!.kind)

        // PC がまだ ARMED を送ってきても PENDING のまま
        val still = acked.then(OperatorEvent.Snapshot(Fixtures.snapshot(10_200, mapOf(cv to Eq(Mode.ARMED, revision = 2, armExpires = 30_000))), 1_200))
        assertEquals("PENDING", OperatorViews.view(still, cv, 1_200)!!.displayMode)

        val running = still.then(OperatorEvent.Snapshot(Fixtures.snapshot(10_250, mapOf(cv to Eq(Mode.RUNNING, revision = 3))), 1_250))
        assertEquals("RUNNING", OperatorViews.view(running, cv, 1_250)!!.displayMode)
        assertTrue(running.pending.isEmpty())
        assertEquals(FeedbackKind.EXECUTED, running.feedback!!.kind)
    }

    @Test
    fun `受理後に実行されなかったら開始されずと表示する`() {
        val s = ready(mapOf(cv to Eq(Mode.ARMED, armExpires = 30_000)))
            .then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.START, null, 1_100)), result("c1", true, 1_150))
            .then(OperatorEvent.Snapshot(Fixtures.snapshot(10_300, mapOf(cv to Eq(Mode.FAULT, fault = "JAM", faultActive = true))), 1_300))
        assertTrue(s.pending.isEmpty())
        assertEquals(FeedbackKind.REJECTED, s.feedback!!.kind)
        assertEquals("FAULT JAM", OperatorViews.view(s, cv, 1_300)!!.displayMode)
    }

    @Test
    fun `拒否は理由を日本語と HUD 短縮形で出す`() {
        val s = ready(mapOf(cv to Eq(Mode.RUNNING)))
            .then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.SET_SPEED, 75, 1_100)))
            .then(result("c1", false, 1_150, "RUNNING_SPEED_LOCKED", Action.SET_SPEED))
        val fb = s.feedback!!
        assertEquals(FeedbackKind.REJECTED, fb.kind)
        assertTrue(fb.text.contains(RejectReason.RUNNING_SPEED_LOCKED.ja))
        assertEquals("拒否 ${RejectReason.RUNNING_SPEED_LOCKED.hud}", fb.hud)
        assertTrue(s.pending.isEmpty())
    }

    @Test
    fun `知らない命令の結果と重複した結果は無視する`() {
        val s = ready().then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.STOP, null, 1_100)))
        val unknown = s.then(result("other", false, 1_150, "SCHEMA"))
        assertEquals(s, unknown)
        val first = s.then(result("c1", true, 1_150, action = Action.STOP))
        val dup = first.then(result("c1", false, 1_160, "INVALID_STATE", Action.STOP))
        assertEquals(first, dup)
    }

    @Test
    fun `応答が無い命令は期限で結果不明にする`() {
        val s = ready().then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.STOP, null, 1_000)))
        assertEquals(1, s.then(OperatorEvent.Tick(1_000 + OperatorReducer.RESULT_TIMEOUT_MS)).pending.size)
        val expired = s.then(OperatorEvent.Tick(1_001 + OperatorReducer.RESULT_TIMEOUT_MS))
        assertTrue(expired.pending.isEmpty())
        assertEquals(FeedbackKind.TIMEOUT, expired.feedback!!.kind)
    }

    @Test
    fun `切断で結果待ちの命令を捨てて再送しない`() {
        val s = ready()
            .then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.ARM, null, 1_100)))
            .then(OperatorEvent.SessionEnded(1_200))
        assertTrue(s.pending.isEmpty())
        assertEquals(FeedbackKind.LOST, s.feedback!!.kind)
    }

    @Test
    fun `選択はタップで循環し 2回タップで戻る`() {
        val s = ready()
        assertEquals(EquipmentId.TURNTABLE, s.then(OperatorEvent.SelectStep(1)).selected)
        assertEquals(EquipmentId.CONVEYOR, s.then(OperatorEvent.SelectStep(1), OperatorEvent.SelectStep(1), OperatorEvent.SelectStep(1)).selected)
        assertEquals(EquipmentId.GATE, s.then(OperatorEvent.SelectStep(-1)).selected)
    }

    @Test
    fun `できる操作は状態から決まる`() {
        val s = ready(
            mapOf(
                EquipmentId.CONVEYOR to Eq(Mode.IDLE),
                EquipmentId.TURNTABLE to Eq(Mode.RUNNING),
                EquipmentId.GATE to Eq(Mode.FAULT, fault = "JAM", faultActive = true),
            ),
        )
        val idle = OperatorViews.view(s, EquipmentId.CONVEYOR, 1_000)!!
        assertTrue(idle.canArm && idle.canSetSpeed && idle.canStop)
        assertFalse(idle.canStart || idle.canReset)

        val running = OperatorViews.view(s, EquipmentId.TURNTABLE, 1_000)!!
        assertTrue(running.canStop)
        assertFalse(running.canArm || running.canSetSpeed || running.canStart)

        val fault = OperatorViews.view(s, EquipmentId.GATE, 1_000)!!
        assertFalse(fault.canReset, "原因が残っている間はリセットできない")
        assertFalse(fault.canArm || fault.canStart || fault.canSetSpeed)
        val cleared = s.then(
            OperatorEvent.Snapshot(Fixtures.snapshot(10_100, mapOf(EquipmentId.GATE to Eq(Mode.FAULT, fault = "JAM", faultActive = false))), 1_100),
        )
        assertTrue(OperatorViews.view(cleared, EquipmentId.GATE, 1_100)!!.canReset)
    }

    @Test
    fun `結果待ちの間は停止以外を押せない`() {
        val s = ready().then(OperatorEvent.Sent(PendingCommand("c1", cv, Action.ARM, null, 1_100)))
        val v = OperatorViews.view(s, cv, 1_100)!!
        assertFalse(v.canArm || v.canSetSpeed)
        assertTrue(v.canStop)
    }

    @Test
    fun `状態が古いと停止以外を押せない`() {
        val s = ready()
        assertTrue(OperatorViews.view(s, cv, 1_000 + OperatorViews.STALE_SNAPSHOT_MS)!!.canArm)
        val stale = OperatorViews.view(s, cv, 1_001 + OperatorViews.STALE_SNAPSHOT_MS)!!
        assertFalse(stale.canArm)
        assertTrue(stale.canStop)
    }

    @Test
    fun `アーム残り秒は PC 時刻の差分を端末時刻で減らす`() {
        // PC 時刻 10,000 で期限 40,000 → 残り 30 秒。端末時刻は PC と無関係な値
        val s = ready(mapOf(cv to Eq(Mode.ARMED, armExpires = 40_000)), at = 777, serverTime = 10_000)
        assertEquals(30, OperatorViews.view(s, cv, 777)!!.armRemainingSec)
        assertEquals(25, OperatorViews.view(s, cv, 777 + 5_000)!!.armRemainingSec)
        assertEquals(1, OperatorViews.view(s, cv, 777 + 29_500)!!.armRemainingSec)
        val expired = OperatorViews.view(s, cv, 777 + 30_000)!!
        assertEquals(0, expired.armRemainingSec)
        assertFalse(expired.canStart, "期限を過ぎたら開始を押せない")
    }

    @Test
    fun `制御解除の停止対象は稼働中とアーム中 状態不明なら全設備`() {
        val s = ready(mapOf(EquipmentId.CONVEYOR to Eq(Mode.RUNNING), EquipmentId.GATE to Eq(Mode.ARMED, armExpires = 30_000)))
        assertEquals(listOf(EquipmentId.CONVEYOR, EquipmentId.GATE), OperatorViews.stopTargets(s, 1_000))
        assertEquals(EquipmentId.entries, OperatorViews.stopTargets(OperatorState(), 1_000))
        assertEquals(EquipmentId.entries, OperatorViews.stopTargets(s, 1_001 + OperatorViews.STALE_SNAPSHOT_MS))
        assertNull(OperatorViews.view(OperatorState(), cv, 0))
    }
}

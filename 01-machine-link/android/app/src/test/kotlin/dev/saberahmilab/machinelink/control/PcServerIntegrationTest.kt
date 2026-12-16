package dev.saberahmilab.machinelink.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.MemoryTokenStore
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.machinelink.domain.EquipmentId
import dev.saberahmilab.machinelink.domain.FeedbackKind
import dev.saberahmilab.machinelink.domain.MachineProtocol
import dev.saberahmilab.machinelink.domain.Mode
import dev.saberahmilab.machinelink.domain.OperatorState
import dev.saberahmilab.machinelink.domain.PcLink
import dev.saberahmilab.machinelink.domain.RejectReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assume.assumeTrue
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 実際の PC サーバー（01-machine-link/desktop）との結合テスト。サーバーを起動して環境変数を渡したときだけ動く:
 *   cd 01-machine-link/desktop && npx tsx server/main.ts   （表示されたペアリングコードを使う）
 *   ML_IT_PORT=8701 ML_IT_CODE=123456 で単体テストを実行
 * 未設定ならスキップする（失敗扱いにはしない。結果報告ではスキップと明記する）。
 */
class PcServerIntegrationTest {
    private val port = System.getenv("ML_IT_PORT")?.toIntOrNull()
    private val code = System.getenv("ML_IT_CODE")?.takeIf { it.isNotBlank() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = { System.nanoTime() / 1_000_000 }

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun await(c: MachineController, what: String, timeoutMs: Long = 3_000, cond: (OperatorState) -> Boolean): OperatorState {
        val until = clock() + timeoutMs
        while (clock() < until) {
            val s = c.state.value
            if (cond(s)) return s
            Thread.sleep(10)
        }
        error("待ち切れませんでした: $what / feedback=${c.state.value.feedback}")
    }

    private fun mode(s: OperatorState, id: EquipmentId) = s.snapshot?.get(id)?.mode

    @Test
    fun `正常操作20回で要求と最終状態が一致し 不正な操作は拒否される`() {
        assumeTrue("ML_IT_PORT と ML_IT_CODE が未設定のためスキップ", port != null && code != null)
        val c = MachineController(
            scope, clock,
            bridgeFactory = { p ->
                BridgeClient(
                    BridgeConfig(MachineProtocol.bridgeUrl(p), MachineProtocol.APP_ID, MachineProtocol.ROLE_OPERATOR, "jvm-integration-test"),
                    MemoryTokenStore(), scope, clock, OkHttpWsFactory(),
                )
            },
        )
        c.start()
        c.connectPc(port!!, code)
        await(c, "PC 接続と状態受信", 5_000) { it.pcLink == PcLink.READY && it.snapshot != null }

        // 前回の実行の残りがあれば止めてから始める（FAULT は PC 画面の操作が必要なので対象外）
        c.stopAll()
        await(c, "初期停止") { s -> s.pending.isEmpty() && EquipmentId.entries.none { mode(s, it) == Mode.RUNNING || mode(s, it) == Mode.ARMED } }
        EquipmentId.entries.forEach { id ->
            assumeTrue("$id が FAULT のためスキップ（PC 画面で解消・リセットしてください）", mode(c.state.value, id) != Mode.FAULT)
        }

        var mismatches = 0
        repeat(20) { i ->
            val id = EquipmentId.entries[i % 3]
            val speed = MachineProtocol.SPEED_PRESETS[(i % 4) + 1]

            c.setSpeed(id, speed)
            await(c, "速度 $speed") { s -> s.pending.isEmpty() && s.snapshot?.get(id)?.speedPct == speed }

            c.arm(id)
            await(c, "アーム") { s -> s.pending.isEmpty() && mode(s, id) == Mode.ARMED }

            c.start(id)
            val running = await(c, "実行確認") { s -> s.pending.isEmpty() && s.feedback?.kind in setOf(FeedbackKind.EXECUTED, FeedbackKind.REJECTED, FeedbackKind.TIMEOUT) }
            val eq = running.snapshot!![id]!!
            if (running.feedback?.kind != FeedbackKind.EXECUTED || eq.mode != Mode.RUNNING || eq.speedPct != speed) mismatches++

            if (i == 0) {
                // 運転中の速度変更は拒否され、状態は変わらない
                c.setSpeed(id, 25)
                val rej = await(c, "速度変更の拒否") { s -> s.pending.isEmpty() && s.feedback?.kind == FeedbackKind.REJECTED }
                assertTrue(rej.feedback!!.text.contains(RejectReason.RUNNING_SPEED_LOCKED.ja))
                assertEquals(speed, rej.snapshot!![id]!!.speedPct)
            }

            c.stop(id)
            await(c, "停止") { s -> s.pending.isEmpty() && mode(s, id) == Mode.STOPPED }
        }
        assertEquals(0, mismatches, "要求と最終状態の不一致")

        // アームせずに開始すると拒否される
        c.start(EquipmentId.GATE)
        val notArmed = await(c, "未アームの開始") { s -> s.pending.isEmpty() && s.feedback?.kind == FeedbackKind.REJECTED }
        assertTrue(notArmed.feedback!!.text.contains(RejectReason.NOT_ARMED.ja))

        // HUD ミラー（監視画面へ）が送られていること、命令の往復時間を記録していること
        assertTrue(c.tracker.rttStats().count >= 80)
        println("PC コマンド応答 RTT: ${c.tracker.rttStats()}（JVM・ループバック。BLE 区間を含まない）")

        // 終了時に制御を解除する
        c.arm(EquipmentId.CONVEYOR)
        await(c, "終了前のアーム") { s -> mode(s, EquipmentId.CONVEYOR) == Mode.ARMED && s.pending.isEmpty() }
        c.shutdown("テスト終了")
    }
}

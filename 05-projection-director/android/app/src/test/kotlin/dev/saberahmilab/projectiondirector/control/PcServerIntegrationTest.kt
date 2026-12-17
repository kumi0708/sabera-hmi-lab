package dev.saberahmilab.projectiondirector.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.MemoryTokenStore
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.bool
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.str
import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudValidator
import dev.saberahmilab.projectiondirector.domain.PdCodec
import dev.saberahmilab.projectiondirector.domain.PdProtocol
import dev.saberahmilab.projectiondirector.domain.ProjectionState
import dev.saberahmilab.projectiondirector.domain.Pt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 実際の PC サーバー（05-projection-director/desktop）との結合テスト。サーバーを起動して環境変数を渡したときだけ動く:
 *   cd 05-projection-director/desktop && npm start   （表示された操作パネルの URL の #token= 以降を使う）
 *   PD_IT_PORT=8703 PD_IT_TOKEN=<token> で単体テストを実行
 * 操作パネルの代わりに、同じテストの中でコンソールトークンを使って console として接続し、ペアリングコードを受け取る。
 * 未設定ならスキップする（失敗扱いにはしない。結果報告ではスキップと明記する）。
 * 頂点・解像度・ロックを書き換えるので、本番のプリセットファイルではなく一時ファイルでサーバーを起動すること。
 */
class PcServerIntegrationTest {
    private val port = System.getenv("PD_IT_PORT")?.toIntOrNull()
    private val consoleToken = System.getenv("PD_IT_TOKEN")?.takeIf { it.isNotBlank() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = { System.nanoTime() / 1_000_000 }

    @AfterTest
    fun tearDown() = scope.cancel()

    /** テスト内の操作パネル（console 役）。PC の状態を読み、操作を送って結果を待つ。 */
    private inner class Console {
        val client = BridgeClient(
            BridgeConfig(PdProtocol.bridgeUrl(port!!), PdProtocol.APP_ID, "console", "jvm-integration-console"),
            MemoryTokenStore().also { it.save(consoleToken) }, scope, clock, OkHttpWsFactory(),
        )
        @Volatile var state: ProjectionState? = null
        @Volatile var pairingCode: String? = null
        val results = java.util.concurrent.ConcurrentHashMap<String, JsonObject>()

        fun start() {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                client.messages.collect { env ->
                    when (env.type) {
                        PdProtocol.T_STATE -> state = PdCodec.parseState(env.payload)
                        "projection.pairing" -> pairingCode = env.payload.str("code")
                        PdProtocol.T_RESULT -> env.payload.str("commandId")?.let { results[it] = env.payload }
                    }
                }
            }
            client.start(null)
        }

        fun action(name: String, vararg extra: Pair<String, Any?>): JsonObject {
            val cid = "it-" + UUID.randomUUID()
            client.send(PdProtocol.T_ACTION, jsonObj("commandId" to cid, "action" to name, *extra))
            return await("console の結果 $name") { results[cid] }
        }
    }

    private fun <T : Any> await(what: String, timeoutMs: Long = 8_000, get: () -> T?): T {
        val until = clock() + timeoutMs
        while (clock() < until) {
            get()?.let { return it }
            Thread.sleep(5)
        }
        error("待ち切れませんでした: $what")
    }

    @Test
    fun `実サーバーで 10 回の調整を undo redo で再現し 切断中は適用されない`() {
        assumeTrue("PD_IT_PORT と PD_IT_TOKEN が未設定のためスキップ", port != null && consoleToken != null)
        val con = Console()
        con.start()
        await("console の接続") { con.client.state.value.takeIf { it is BridgeState.Ready } }
        // 前回の実行の残りを片付ける（ロック・暗転を外し、1920×1080 の全画面に戻す）
        await("最初の状態") { con.state }
        if (con.state!!.locked) con.action("lock", "on" to false)
        if (con.state!!.blackout) con.action("blackout", "on" to false)
        if (con.state!!.outputWidth != 1920 || con.state!!.outputHeight != 1080) con.action("resolution", "width" to 1920, "height" to 1080)
        con.action("resetCorners")
        val code = await("ペアリングコード") { con.pairingCode }

        val c = DirectorController(
            scope, clock,
            bridgeFactory = { p ->
                BridgeClient(BridgeConfig(PdProtocol.bridgeUrl(p), PdProtocol.APP_ID, PdProtocol.ROLE_DIRECTOR, "jvm-integration-director"), MemoryTokenStore(), scope, clock, OkHttpWsFactory())
            },
        )
        c.start()
        val hudErrors = java.util.concurrent.ConcurrentLinkedQueue<String>()
        var hudCount = 0
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            c.hudScene.collect { scene ->
                hudCount++
                HudValidator.validate(scene).filter { it.severity == HudIssueSeverity.ERROR }.forEach { hudErrors += it.toString() }
            }
        }
        c.connectPc(port!!, code)
        await("director の接続と状態") { c.ui.value.takeIf { it.pcLink == PcLink.READY && it.projection != null } }
        await("console から director が見える") { con.state?.directorConnected?.takeIf { it } }

        // 10 回の調整（頂点を毎回変えて、履歴が 1 件ずつ残るようにする）
        val start = c.ui.value.projection!!.corners
        val moves = listOf(16 to 8, -8 to 24, -16 to -16, 8 to -8, 24 to 0, 0 to -16, 8 to 8, 16 to 16, -8 to 0, 0 to 8)
        val rtts = mutableListOf<Long>()
        moves.forEachIndexed { i, (dx, dy) ->
            val corner = i % 4
            val before = c.ui.value.projection!!.revision
            assertTrue(c.nudge(dx.toDouble(), dy.toDouble(), corner))
            await("調整 ${i + 1} の反映") { c.ui.value.takeIf { !it.adjustInFlight && (it.projection?.revision ?: 0) > before } }
            c.ui.value.lastRttMs?.let(rtts::add)
        }
        val expected = start.toMutableList()
        moves.forEachIndexed { i, (dx, dy) -> expected[i % 4] = Pt(expected[i % 4].x + dx, expected[i % 4].y + dy) }
        await("console にも同じ形") { con.state?.takeIf { it.corners == expected } }
        assertEquals(expected, c.ui.value.projection!!.corners)
        assertTrue(c.ui.value.projection!!.historySize >= 10)

        // undo を 10 回で元の形、redo を 10 回で調整後の形に戻る
        repeat(10) { c.undo(); Thread.sleep(40) }
        await("undo 10 回で元の形") { c.ui.value.projection?.takeIf { it.corners == start } }
        repeat(10) { c.redo(); Thread.sleep(40) }
        await("redo 10 回で調整後の形") { c.ui.value.projection?.takeIf { it.corners == expected } }

        // ロック中は端末から調整を送らない（PC の状態も変わらない）
        con.action("lock", "on" to true)
        await("director にロックが届く") { c.ui.value.projection?.locked?.takeIf { it } }
        assertFalse(c.step(1, 0))
        con.action("lock", "on" to false)
        await("ロック解除") { c.ui.value.projection?.locked?.takeIf { !it } }

        // 解像度の違うプリセットは適用候補にならず、送っても PC が拒否する
        assertEquals(true, con.action("save", "name" to "it-1080").bool("accepted"))
        con.action("resolution", "width" to 1280, "height" to 720)
        val at720 = await("720p の状態") { c.ui.value.projection?.takeIf { it.outputWidth == 1280 } }
        val p1080 = at720.presets.first { it.name == "it-1080" }
        assertFalse(p1080 in at720.applicablePresets)
        val revBefore = at720.revision
        c.loadPreset(p1080.id)
        await("RESOLUTION_MISMATCH の拒否") { c.ui.value.notice?.takeIf { it.contains("解像度") } }
        assertEquals(revBefore, con.state!!.revision, "誤った解像度のプリセットは適用されない")
        con.action("resolution", "width" to 1920, "height" to 1080)
        await("1080p に戻る") { c.ui.value.projection?.takeIf { it.outputWidth == 1920 } }

        // 切断中は調整を送らない。PC の形は変わらない
        val beforeDisconnect = con.state!!.corners
        c.disconnectPc()
        await("切断") { c.ui.value.takeIf { it.pcLink != PcLink.READY } }
        assertFalse(c.nudge(40.0, 0.0, 0))
        assertFalse(c.toggleBlackout())
        await("console から director が消える") { con.state?.directorConnected?.takeIf { !it } }
        Thread.sleep(300)
        assertEquals(beforeDisconnect, con.state!!.corners)

        assertTrue(hudErrors.isEmpty(), hudErrors.joinToString("\n"))
        val sorted = rtts.sorted()
        println("RESULT adjusts=${moves.size} rtt p50=${sorted[sorted.size / 2]}ms max=${sorted.last()}ms huds=$hudCount")
        c.shutdown()
    }
}

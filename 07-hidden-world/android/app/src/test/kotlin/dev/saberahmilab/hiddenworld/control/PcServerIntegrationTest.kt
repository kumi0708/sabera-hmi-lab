package dev.saberahmilab.hiddenworld.control

import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeConfig
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.comm.MemoryTokenStore
import dev.saberahmilab.comm.OkHttpWsFactory
import dev.saberahmilab.comm.bool
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.obj
import dev.saberahmilab.comm.str
import dev.saberahmilab.core.hud.HudIssueSeverity
import dev.saberahmilab.core.hud.HudValidator
import dev.saberahmilab.hiddenworld.domain.DecoderState
import dev.saberahmilab.hiddenworld.domain.HiddenHud
import dev.saberahmilab.hiddenworld.domain.HiddenProtocol
import dev.saberahmilab.hiddenworld.domain.PcLink
import dev.saberahmilab.hiddenworld.domain.Phase
import dev.saberahmilab.hiddenworld.domain.PuzzleSecret
import dev.saberahmilab.hiddenworld.domain.SecretState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 実際の PC サーバー（07-hidden-world/desktop）との結合テスト。サーバーを起動して環境変数を渡したときだけ動く:
 *   cd 07-hidden-world/desktop && npm start   （表示された Operator 画面の URL の #token= 以降を使う）
 *   HW_IT_PORT=8702 HW_IT_TOKEN=<token> で単体テストを実行
 * Operator は同じテストの中で PC のコンソールトークンを使って接続し、ペアリングコードを受け取って Decoder を接続する。
 * 未設定ならスキップする（失敗扱いにはしない。結果報告ではスキップと明記する）。
 * ブラウザの Operator 画面を開いたままだと Operator 役が重複するため、画面は閉じておく。
 */
class PcServerIntegrationTest {
    private val port = System.getenv("HW_IT_PORT")?.toIntOrNull()
    private val consoleToken = System.getenv("HW_IT_TOKEN")?.takeIf { it.isNotBlank() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = { System.nanoTime() / 1_000_000 }

    @AfterTest
    fun tearDown() = scope.cancel()

    /** テスト内の Operator（ブラウザ画面の代わり）。PC の公開状態（publicObjects を含む）を読み、操作を 1 つずつ送る。 */
    private inner class Operator {
        val client = BridgeClient(
            BridgeConfig(HiddenProtocol.bridgeUrl(port!!), HiddenProtocol.APP_ID, "operator", "jvm-integration-operator"),
            MemoryTokenStore().also { it.save(consoleToken) }, scope, clock, OkHttpWsFactory(),
        )
        @Volatile var pub: JsonObject? = null
        @Volatile var pairingCode: String? = null
        val results = java.util.concurrent.ConcurrentHashMap<String, JsonObject>()
        val raw = java.util.concurrent.ConcurrentLinkedQueue<String>()

        fun start() {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                client.messages.collect { env ->
                    raw += env.payload.toString()
                    when (env.type) {
                        HiddenProtocol.T_PUBLIC -> pub = env.payload
                        "game.pairing" -> pairingCode = env.payload.str("code")
                        HiddenProtocol.T_RESULT -> env.payload.str("commandId")?.let { results[it] = env.payload }
                    }
                }
            }
            client.start(null)
        }

        fun control(action: String, vararg extra: Pair<String, Any?>) {
            client.send("game.control", jsonObj("action" to action, *extra))
            Thread.sleep(150)
        }

        /** 操作を送り、結果を待つ。 */
        fun act(action: String, target: Any?): JsonObject {
            val p = pub!!
            val cid = "it-" + UUID.randomUUID()
            client.send(
                HiddenProtocol.T_ACTION,
                jsonObj("commandId" to cid, "puzzleId" to p.str("puzzleId"), "action" to action, "target" to target, "expectedRevision" to p.long("revision")),
            )
            val r = await("Operator の結果 $action $target") { results[cid] }
            // 次の操作は更新後の revision で送る
            await("公開状態の更新") { pub?.long("revision")?.takeIf { it >= (r.long("revision") ?: 0) } }
            return r
        }
    }

    private fun <T : Any> await(what: String, timeoutMs: Long = 8_000, get: () -> T?): T {
        val until = clock() + timeoutMs
        while (clock() < until) {
            get()?.let { return it }
            Thread.sleep(10)
        }
        error("待ち切れませんでした: $what")
    }

    private fun awaitDecoder(c: DecoderController, what: String, cond: (DecoderState) -> Boolean): DecoderState =
        await(what) { c.state.value.takeIf(cond) }

    /** Decoder の秘密と Operator の盤面から、正解の操作列を作る（人が声で伝える内容を機械で代行する）。 */
    private fun solve(secret: SecretState, objects: JsonObject): List<Pair<String, Any>> = when (val s = secret.payload) {
        is PuzzleSecret.Wiring -> {
            val panelId = objects.str("panelId")!!
            val order = s.entries.first { it.panelId == panelId }.order
            val terminals = (objects["terminals"] as JsonArray).map { it.jsonObject.str("glyph")!! }
            order.map { g -> "connect" to terminals.indexOf(g) }
        }
        is PuzzleSecret.Route -> routeMoves(s, objects.str("position")!!).map { "move" to it }
        is PuzzleSecret.Frequency -> {
            val lamps = (objects["lamps"] as JsonArray).joinToString("") { if (it.jsonPrimitive.booleanOrNull == true) "●" else "○" }
            val band = s.entries.first { it.lamps == lamps }
            listOf("setValue" to band.low, "lock" to 0)
        }
    }

    private fun routeMoves(r: PuzzleSecret.Route, from: String): List<String> {
        fun cell(c: Int, row: Int) = "${'A' + c}${row + 1}"
        val dirs = listOf("N" to (0 to -1), "E" to (1 to 0), "S" to (0 to 1), "W" to (-1 to 0))
        val prev = mutableMapOf<String, Pair<String, String>>()
        val queue = ArrayDeque(listOf(from))
        val seen = mutableSetOf(from)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (cur == r.exit) break
            val c = cur[0] - 'A'
            val row = cur.substring(1).toInt() - 1
            for ((d, v) in dirs) {
                val nc = c + v.first
                val nr = row + v.second
                if (nc !in 0 until r.size || nr !in 0 until r.size) continue
                val n = cell(nc, nr)
                if (n in seen || n in r.hazards) continue
                seen += n
                prev[n] = cur to d
                queue.addLast(n)
            }
        }
        val path = mutableListOf<String>()
        var at = r.exit
        while (at != from) {
            val (p, d) = prev[at] ?: error("出口までの安全な道がありません")
            path.add(0, d)
            at = p
        }
        return path
    }

    @Test
    fun `実サーバーでチュートリアルから脱出まで遊び 秘密は Operator に届かない`() {
        assumeTrue("HW_IT_PORT と HW_IT_TOKEN が未設定のためスキップ", port != null && consoleToken != null)
        val op = Operator()
        op.start()
        await("Operator の接続") { op.client.state.value.takeIf { it is BridgeState.Ready } }
        // 前回の実行の残りがあればロビーへ戻す（失敗しても構わない）
        op.control("abort")
        op.control("toLobby")
        op.control("setDifficulty", "difficulty" to "normal")
        op.control("setTutorial", "tutorial" to true)
        val code = await("ペアリングコード") { op.pairingCode }

        val c = DecoderController(
            scope, clock,
            bridgeFactory = { p ->
                BridgeClient(
                    BridgeConfig(HiddenProtocol.bridgeUrl(p), HiddenProtocol.APP_ID, HiddenProtocol.ROLE_DECODER, "jvm-integration-decoder"),
                    MemoryTokenStore(), scope, clock, OkHttpWsFactory(),
                )
            },
        )
        c.start()
        // Decoder が組み立てた HUD をすべて検証する
        val hudErrors = java.util.concurrent.ConcurrentLinkedQueue<String>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            c.hudScene.collect { scene ->
                HudValidator.validate(scene).filter { it.severity == HudIssueSeverity.ERROR }.forEach { hudErrors += it.toString() }
            }
        }
        c.connectPc(port!!, code)
        awaitDecoder(c, "Decoder の接続と状態受信") { it.pcLink == PcLink.READY && it.pub?.phase == Phase.LOBBY }
        await("Operator から Decoder が見える") { op.pub?.obj("roles")?.bool("decoder")?.takeIf { it } }

        op.control("start")
        val solvedKinds = mutableListOf<String>()
        var decoderChecksDone = false
        var mistakes = 0
        repeat(4) { index ->
            // 0: チュートリアル、1〜3: 本編
            val expectedPhase = if (index == 0) Phase.TUTORIAL else Phase.STAGE
            val s = awaitDecoder(c, "問題 $index の秘密") {
                it.pub?.phase == expectedPhase && it.pub?.stage == index && it.secret != null && it.secret.puzzleId == it.pub.puzzleId
            }
            val objects = await("Operator の盤面 $index") { op.pub?.takeIf { it.str("puzzleId") == s.secret!!.puzzleId }?.obj("publicObjects") }
            solvedKinds += s.secret!!.kind.wire

            if (index == 1 && !decoderChecksDone) {
                decoderChecksDone = true
                // ページ切替: Operator にも Decoder の表示ページが伝わる
                c.nextPage()
                awaitDecoder(c, "ページ 2") { it.secret?.hintPage == 1 }
                await("Operator に表示ページ") { op.pub?.obj("decoderPage")?.long("page")?.takeIf { it == 1L } }
                await("HUD のページ表示") { c.hudScene.value.texts[HiddenHud.Ids.HINT]?.text?.takeIf { it.startsWith("P2/") } }
                // 合図: Operator 画面に目標つきで出る
                c.mark("C4")
                await("Operator に合図") { op.pub?.obj("mark")?.str("target")?.takeIf { it == "C4" } }
                // ヒント: 本編では数える
                c.useHint()
                awaitDecoder(c, "ヒント受信") { it.secret?.hints?.isNotEmpty() == true && it.pub?.hintsUsed == 1 }
                await("HUD のヒント表示") { c.hudScene.value.texts[HiddenHud.Ids.BODY]?.text?.takeIf { it.contains("ヒント: ") } }
            }

            for ((action, target) in solve(s.secret, objects)) {
                val r = op.act(action, target)
                assertEquals(true, r.bool("accepted"), "Operator の操作 $action $target: $r")
                if (r.str("consequence") == "mistake") mistakes++
            }
        }
        val result = await("結果", 15_000) { op.pub?.takeIf { it.str("phase") == "RESULT" }?.obj("result") }
        assertEquals("escaped", result.str("outcome"))
        assertEquals(3L, result.long("stagesCleared"))
        assertEquals(0, mistakes, "正解の操作列で誤操作が出ました")
        assertEquals(1L, result.long("hintsUsed"))
        // 状態の更新と HUD の組み立ては順に起こるので、HUD 側を待つ
        await("Decoder の結果表示") { c.hudScene.value.texts[HiddenHud.Ids.TITLE]?.text?.takeIf { it == "結果: 脱出成功" } }
        assertEquals(setOf("wiring", "route", "frequency"), solvedKinds.drop(1).toSet())

        // 情報分離: Operator が受け取った全メッセージに秘密の項目が無い
        val leaked = op.raw.filter { msg -> listOf("privatePayload", "\"hazards\"", "\"entries\"", "\"hints\"").any { it in msg } }
        assertTrue(leaked.isEmpty(), "Operator に秘密が届いています: ${leaked.take(1)}")
        assertTrue(hudErrors.isEmpty(), "HUD の検証エラー: ${hudErrors.take(3)}")

        println("Decoder 操作の応答 RTT: ${c.tracker.rttStats()}（JVM・ループバック。BLE 区間を含まない）")
        c.shutdown()
        op.client.stop()
        Thread.sleep(200)
    }
}

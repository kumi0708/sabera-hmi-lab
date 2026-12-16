package dev.saberahmilab.core.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CanvasPacketPlannerTest {

    private fun text(id: Int, body: String, y: Int = 16 + id * 40) = HudText(id, 16, y, 544, 36, body)

    private fun image(id: Int, key: String) =
        HudImage(id, 16, 16, 32, 32, ByteArray(32 * 32) { 0x7F }, key)

    @Test
    fun `全体再描画は sendCanvas から始まり 全消去込みで 190 バイト以内`() {
        // 日本語 50 文字 = 150 バイト。2つで 1 パケットを超える。
        val long = "あ".repeat(50)
        val scene = HudScene.of(listOf(text(0, long), text(1, long), text(2, "OK")))
        val ops = CanvasPacketPlanner.plan(null, scene)

        assertIs<CanvasOp.ReplaceTexts>(ops[0])
        ops.forEach { assertTrue(it.textPayloadBytes() <= CanvasLimits.TEXT_PAYLOAD_LIMIT, "$it") }
        val allIds = ops.flatMap {
            when (it) {
                is CanvasOp.ReplaceTexts -> it.texts
                is CanvasOp.UpdateTexts -> it.texts
                else -> emptyList()
            }
        }.map { it.id }
        assertEquals(listOf(0, 1, 2), allIds)
    }

    @Test
    fun `差分が無ければ何も送らない`() {
        val scene = HudScene.of(listOf(text(0, "MACHINE"), text(1, "RUN")))
        val sent = CanvasPacketPlanner.plan(null, scene).fold(SentCanvasState.Blank) { s, op -> s.after(op) }
        assertEquals(emptyList(), CanvasPacketPlanner.plan(sent, scene))
    }

    @Test
    fun `変わった要素だけを部分更新し 消えた要素は空本文で消す`() {
        val before = HudScene.of(listOf(text(0, "A"), text(1, "B"), text(2, "C")))
        val sent = CanvasPacketPlanner.plan(null, before).fold(SentCanvasState.Blank) { s, op -> s.after(op) }
        val after = HudScene.of(listOf(text(0, "A"), text(1, "B2")))

        val ops = CanvasPacketPlanner.plan(sent, after)
        assertEquals(1, ops.size)
        val update = assertIs<CanvasOp.UpdateTexts>(ops[0])
        assertEquals(listOf(2 to "", 1 to "B2"), update.texts.map { it.id to it.text })

        val applied = ops.fold(sent) { s, op -> s.after(op) }
        assertEquals(after.texts, applied.texts)
    }

    @Test
    fun `画像は内容キーで差分を取り 削除を先に行う`() {
        val before = HudScene.of(listOf(text(0, "T")), listOf(image(0, "a"), image(1, "b")))
        val sent = CanvasPacketPlanner.plan(null, before).fold(SentCanvasState.Blank) { s, op -> s.after(op) }
        val after = HudScene.of(listOf(text(0, "T")), listOf(image(0, "a2")))

        val ops = CanvasPacketPlanner.plan(sent, after)
        assertEquals(listOf(CanvasOp.RemoveImage(1), CanvasOp.PutImage(image(0, "a2"))), ops)
    }

    @Test
    fun `パケット分割は上限ちょうどを許し 超えたら分ける`() {
        // 本文 83 バイト + 12 = 95。2 つで 190 ちょうど。
        val t = List(3) { text(it, "x".repeat(83)) }
        val batches = CanvasPacketPlanner.pack(t, firstLimit = 190)
        assertEquals(listOf(2, 1), batches.map { it.size })
    }
}

package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.str
import dev.saberahmilab.hiddenworld.Fixtures
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HiddenProtocolTest {

    @Test
    fun `公開状態を読み 未知の phase や難易度は捨てる`() {
        val pub = HiddenCodec.parsePublic(Fixtures.publicPayload())!!
        assertEquals(Phase.STAGE, pub.phase)
        assertEquals(PuzzleKind.WIRING, pub.kind)
        assertEquals("0/4 接続", pub.progress!!.text)
        assertTrue(pub.operatorConnected)
        assertNull(HiddenCodec.parsePublic(JsonObject(Fixtures.publicPayload() + ("phase" to kotlinx.serialization.json.JsonPrimitive("WARP")))))
        assertNull(HiddenCodec.parsePublic(JsonObject(Fixtures.publicPayload() + ("difficulty" to kotlinx.serialization.json.JsonPrimitive("extreme")))))
        assertNull(HiddenCodec.parsePublic(JsonObject(Fixtures.publicPayload() + ("kind" to kotlinx.serialization.json.JsonPrimitive("maze")))))
    }

    @Test
    fun `秘密を読み 役割違い・種類の不一致・範囲外のページは捨てる`() {
        val m = HiddenCodec.parseSecret(Fixtures.wiringSecret(hintPage = 1))
        assertIs<SecretMessage.Puzzle>(m)
        val w = assertIs<PuzzleSecret.Wiring>(m.secret.payload)
        assertEquals(6, w.entries.size)
        assertEquals(listOf("○", "△", "□", "◇"), w.entries[0].order)

        assertEquals(SecretMessage.NoPuzzle, HiddenCodec.parseSecret(jsonObj("role" to "decoder", "puzzleId" to null)))
        assertNull(HiddenCodec.parseSecret(JsonObject(Fixtures.wiringSecret() + ("role" to kotlinx.serialization.json.JsonPrimitive("operator")))))
        assertNull(HiddenCodec.parseSecret(JsonObject(Fixtures.wiringSecret() + ("kind" to kotlinx.serialization.json.JsonPrimitive("route")))))
        assertNull(HiddenCodec.parseSecret(Fixtures.wiringSecret(hintPage = 3, pageCount = 3)))
    }

    @Test
    fun `操作の payload は expectedRevision を付けない`() {
        val p = HiddenCodec.actionPayload("c1", "p1", DecoderAction.PAGE, 2)
        assertEquals("page", p.str("action"))
        assertEquals(2, p.long("target"))
        assertNull(p["expectedRevision"])
        val h = HiddenCodec.actionPayload("c2", "p1", DecoderAction.HINT)
        assertNull(h["target"])
        assertFailsWith<IllegalArgumentException> { HiddenCodec.actionPayload("c3", "p1", DecoderAction.MARK, 1.5) }
    }

    @Test
    fun `結果を読み 理由コードを日本語にする`() {
        val r = HiddenCodec.parseResult(jsonObj("commandId" to "c1", "accepted" to false, "reason" to "NO_HINTS", "reasonText" to "x", "revision" to 4))!!
        assertEquals(RejectReason.NO_HINTS, r.reason)
        assertEquals("ヒントが残っていません", r.reason!!.ja)
        val unknown = HiddenCodec.parseResult(jsonObj("commandId" to "c1", "accepted" to false, "reason" to "NEW_REASON"))!!
        assertNull(unknown.reason)
        assertEquals("NEW_REASON", unknown.reasonCode)
    }

    @Test
    fun `連続タップでは結果待ちのページを起点に進める`() {
        val pub = HiddenCodec.parsePublic(Fixtures.publicPayload())!!
        val sec = (HiddenCodec.parseSecret(Fixtures.wiringSecret()) as SecretMessage.Puzzle).secret
        var s = DecoderState(pcLink = PcLink.READY, pub = pub, secret = sec)
        assertEquals(1, DecoderViews.nextPage(s, 1))
        assertEquals(2, DecoderViews.nextPage(s, -1))
        s = DecoderReducer.reduce(s, DecoderEvent.Sent(PendingAction("c1", DecoderAction.PAGE, "p1", 1, 0)))
        assertEquals(2, DecoderViews.nextPage(s, 1))
        // 結果が来たら PC の hintPage が正になる
        s = DecoderReducer.reduce(s, DecoderEvent.Result(ActionResult("c1", true, "page", null, null, null, 3), 10))
        assertEquals(1, DecoderViews.nextPage(s, 1))
    }

    @Test
    fun `結果が来ない操作は時間切れにし 切断では結果不明として捨てる`() {
        val pub = HiddenCodec.parsePublic(Fixtures.publicPayload())!!
        var s = DecoderState(pcLink = PcLink.READY, pub = pub)
        s = DecoderReducer.reduce(s, DecoderEvent.Sent(PendingAction("c1", DecoderAction.MARK, "p1", null, 0)))
        s = DecoderReducer.reduce(s, DecoderEvent.Tick(DecoderReducer.RESULT_TIMEOUT_MS))
        assertEquals(1, s.pending.size)
        s = DecoderReducer.reduce(s, DecoderEvent.Tick(DecoderReducer.RESULT_TIMEOUT_MS + 1))
        assertTrue(s.pending.isEmpty())
        assertEquals(FeedbackKind.TIMEOUT, s.feedback!!.kind)

        s = DecoderReducer.reduce(s, DecoderEvent.Sent(PendingAction("c2", DecoderAction.HINT, "p1", null, 0)))
        s = DecoderReducer.reduce(s, DecoderEvent.SessionEnded(5))
        assertTrue(s.pending.isEmpty())
        assertEquals(FeedbackKind.LOST, s.feedback!!.kind)
    }

    @Test
    fun `問題が変わると古い問題への待ちを捨て 未接続では HUD を未接続表示にする`() {
        var s = DecoderState(pcLink = PcLink.READY, pub = HiddenCodec.parsePublic(Fixtures.publicPayload())!!)
        s = DecoderReducer.reduce(s, DecoderEvent.Sent(PendingAction("c1", DecoderAction.PAGE, "p1", 1, 0)))
        s = DecoderReducer.reduce(s, DecoderEvent.Public(HiddenCodec.parsePublic(Fixtures.publicPayload(puzzleId = "p2", kind = "route"))!!, 1))
        assertTrue(s.pending.isEmpty())
        assertEquals(s.pub, DecoderViews.hudPublic(s))
        assertNull(DecoderViews.hudPublic(s.copy(pcLink = PcLink.STALE)))
        // ロビー・結果では操作できない
        assertTrue(DecoderViews.canAct(s))
        val lobby = s.copy(pub = HiddenCodec.parsePublic(Fixtures.publicPayload(phase = "LOBBY", puzzleId = null, kind = null))!!)
        assertTrue(!DecoderViews.canAct(lobby))
    }
}

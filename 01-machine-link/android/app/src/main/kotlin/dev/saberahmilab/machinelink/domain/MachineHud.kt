package dev.saberahmilab.machinelink.domain

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.hud.GlassFontProfile
import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText
import dev.saberahmilab.core.hud.HudTextLayout

/**
 * グラスの HUD（SPEC 3章）。上段 y=16–50: MACHINE LINK と SIM/LIVE、中段 y=64–240: 対象・状態・速度、
 * 下段 y=260–344: ACK/拒否理由と操作案内。異常は点滅に頼らず FAULT と原因を文字で出す。
 *
 * 文字の実寸は未確認のため、推定プロファイル（実機より大きめ）で全行が 1 行に収まるよう幅で切り詰める。
 */
object MachineHud {
    object Ids {
        const val TITLE = 0
        const val MODE = 1
        const val TARGET = 2
        const val STATE = 3
        const val SPEED = 4
        const val INFO = 5
        const val RESULT = 6
        const val HINT = 7
    }

    private const val M = 16
    private const val W = 576 - M * 2
    private const val LINE_H = 34

    // 行の配置（設計値。実機で調整する）
    private val TITLE = Slot(M, 16, 270)
    private val MODE = Slot(300, 16, 576 - M - 300)
    private val TARGET = Slot(M, 64, W)
    private val STATE = Slot(M, 104, W)
    private val SPEED = Slot(M, 144, W)
    private val INFO = Slot(M, 184, W)
    private val RESULT = Slot(M, 260, W)
    private val HINT = Slot(M, 300, W)

    /** 操作結果を下段に出しておく時間。 */
    const val FEEDBACK_SHOW_MS = 8_000L

    const val HINT_OPERATE = "タップ:次 2回:前 長押し:停止"

    private data class Slot(val x: Int, val y: Int, val width: Int)

    /**
     * @param modeLabel グラス経路の表示（SIM / LIVE）。取り違え防止のため常に出す。
     */
    fun compose(
        s: OperatorState,
        now: Long,
        modeLabel: String,
        profile: GlassFontProfile = GlassFontProfile.ASSUMED,
    ): HudScene {
        val texts = mutableListOf<HudText>()
        fun put(id: Int, slot: Slot, body: String) {
            if (body.isNotBlank()) texts += HudText(id, slot.x, slot.y, slot.width, LINE_H, fitWidth(body, slot.width, profile))
        }

        put(Ids.TITLE, TITLE, "MACHINE LINK")
        put(Ids.MODE, MODE, "$modeLabel · ${s.pcLink.ja}")

        val v = if (s.pcLink == PcLink.READY) OperatorViews.view(s, s.selected, now) else null
        if (v == null) {
            put(Ids.TARGET, TARGET, if (s.pcLink == PcLink.READY) "状態を受信中…" else s.pcLink.ja)
            put(Ids.STATE, STATE, "操作できません")
            put(Ids.HINT, HINT, if (s.pcLink == PcLink.NEEDS_PAIRING) "スマホでペアリングコードを入力" else "スマホで PC への接続を確認")
            return HudScene.of(texts)
        }

        val eq = v.state
        val index = EquipmentId.entries.indexOf(eq.id) + 1
        put(Ids.TARGET, TARGET, "$index/${EquipmentId.entries.size} ${eq.name}")
        put(Ids.STATE, STATE, stateLine(v))
        put(Ids.SPEED, SPEED, "速度 ${eq.speedPct.toString().padStart(3)}% ${gauge(eq.speedPct)}")
        put(Ids.INFO, INFO, infoLine(s, v, now))

        val fb = s.feedback
        if (fb != null && now - fb.atMs <= FEEDBACK_SHOW_MS && (fb.equipmentId == null || fb.equipmentId == eq.id)) {
            put(Ids.RESULT, RESULT, "${fb.equipmentId?.tag ?: ""} ${fb.hud}".trim())
        }
        put(Ids.HINT, HINT, HINT_OPERATE)
        return HudScene.of(texts)
    }

    fun stateLine(v: EquipmentView): String {
        val eq = v.state
        val p = v.pending
        return when {
            p?.action == Action.START -> if (p.acceptedAtMs == null) "PENDING 開始要求中" else "PENDING 実行確認待ち"
            p != null -> "${v.displayMode} ${p.action.ja}要求中"
            eq.mode == Mode.FAULT && eq.faultCode != null -> "FAULT ${eq.faultCode.name} ${eq.faultCode.ja}"
            eq.mode == Mode.ARMED -> "ARMED 残り${v.armRemainingSec ?: 0}秒 スマホで開始"
            eq.mode == Mode.STOPPED && eq.stopReason == "WATCHDOG" -> "STOPPED 通信途絶で停止"
            eq.mode == Mode.STOPPED && eq.stopReason == "OPERATOR" -> "STOPPED 操作で停止"
            else -> eq.mode.name
        }
    }

    private fun infoLine(s: OperatorState, v: EquipmentView, now: Long): String {
        if (OperatorViews.isSnapshotStale(s, now)) {
            val age = OperatorViews.snapshotAgeMs(s, now)?.let { (it / 1000).toString() } ?: "?"
            return "状態が古い（${age}秒前）"
        }
        val eq = v.state
        if (eq.mode == Mode.FAULT) return if (eq.faultActive) "原因あり 解消後にリセット" else "原因解消 スマホでリセット"
        return "処理 ${eq.count}個  rev ${eq.revision}"
    }

    /** 10 段の横ゲージ。記号の字形は実機未確認のため ASCII だけを使う。 */
    fun gauge(speedPct: Int): String {
        val n = (speedPct.coerceIn(0, 100) + 5) / 10
        return "[" + "#".repeat(n) + "-".repeat(10 - n) + "]"
    }

    /** 推定プロファイルで幅に収まるよう末尾を「…」で切り詰める。 */
    fun fitWidth(text: String, widthPx: Int, profile: GlassFontProfile = GlassFontProfile.ASSUMED): String {
        if (HudTextLayout.fitsOneLine(text, widthPx, profile)) return text
        val ellipsis = "…"
        val budget = widthPx - HudTextLayout.widthOf(ellipsis, profile)
        val sb = StringBuilder()
        var w = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val cw = profile.advanceOf(cp)
            if (w + cw > budget) break
            sb.appendCodePoint(cp)
            w += cw
            i += Character.charCount(cp)
        }
        return sb.toString().trimEnd() + ellipsis
    }
}

/** グラス入力の意味（MASTER_SPEC 5.1）。開始はスマホの明示確認だけで行い、グラスからは起動しない。 */
enum class GlassIntent { SELECT_NEXT, SELECT_PREVIOUS, STOP_SELECTED }

object GlassControls {
    fun intentFor(kind: GestureKind): GlassIntent = when (kind) {
        GestureKind.TAP -> GlassIntent.SELECT_NEXT
        GestureKind.DOUBLE_TAP -> GlassIntent.SELECT_PREVIOUS
        // 長押しは停止（安全側）。重大な起動操作には割り当てない
        GestureKind.HOLD -> GlassIntent.STOP_SELECTED
    }
}

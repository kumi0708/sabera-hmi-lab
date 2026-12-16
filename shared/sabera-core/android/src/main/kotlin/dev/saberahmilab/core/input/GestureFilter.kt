package dev.saberahmilab.core.input

import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassGesture

/**
 * グラスのタッチ入力を整える。
 *
 * - チャタリング抑止: 同じ種類が [chatterWindowMs] 以内に続いたら捨てる。
 * - タップとダブルタップの競合: 実機がダブルタップの前にシングルタップも通知するかは**未確認**。
 *   [deferTapForDoubleTapMs] > 0 にすると、シングルタップをその時間だけ保留し、
 *   保留中にダブルタップが来たらシングルタップを捨てる。0 なら SDK の通知をそのまま使う。
 *
 * 時刻は呼び出し側が渡す（テストで決定的に扱うため）。
 */
class GestureFilter(
    private val chatterWindowMs: Long = 120,
    private val deferTapForDoubleTapMs: Long = 0,
) {
    private val lastAccepted = mutableMapOf<GestureKind, Long>()
    private var heldTap: GlassGesture? = null

    /** 入力を1件受け取り、確定した入力を返す（0〜2件）。 */
    fun accept(g: GlassGesture): List<GlassGesture> {
        val out = mutableListOf<GlassGesture>()
        out += flush(g.atMs)
        val last = lastAccepted[g.kind]
        if (last != null && g.atMs - last < chatterWindowMs) return out
        lastAccepted[g.kind] = g.atMs

        if (deferTapForDoubleTapMs > 0) {
            when (g.kind) {
                GestureKind.TAP -> {
                    heldTap = g
                    return out
                }
                GestureKind.DOUBLE_TAP -> heldTap = null
                GestureKind.HOLD -> Unit
            }
        }
        out += g
        return out
    }

    /** 保留中のシングルタップが期限を過ぎていれば確定させる。定期的に呼ぶ。 */
    fun flush(nowMs: Long): List<GlassGesture> {
        val tap = heldTap ?: return emptyList()
        return if (nowMs - tap.atMs >= deferTapForDoubleTapMs) {
            heldTap = null
            listOf(tap)
        } else {
            emptyList()
        }
    }

    /** 保留中の入力があれば、確定させる時刻（ms）。 */
    fun nextDeadlineMs(): Long? = heldTap?.let { it.atMs + deferTapForDoubleTapMs }
}

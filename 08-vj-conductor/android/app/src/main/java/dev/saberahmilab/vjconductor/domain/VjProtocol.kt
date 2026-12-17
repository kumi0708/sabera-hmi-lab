package dev.saberahmilab.vjconductor.domain

object VjProtocol {
    const val APP_ID = "vjconductor"
    const val DEFAULT_PORT = 8707

    // メッセージタイプ
    const val T_CONTROL = "vj.control"
    const val T_TRIGGER = "vj.trigger"
    const val T_STATE = "vj.state"

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** 5つのビジュアルシーン */
enum class VjScene(val id: String, val ja: String) {
    PARTICLES("particles", "パーティクル"),
    RIPPLE("ripple", "リップル"),
    TUNNEL("tunnel", "トンネル"),
    FLUID("fluid", "フルイド"),
    DOT_GRID("dot_grid", "ドットグリッド"),
}

/** シーン切り替えモード */
enum class TransitionMode(val id: String, val ja: String) {
    CUT("cut", "カット"),
    CROSSFADE("crossfade", "クロスフェード"),
    BEAT_SYNC("beat_sync", "ビート同期"),
}

/** 入力ロック状態 */
enum class InputLock { UNLOCKED, LOCKED }

/** PC連携状態 */
enum class PcLink { DISCONNECTED, CONNECTING, READY }

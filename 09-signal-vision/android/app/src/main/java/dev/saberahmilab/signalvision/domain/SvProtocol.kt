package dev.saberahmilab.signalvision.domain

object SvProtocol {
    const val APP_ID = "signalvision"
    const val DEFAULT_PORT = 8710

    const val T_SIGNAL_FRAME = "signal.frame"
    const val T_SIGNAL_INJECT = "signal.inject"
    const val T_SIGNAL_MODE = "signal.mode"

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** 信号状態（研究用内部状態） */
enum class SignalPhase(val ja: String) {
    RED("赤"),
    GREEN("青"),
    TRANSITION("遷移"),
    UNKNOWN("不明"),
}

/** データソースモード */
enum class SourceMode(val ja: String) {
    SIM("シミュレーター"),
    REPLAY("リプレイ"),
    LIVE_AUTHORIZED("認可済みLIVE"),
}

/** データ鮮度状態 */
enum class FreshnessState(val ja: String) {
    NO_SOURCE("ソースなし"),
    FRESH("新鮮"),
    STALE("古い"),
    INVALID("無効"),
    DISCONNECTED("切断"),
}

/** 注入フォルト種別 */
enum class FaultKind(val ja: String) {
    NONE("なし"),
    DELAY("遅延"),
    DROP("欠落"),
    REORDER("順序逆転"),
    WRONG_ID("異ID"),
}

/** 信号フレーム */
data class SignalFrame(
    val frameId: String,
    val intersectionId: String,
    val phase: SignalPhase,
    val timestampMs: Long,
    val receivedAtMs: Long,
    val sourceMode: SourceMode,
    val faultKind: FaultKind = FaultKind.NONE,
)

package dev.saberahmilab.core.glass

/**
 * グラスとの接続経路。HUD とスマホ画面に必ず表示する（SIM と LIVE を取り違えないため）。
 */
enum class TransportKind(val label: String) {
    /** 本プロジェクトのシミュレーター。応答時間は実機の結果ではない。 */
    SIMULATOR("SIM"),

    /** 公式 SDK 経由の実機。 */
    SDK("LIVE"),
}

/** MASTER_SPEC 5.1 の接続状態。 */
enum class LinkPhase {
    DISCONNECTED,
    CONNECTING,

    /** 接続済みで、まだ HUD を開いていない。 */
    READY,

    /** HUD を表示中。 */
    ACTIVE,

    /** 接続は維持しているが、送信滞留などで品質が落ちている。 */
    DEGRADED,
}

/** 接続できない・切れた原因。UI で原因別に表示する。 */
enum class LinkIssue(val messageJa: String) {
    NONE(""),
    PERMISSION_DENIED("Bluetooth の権限がありません"),
    BLUETOOTH_OFF("Bluetooth がオフです"),
    NO_REGISTERED_DEVICE("登録済みのグラスがありません"),
    PAUSED_FOR_OTHER_APP("接続を他のアプリに譲っています"),
    SELECTION_CANCELLED("グラスの選択がキャンセルされました"),
    LINK_LOST("グラスとの接続が切れました"),
    USER_DISCONNECTED("切断しました"),
    SEND_BACKLOG("表示更新が滞留しています"),
    SIMULATED_FAULT("シミュレーターで障害を注入中"),
}

data class GlassLinkState(
    val phase: LinkPhase,
    val issue: LinkIssue = LinkIssue.NONE,
    val deviceName: String? = null,
) {
    /** SDK にコマンドを渡せる状態か。 */
    val canSend: Boolean get() = phase == LinkPhase.READY || phase == LinkPhase.ACTIVE || phase == LinkPhase.DEGRADED

    companion object {
        val Disconnected = GlassLinkState(LinkPhase.DISCONNECTED)
    }
}

/** グラスのタッチ操作（SDK の GestureType に対応する本プロジェクトの型）。 */
enum class GestureKind { TAP, DOUBLE_TAP, HOLD }

/** 入力の出どころ。実機入力とシミュレーター入力をログ上で区別する。 */
enum class InputSource { GLASS, SIMULATOR, PHONE, REPLAY }

data class GlassGesture(
    val kind: GestureKind,
    /** 受信時刻（端末の単調時刻 ms）。 */
    val atMs: Long,
    val source: InputSource,
)

/**
 * IMU サンプル。SDK の ImuData の値をそのまま保持し（raw）、補正値は sensor-fusion 側で別に持つ。
 * 単位: 加速度 mg、角速度 deg/s、ピッチ・ヨー deg。
 */
data class ImuSample(
    /** グラス側の経過時間 ms。並べ替えと間隔計算はこちらを使う（SDK ドキュメント）。 */
    val deviceTimestampMs: Long,
    /** 端末で受け取った単調時刻 ms。 */
    val receivedAtMs: Long,
    val accelXmg: Int,
    val accelYmg: Int,
    val accelZmg: Int,
    val gyroXdps: Float,
    val gyroYdps: Float,
    val gyroZdps: Float,
    val pitchDeg: Float,
    val yawDeg: Float,
    val source: InputSource,
)

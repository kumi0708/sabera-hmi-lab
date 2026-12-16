package dev.saberahmilab.core.glass

import dev.saberahmilab.core.hud.CanvasOp
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * グラスとの経路を抽象化する本プロジェクト独自のインターフェース（公式 SDK の名前ではない）。
 * 実機（SdkGlassTransport）とシミュレーター（SimGlassTransport）で同じドメインロジックを動かす。
 */
interface GlassTransport {
    val kind: TransportKind
    val link: StateFlow<GlassLinkState>
    val gestures: SharedFlow<GlassGesture>
    val imu: SharedFlow<ImuSample>

    /** IMU 送信が有効か（実機では SDK の imuDataStarted）。 */
    val imuStreaming: StateFlow<Boolean>

    /** バッテリー残量 %。未取得なら null。 */
    val batteryPercent: StateFlow<Int?>

    /**
     * キャンバス操作を SDK（またはシミュレーター）のキューへ渡す。
     * 戻り値は「渡せたか」だけで、グラスの受信・表示完了を意味しない。未接続なら false。
     */
    fun execute(op: CanvasOp): Boolean

    /**
     * IMU 送信の希望状態。再接続後は実装側が自動で再要求する（SDK は切断で送信を止めるため）。
     */
    fun setImuEnabled(enabled: Boolean)

    /** 送信キューで待っているパケットを取り消す（古い描画を送らないため）。 */
    suspend fun dropPendingSends()
}

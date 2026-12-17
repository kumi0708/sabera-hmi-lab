package dev.saberahmilab.sensorfusionlab.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText
import dev.saberahmilab.fusion.HeadPose
import dev.saberahmilab.fusion.PoseValidity
import kotlin.math.abs

/**
 * エンジン状態を HudScene に変換する。Android 非依存。
 *
 * レイアウト（576×360 ピクセル）:
 *   ID 0  左上 — ソース / 状態
 *   ID 1  右上 — 推定 Hz / 受信数
 *   ID 2  中央左 — Yaw
 *   ID 3  中央右 — Pitch
 *   ID 4  中央下 — 状態補足（校正進捗 / 記録数 など）
 *   ID 5  左下 — 静止フラグ
 *   ID 6  右下 — 記録ラベル
 */
object SflHud {

    private const val W = 180
    private const val H = 36

    fun build(status: SflEngineStatus, nowMs: Long): HudScene {
        val pose = status.pose
        val validity = pose?.validity ?: PoseValidity.NO_DATA

        val sourceLabel = when (status.sourceKind) {
            SourceKind.GLASS -> "LIVE"
            SourceKind.SIMULATOR -> "SIM"
            SourceKind.PHONE -> "PHONE"
            SourceKind.REPLAY -> "REPLAY"
            null -> "---"
        }
        val stateLabel = when (status.state) {
            SflState.IDLE -> "IDLE"
            SflState.CALIBRATING -> "CAL"
            SflState.LIVE -> "LIVE"
            SflState.RECORDING -> "REC"
            SflState.REVIEWING -> "REVIEW"
        }

        val hz = status.streamStats.estimatedIntervalMs?.let { 1000f / it } ?: 0f
        val received = status.streamStats.received

        val yawStr = when {
            validity == PoseValidity.NO_DATA -> "Y: ---"
            validity == PoseValidity.STALE -> "Y: STALE"
            pose != null -> "Y: ${formatDeg(pose.relYawDeg)}"
            else -> "Y: ---"
        }
        val pitchStr = when {
            validity == PoseValidity.NO_DATA -> "P: ---"
            validity == PoseValidity.STALE -> "P: STALE"
            pose != null -> "P: ${formatDeg(pose.relPitchDeg)}"
            else -> "P: ---"
        }

        val subLabel = when (status.state) {
            SflState.CALIBRATING -> "CAL ${(status.calibrationProgress * 100).toInt()}%"
            SflState.RECORDING -> "${status.recordCount} smpl"
            SflState.REVIEWING -> "DONE ${status.recordCount}"
            else -> status.calibrationId?.let { "CAL:OK" } ?: "NO CAL"
        }

        val stationaryLabel = if (pose?.stationary == true) "STILL" else "MOVE"
        val recLabel = if (status.state == SflState.RECORDING) "● REC" else ""

        return HudScene.of(
            texts = listOf(
                HudText(id = 0, x = 8,   y = 8,   width = W, height = H, text = "$sourceLabel $stateLabel"),
                HudText(id = 1, x = 390, y = 8,   width = W, height = H, text = "${hz.toInt()}Hz $received"),
                HudText(id = 2, x = 8,   y = 160, width = W, height = H, text = yawStr),
                HudText(id = 3, x = 390, y = 160, width = W, height = H, text = pitchStr),
                HudText(id = 4, x = 180, y = 200, width = W, height = H, text = subLabel),
                HudText(id = 5, x = 8,   y = 318, width = W, height = H, text = stationaryLabel),
                HudText(id = 6, x = 390, y = 318, width = W, height = H, text = recLabel),
            ),
        )
    }

    private fun formatDeg(deg: Float): String {
        val sign = if (deg >= 0) "+" else "-"
        return "$sign${"%05.1f".format(abs(deg))}"
    }
}

package dev.saberahmilab.sensorfusionlab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.sensorfusionlab.control.SflUiState
import dev.saberahmilab.fusion.PoseValidity

/** 直近 N フレームのヨー・ピッチを折れ線で描画する簡易波形ビュー。 */
@Composable
fun WaveTab(state: SflUiState, modifier: Modifier = Modifier) {
    val pose = state.engineStatus?.pose

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "姿勢波形") {
            if (pose == null || pose.validity == PoseValidity.NO_DATA) {
                Text("グラスを接続すると波形が表示されます", modifier = Modifier.padding(8.dp))
            } else {
                Text(
                    text = "ヨー: %+.1f°  ピッチ: %+.1f°".format(pose.relYawDeg, pose.relPitchDeg),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                // 注意: リアルタイム波形は ViewModel でリングバッファを管理する必要がある。
                // 現時点は単一フレームの棒グラフで代替する（シミュレーターのみ確認、実機未確認）。
                val yawColor  = MaterialTheme.colorScheme.primary
                val pitchColor = MaterialTheme.colorScheme.secondary
                val yaw   = pose.relYawDeg
                val pitch = pose.relPitchDeg
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val scale = size.height / 2f / 90f  // ±90°

                    // ヨー縦棒
                    drawLine(
                        color = yawColor,
                        start = Offset(cx - 40f, cy),
                        end   = Offset(cx - 40f, cy - yaw * scale),
                        strokeWidth = 20f,
                    )
                    // ピッチ縦棒
                    drawLine(
                        color = pitchColor,
                        start = Offset(cx + 40f, cy),
                        end   = Offset(cx + 40f, cy - pitch * scale),
                        strokeWidth = 20f,
                    )
                    // ゼロライン
                    drawLine(
                        color = yawColor.copy(alpha = 0.3f),
                        start = Offset(0f, cy),
                        end   = Offset(size.width, cy),
                        strokeWidth = 1f,
                    )
                }
                Text(
                    text = "青: ヨー  緑: ピッチ（±90° スケール）",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        SectionCard(title = "ジャイロ波形") {
            if (pose == null || pose.validity == PoseValidity.NO_DATA) {
                Text("グラスを接続すると波形が表示されます", modifier = Modifier.padding(8.dp))
            } else {
                Text(
                    text = "X: %+.2f  Y: %+.2f  Z: %+.2f dps".format(
                        pose.gyroDps.first, pose.gyroDps.second, pose.gyroDps.third,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

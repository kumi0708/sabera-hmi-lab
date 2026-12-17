package dev.saberahmilab.sensorfusionlab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.sensorfusionlab.control.SflUiState

@Composable
fun StatsTab(state: SflUiState, modifier: Modifier = Modifier) {
    val stats = state.engineStatus?.streamStats

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "IMU ストリーム統計") {
            if (stats == null) {
                Text("グラスを接続すると統計が表示されます", modifier = Modifier.padding(8.dp))
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MetricTile(label = "受信サンプル",    value = stats.received.toString(),         modifier = Modifier.weight(1f))
                    MetricTile(label = "順序エラー破棄", value = stats.discardedOutOfOrder.toString(), modifier = Modifier.weight(1f))
                    MetricTile(label = "欠落",           value = stats.gaps.toString(),               modifier = Modifier.weight(1f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    MetricTile(
                        label = "推定 Hz",
                        value = stats.estimatedIntervalMs?.let { "%.1f".format(1000f / it) } ?: "---",
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "推定周期 ms",
                        value = stats.estimatedIntervalMs?.let { "%.1f".format(it) } ?: "---",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        SectionCard(title = "ジャイロバイアス (校正値)") {
            val bias = stats?.gyroBiasDps
            if (bias == null || (bias.first == 0f && bias.second == 0f && bias.third == 0f)) {
                Text("校正後に表示されます", modifier = Modifier.padding(8.dp))
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MetricTile(label = "Bias X", value = "%.3f dps".format(bias.first),  modifier = Modifier.weight(1f))
                    MetricTile(label = "Bias Y", value = "%.3f dps".format(bias.second), modifier = Modifier.weight(1f))
                    MetricTile(label = "Bias Z", value = "%.3f dps".format(bias.third),  modifier = Modifier.weight(1f))
                }
            }
        }

        SectionCard(title = "ヨードリフト") {
            val drift = stats?.yawDriftDegPerMin
            if (drift == null) {
                Text("静止校正後に表示されます（5秒以上静止が必要）", modifier = Modifier.padding(8.dp))
            } else {
                MetricTile(label = "ヨードリフト", value = "%.2f deg/min".format(drift))
            }
        }
    }
}

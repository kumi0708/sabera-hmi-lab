package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.gesturestudio.GestureStudioViewModel
import dev.saberahmilab.gesturestudio.domain.EngineState

@Composable
fun DebugTab(vm: GestureStudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val status = state.engineStatus

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("エンジン状態") {
            if (status == null) {
                Text("エンジン未起動")
            } else {
                val tone = when (status.state) {
                    EngineState.ARMED   -> Tone.INFO
                    EngineState.PAUSED  -> Tone.WARN
                    EngineState.CALIBRATING -> Tone.WARN
                    else -> Tone.NEUTRAL
                }
                StatusChip(status.state.name, tone)
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricTile(
                        label = "校正進捗",
                        value = if (status.calibration?.complete == true) "完了" else
                            "${((status.calibration?.yawRangeDeg ?: 0f) * 100).toInt()}%",
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "候補",
                        value = status.candidate ?: "-",
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "スコア",
                        value = if (status.candidateScore >= 0f) "%.2f".format(status.candidateScore) else "-",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        SectionCard("直近の検出") {
            val d = status?.lastDetected
            if (d == null) {
                Text("なし", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("ID: ${d.gestureId}")
                Text("スコア: %.3f / 所要: ${d.durationMs} ms".format(d.score))
                Text("校正 ID: ${d.calibrationId}", style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("DTW 診断（ARMED 時のみ）") {
            Text(
                "動作中に「候補」が更新されます。スコアは正規化 DTW 距離（0=完全一致）。" +
                    "スコアが閾値 (TrainedGesture.threshold) を下回ると認識されます。",
                style = MaterialTheme.typography.bodySmall,
            )
            status?.gestures?.filter { it.enabled && !it.isPreset }?.forEach { g ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(g.name, modifier = Modifier.weight(1f))
                    Text(
                        "閾値 %.2f".format(g.threshold),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } ?: Unit
        }
    }
}

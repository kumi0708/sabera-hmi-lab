package dev.saberahmilab.sensorfusionlab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.sensorfusionlab.SflViewModel
import dev.saberahmilab.sensorfusionlab.control.SflUiState
import dev.saberahmilab.sensorfusionlab.domain.SflState

@Composable
fun RecordTab(state: SflUiState, vm: SflViewModel, modifier: Modifier = Modifier) {
    val engineStatus = state.engineStatus
    val isRecording = engineStatus?.state == SflState.RECORDING
    val isReviewing = engineStatus?.state == SflState.REVIEWING
    val canRecord   = engineStatus?.state == SflState.LIVE

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "IMU 記録") {
            StatusChip(
                text = when {
                    isRecording -> "● 記録中 ${engineStatus?.recordCount ?: 0} smpl"
                    isReviewing -> "記録完了 ${engineStatus?.lastMeta?.sampleCount ?: 0} smpl"
                    canRecord   -> "準備完了"
                    else        -> "校正が必要です"
                },
                tone = when {
                    isRecording -> Tone.WARN
                    isReviewing -> Tone.OK
                    canRecord   -> Tone.INFO
                    else        -> Tone.NEUTRAL
                },
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (!isRecording && !isReviewing) {
                    Button(
                        onClick = { vm.controller.startRecord() },
                        enabled = canRecord,
                    ) {
                        Text("記録開始")
                    }
                }
                if (isRecording) {
                    Button(onClick = { vm.controller.stopRecord() }) {
                        Text("記録停止")
                    }
                }
                if (isReviewing) {
                    Button(onClick = { vm.controller.discardRecord() }) {
                        Text("破棄")
                    }
                }
            }
        }

        SectionCard(title = "最後の記録") {
            val meta = engineStatus?.lastMeta
            if (meta == null) {
                Text("まだ記録がありません", modifier = Modifier.padding(8.dp))
            } else {
                Text("セッション ID: ${meta.sessionId}", style = MaterialTheme.typography.bodyMedium)
                Text("ソース: ${meta.sourceKind}", style = MaterialTheme.typography.bodyMedium)
                Text("サンプル数: ${meta.sampleCount}", style = MaterialTheme.typography.bodyMedium)
                val durationMs = (meta.endMonoMs ?: 0) - meta.startMonoMs
                Text("時間: %.1f 秒".format(durationMs / 1000f), style = MaterialTheme.typography.bodyMedium)
                Text("校正 ID: ${meta.calibrationId}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

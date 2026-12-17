package dev.saberahmilab.sensorfusionlab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
fun CalibrateTab(state: SflUiState, vm: SflViewModel, modifier: Modifier = Modifier) {
    val status = state.engineStatus
    val calibDone = status?.calibrationId != null
    val inProgress = status?.state == SflState.CALIBRATING

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "校正") {
            if (calibDone) {
                StatusChip(text = "校正完了 ${status!!.calibrationId}", tone = Tone.OK)
            } else if (inProgress) {
                StatusChip(text = "校正中…", tone = Tone.INFO)
                LinearProgressIndicator(
                    progress = { status!!.calibrationProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
                Text("グラスを静止させてください（約 3 秒）", modifier = Modifier.padding(bottom = 8.dp))
            } else {
                StatusChip(text = "未校正", tone = Tone.WARN)
            }

            Button(
                onClick = { vm.controller.startCalibrate() },
                enabled = status?.state == SflState.LIVE || status?.state == SflState.CALIBRATING,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(if (inProgress) "再校正" else "校正開始")
            }
        }

        SectionCard(title = "ジャイロバイアス") {
            val bias = status?.streamStats?.gyroBiasDps
            if (bias != null) {
                Text("X: %.3f dps".format(bias.first))
                Text("Y: %.3f dps".format(bias.second))
                Text("Z: %.3f dps".format(bias.third))
            } else {
                Text("校正後に表示されます")
            }
        }

        SectionCard(title = "ヨードリフト") {
            val drift = status?.streamStats?.yawDriftDegPerMin
            if (drift != null) {
                Text("%.2f deg/min".format(drift))
            } else {
                Text("校正後に表示されます")
            }
        }
    }
}

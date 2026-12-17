package dev.saberahmilab.sensorfusionlab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.fusion.PoseValidity
import dev.saberahmilab.sensorfusionlab.SflViewModel
import dev.saberahmilab.sensorfusionlab.control.SflUiState
import dev.saberahmilab.sensorfusionlab.domain.SflState
import dev.saberahmilab.sensorfusionlab.domain.SourceKind
import kotlin.math.abs

@Composable
fun LiveTab(state: SflUiState, vm: SflViewModel, modifier: Modifier = Modifier) {
    val status = state.engineStatus
    val pose = status?.pose

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "ソース") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val srcTone = when (status?.sourceKind) {
                    SourceKind.GLASS     -> Tone.OK
                    SourceKind.SIMULATOR -> Tone.INFO
                    else                 -> Tone.NEUTRAL
                }
                StatusChip(
                    text = status?.sourceKind?.ja ?: "未接続",
                    tone = srcTone,
                )
                val stateTone = when (status?.state) {
                    SflState.LIVE, SflState.REVIEWING -> Tone.OK
                    SflState.RECORDING               -> Tone.WARN
                    SflState.CALIBRATING             -> Tone.INFO
                    else                             -> Tone.NEUTRAL
                }
                StatusChip(
                    text = status?.state?.name ?: "IDLE",
                    tone = stateTone,
                )
            }
        }

        SectionCard(title = "姿勢") {
            if (pose == null || pose.validity == PoseValidity.NO_DATA) {
                Text("データなし（グラスを接続してください）", modifier = Modifier.padding(8.dp))
            } else {
                val validityTone = if (pose.validity == PoseValidity.STALE) Tone.WARN else Tone.OK
                StatusChip(text = pose.validity.name, tone = validityTone)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    MetricTile(
                        label = "ヨー (相対)",
                        value = "%+.1f°".format(pose.relYawDeg),
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "ピッチ (相対)",
                        value = "%+.1f°".format(pose.relPitchDeg),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MetricTile(
                        label = "ジャイロ X",
                        value = "%.1f dps".format(pose.gyroDps.first),
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "ジャイロ Y",
                        value = "%.1f dps".format(pose.gyroDps.second),
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "ジャイロ Z",
                        value = "%.1f dps".format(pose.gyroDps.third),
                        modifier = Modifier.weight(1f),
                    )
                }
                StatusChip(
                    text = if (pose.stationary) "静止" else "移動",
                    tone = if (pose.stationary) Tone.INFO else Tone.NEUTRAL,
                )
            }
        }

        SectionCard(title = "ストリーム") {
            val stats = status?.streamStats
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MetricTile(
                    label = "受信数",
                    value = stats?.received?.toString() ?: "0",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "推定 Hz",
                    value = stats?.estimatedIntervalMs?.let { "%.1f".format(1000f / it) } ?: "---",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "欠落",
                    value = stats?.gaps?.toString() ?: "0",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        SectionCard(title = "操作") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(onClick = { vm.controller.recenter() }) {
                    Text("リセンター")
                }
            }
        }
    }
}

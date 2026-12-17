package dev.saberahmilab.vjconductor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.vjconductor.control.VjUiState
import dev.saberahmilab.vjconductor.domain.InputLock
import dev.saberahmilab.vjconductor.domain.PcLink

@Composable
fun LiveTab(state: VjUiState, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ステータス行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(
                text = when (state.pcLink) {
                    PcLink.READY -> "PC: 接続済"
                    PcLink.CONNECTING -> "PC: 接続中"
                    PcLink.DISCONNECTED -> "PC: 未接続"
                },
                tone = when (state.pcLink) {
                    PcLink.READY -> Tone.OK
                    PcLink.CONNECTING -> Tone.INFO
                    PcLink.DISCONNECTED -> Tone.NEUTRAL
                },
            )
            StatusChip(
                text = if (state.glassConnected) "グラス: 接続済" else "グラス: 未接続",
                tone = if (state.glassConnected) Tone.OK else Tone.NEUTRAL,
            )
            StatusChip(
                text = if (state.inputLock == InputLock.LOCKED) "LOCK" else "LIVE",
                tone = if (state.inputLock == InputLock.LOCKED) Tone.WARN else Tone.INFO,
            )
        }

        // 現在のシーン
        SectionCard(title = "現在のシーン") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = state.currentScene.ja,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "NEXT: ${state.nextScene.ja}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // パラメータ
        SectionCard(title = "パラメータ") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "強度",
                    value = "${(state.intensity * 100).toInt()}%",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "速度",
                    value = "${(state.speed * 100).toInt()}%",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "色相",
                    value = "${(state.colorShift * 360).toInt()}°",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // BPM + ビート
        SectionCard(title = "リズム") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "BPM",
                    value = "${state.bpm.toInt()}",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "ビート",
                    value = "${state.beatCount}/4",
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "モード",
                    value = state.transitionMode.ja,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

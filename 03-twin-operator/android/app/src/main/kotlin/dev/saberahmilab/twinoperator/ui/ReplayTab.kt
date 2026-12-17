package dev.saberahmilab.twinoperator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.twinoperator.ToViewModel
import dev.saberahmilab.twinoperator.control.ToUiState
import dev.saberahmilab.twinoperator.domain.ReplayState

@Composable
fun ReplayTab(state: ToUiState, vm: ToViewModel, modifier: Modifier = Modifier) {
    // スクラバーの最大値を現在の仮想時刻（秒）にする
    val maxSec = (state.simTimeMs / 1000L).coerceAtLeast(1L).toFloat()
    var seekSec by remember(maxSec) { mutableFloatStateOf(maxSec) }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "再生状態") {
            StatusChip(
                text = when (state.replayState) {
                    ReplayState.LIVE      -> "LIVE"
                    ReplayState.PAUSED    -> "停止"
                    ReplayState.REPLAYING -> "REPLAY"
                    ReplayState.WHAT_IF   -> "WHAT-IF"
                },
                tone = when (state.replayState) {
                    ReplayState.LIVE      -> Tone.OK
                    ReplayState.REPLAYING -> Tone.INFO
                    ReplayState.WHAT_IF   -> Tone.WARN
                    ReplayState.PAUSED    -> Tone.NEUTRAL
                },
            )
            Text("仮想時刻: ${state.simTimeMs / 1000}s", modifier = Modifier.padding(top = 4.dp))
        }

        SectionCard(title = "タイムトラベル") {
            Text("シーク先 (s): ${seekSec.toLong()}")
            Slider(
                value = seekSec,
                onValueChange = { seekSec = it },
                valueRange = 0f..maxSec,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Button(
                    onClick = { vm.controller.seek(seekSec.toLong() * 1000L) },
                ) { Text("シーク") }
                Button(
                    onClick = { vm.controller.stopSim() },
                    enabled = state.replayState == ReplayState.LIVE,
                ) { Text("停止") }
                Button(
                    onClick = { vm.controller.resumeFromSeek() },
                    enabled = state.replayState != ReplayState.LIVE,
                ) { Text("再開") }
            }
        }

        SectionCard(title = "説明") {
            Text(
                "スクラバーで過去の仮想時刻に戻ることができます。" +
                "「再開」で現在時刻からの LIVE シミュレーションに戻ります。",
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

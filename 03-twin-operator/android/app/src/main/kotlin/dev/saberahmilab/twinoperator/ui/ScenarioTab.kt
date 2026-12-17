package dev.saberahmilab.twinoperator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.twinoperator.ToViewModel
import dev.saberahmilab.twinoperator.control.ToUiState
import dev.saberahmilab.twinoperator.domain.ScenarioId

@Composable
fun ScenarioTab(state: ToUiState, vm: ToViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "現在のシナリオ") {
            StatusChip(
                text = state.scenario.ja,
                tone = Tone.INFO,
            )
        }

        SectionCard(title = "シナリオ選択") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScenarioId.entries.forEach { s ->
                    Button(
                        onClick = { vm.controller.changeScenario(s) },
                        enabled = s != state.scenario,
                    ) {
                        Text(s.ja)
                    }
                }
            }
        }

        SectionCard(title = "What-if 説明") {
            Text(
                "シナリオを変更すると同一 seed (42) で再シミュレーションを開始します。" +
                "「比較」タブで指標差分を確認できます。",
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

package dev.saberahmilab.vjconductor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.vjconductor.VjViewModel
import dev.saberahmilab.vjconductor.control.VjUiState
import dev.saberahmilab.vjconductor.domain.VjScene

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneTab(state: VjUiState, vm: VjViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "シーン選択") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VjScene.entries.forEach { scene ->
                    FilterChip(
                        selected = state.currentScene == scene,
                        onClick = { vm.setScene(scene) },
                        label = { Text(scene.ja) },
                    )
                }
            }
        }

        SectionCard(title = "次のシーン (キュー)") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VjScene.entries.forEach { scene ->
                    FilterChip(
                        selected = state.nextScene == scene,
                        onClick = { vm.setNextScene(scene) },
                        label = { Text(scene.ja) },
                    )
                }
            }
        }
    }
}

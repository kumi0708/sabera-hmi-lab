package dev.saberahmilab.signalvision.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.signalvision.SvViewModel
import dev.saberahmilab.signalvision.domain.FaultKind

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrameListTab(vm: SvViewModel, modifier: Modifier = Modifier) {
    val frames by vm.frames.collectAsState()
    val selected by vm.selectedFrame.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            "フォルト注入 (研究用シミュレーター)",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FaultKind.entries.forEach { kind ->
                FilterChip(
                    selected = false,
                    onClick = { vm.setFault(kind) },
                    label = { Text(kind.ja) },
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (frames.isEmpty()) {
                item { Text("フレームなし") }
            }
            items(frames.values.sortedByDescending { it.receivedAtMs }) { frame ->
                SectionCard(title = frame.intersectionId) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("フェーズ: ${frame.phase.ja}")
                        Text("ソース: ${frame.sourceMode.ja}")
                        if (frame.faultKind.name != "NONE") Text("⚠ ${frame.faultKind.ja}")
                    }
                }
            }
        }
    }
}

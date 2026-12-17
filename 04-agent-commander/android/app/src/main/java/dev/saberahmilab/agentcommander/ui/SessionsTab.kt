package dev.saberahmilab.agentcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.agentcommander.AcViewModel
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone

@Composable
fun SessionsTab(vm: AcViewModel, modifier: Modifier = Modifier) {
    val sessions by vm.sessions.collectAsState()

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sessions.isEmpty()) {
            item { Text("セッションなし") }
        }
        items(sessions) { s ->
            SectionCard(title = s.name) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(text = s.phase.ja, tone = phaseToTone(s.phase.name))
                    if (s.testsPassed + s.testsFailed > 0) {
                        Text("テスト: 通過 ${s.testsPassed} / 失敗 ${s.testsFailed}")
                    }
                    if (s.summary.isNotEmpty()) {
                        Text(s.summary)
                    }
                }
            }
        }
    }
}

private fun phaseToTone(phase: String): Tone = when (phase) {
    "DONE" -> Tone.OK
    "FAILED" -> Tone.DANGER
    "TEST", "REVIEW" -> Tone.WARN
    else -> Tone.INFO
}

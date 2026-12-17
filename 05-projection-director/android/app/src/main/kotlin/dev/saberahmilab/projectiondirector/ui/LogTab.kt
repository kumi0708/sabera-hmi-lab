package dev.saberahmilab.projectiondirector.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.comm.CommandStatus
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.MonoNumeric
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.projectiondirector.ProjectionDirectorViewModel

/** 操作の要求→結果と、アプリのイベントログ（新しい順）。時刻は端末の単調時刻からの経過。 */
@Composable
fun LogTab(vm: ProjectionDirectorViewModel, now: Long) {
    val p = LocalPalette.current
    val records by vm.controller.tracker.records.collectAsState()
    val log by vm.log.collectAsState()
    val rtt = vm.controller.tracker.rttStats()
    val small = MonoNumeric.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            SectionCard("操作") {
                Text(
                    "PC 応答 p50 ${rtt.p50}ms / p95 ${rtt.p95}ms / 最大 ${rtt.max}ms（n=${rtt.count}、BLE 区間を含まない）",
                    style = MaterialTheme.typography.bodySmall, color = p.textDim,
                )
            }
        }
        if (records.isEmpty()) item { Text("まだ操作はありません。", color = p.textDim, modifier = Modifier.padding(8.dp)) }
        items(records.take(50), key = { it.commandId }) { r ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(r.status.name, statusTone(r.status))
                Text(r.action, style = small, color = p.text, modifier = Modifier.width(72.dp))
                Text(
                    listOfNotNull(r.rttMs?.let { "${it}ms" }, r.reason, "${(now - r.sentAtMs) / 1000}s 前").joinToString(" · "),
                    style = small, color = p.textDim,
                )
            }
        }
        item { SectionCard("イベント") { Text("${log.size} 件（最新 300 件まで）", style = MaterialTheme.typography.bodySmall, color = p.textDim) } }
        items(log.take(150)) { e ->
            Text(
                "${(now - e.monoMs) / 1000}s 前 [${e.category}] ${e.message}" + if (e.fields.isEmpty()) "" else " " + e.fields.entries.joinToString(" ") { "${it.key}=${it.value}" },
                style = small, color = p.textDim,
            )
        }
    }
}

private fun statusTone(s: CommandStatus): Tone = when (s) {
    CommandStatus.PENDING -> Tone.INFO
    CommandStatus.ACCEPTED -> Tone.OK
    CommandStatus.REJECTED, CommandStatus.LOST -> Tone.DANGER
    CommandStatus.TIMEOUT, CommandStatus.NOT_SENT -> Tone.WARN
}

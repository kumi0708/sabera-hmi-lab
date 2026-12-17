package dev.saberahmilab.twinoperator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.twinoperator.control.ToUiState

@Composable
fun CompareTab(state: ToUiState, modifier: Modifier = Modifier) {
    val entities = state.entities

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "シナリオ: ${state.scenario.ja}") {
            StatusChip(
                text = "基準 (normal) との比較は PC で確認",
                tone = Tone.NEUTRAL,
            )
        }

        if (entities.isEmpty()) {
            Text("エンティティなし", modifier = Modifier.padding(8.dp))
        } else {
            SectionCard(title = "集計 KPI") {
                val avgUtil = entities.map { it.metrics.utilizationPct }.average().toFloat()
                val totalTpt = entities.sumOf { it.metrics.throughputPerMin.toDouble() }.toFloat()
                val avgQ = entities.map { it.metrics.queueLength.toFloat() }.average().toFloat()
                val healthyCnt = entities.count { it.healthOk }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MetricTile(label = "平均稼働率", value = "${avgUtil.toInt()}%", modifier = Modifier.weight(1f))
                    MetricTile(label = "総スループット", value = "%.1f".format(totalTpt), modifier = Modifier.weight(1f))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    MetricTile(label = "平均待ち行列", value = "%.1f".format(avgQ), modifier = Modifier.weight(1f))
                    MetricTile(label = "健全対象数", value = "$healthyCnt / ${entities.size}", modifier = Modifier.weight(1f))
                }
            }

            SectionCard(title = "エンティティ別稼働率") {
                entities.sortedByDescending { it.metrics.utilizationPct }.take(5).forEach { e ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(e.entityId)
                        Text("${e.metrics.utilizationPct.toInt()}%")
                        StatusChip(
                            text = if (e.healthOk) "OK" else "FAULT",
                            tone = if (e.healthOk) Tone.OK else Tone.DANGER,
                        )
                    }
                }
            }
        }
    }
}

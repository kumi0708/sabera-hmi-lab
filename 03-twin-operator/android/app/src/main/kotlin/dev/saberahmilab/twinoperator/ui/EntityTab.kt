package dev.saberahmilab.twinoperator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.twinoperator.ToViewModel
import dev.saberahmilab.twinoperator.control.ToUiState
import dev.saberahmilab.twinoperator.domain.EntityType
import dev.saberahmilab.twinoperator.domain.ReplayState

@Composable
fun EntityTab(state: ToUiState, vm: ToViewModel, modifier: Modifier = Modifier) {
    val entities = state.entities

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "シミュレーター") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(
                    text = when (state.replayState) {
                        ReplayState.LIVE     -> "LIVE SIM"
                        ReplayState.PAUSED   -> "停止中"
                        ReplayState.REPLAYING -> "REPLAY"
                        ReplayState.WHAT_IF  -> "WHAT-IF"
                    },
                    tone = when (state.replayState) {
                        ReplayState.LIVE     -> Tone.OK
                        ReplayState.REPLAYING -> Tone.INFO
                        ReplayState.WHAT_IF  -> Tone.WARN
                        ReplayState.PAUSED   -> Tone.NEUTRAL
                    },
                )
                StatusChip(
                    text = "仮想 ${state.simTimeMs / 1000}s",
                    tone = Tone.NEUTRAL,
                )
            }
        }

        if (entities.isEmpty()) {
            Text("エンティティなし（接続タブでシミュレーターを開始してください）",
                modifier = Modifier.padding(8.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entities) { e ->
                    val isSelected = e.entityId == state.selectedId
                    SectionCard(
                        title = "${e.entityId} [${e.entityType.ja}]${if (isSelected) " ✓" else ""}",
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            MetricTile(
                                label = "稼働率",
                                value = "${e.metrics.utilizationPct.toInt()}%",
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "待ち",
                                value = "${e.metrics.queueLength}",
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "TPT",
                                value = "%.1f".format(e.metrics.throughputPerMin),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            if (e.entityType == EntityType.AGV || e.entityType == EntityType.CHARGER) {
                                e.metrics.batteryPct?.let { bat ->
                                    StatusChip(
                                        text = "BAT ${bat.toInt()}%",
                                        tone = if (bat < 20f) Tone.DANGER else Tone.OK,
                                    )
                                }
                            }
                            if (e.entityType == EntityType.CONVEYOR) {
                                e.metrics.temperatureDegC?.let { temp ->
                                    StatusChip(
                                        text = "%.0f°C".format(temp),
                                        tone = if (temp > 60f) Tone.WARN else Tone.OK,
                                    )
                                }
                            }
                            StatusChip(
                                text = if (e.healthOk) "正常" else "故障",
                                tone = if (e.healthOk) Tone.OK else Tone.DANGER,
                            )
                        }
                        androidx.compose.material3.Button(
                            onClick = { vm.controller.selectEntity(e.entityId) },
                            modifier = Modifier.padding(top = 4.dp),
                        ) { Text(if (isSelected) "選択中" else "選択") }
                    }
                }
            }
        }
    }
}

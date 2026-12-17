package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.gesturestudio.GestureStudioViewModel
import dev.saberahmilab.gesturestudio.domain.EngineState
@Composable
fun LearnTab(vm: GestureStudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val engineStatus = state.engineStatus
    var newName by rememberSaveable { mutableStateOf("") }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // プリセット一覧
        SectionCard("プリセットジェスチャー（6 種）") {
            engineStatus?.gestures?.filter { it.isPreset }?.forEach { g ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(g.name)
                    StatusChip(if (g.enabled) "有効" else "無効", if (g.enabled) Tone.OK else Tone.NEUTRAL)
                    FilledTonalButton(onClick = { vm.controller.setEnabled(g.id, !g.enabled) }) {
                        Text(if (g.enabled) "無効化" else "有効化")
                    }
                }
            } ?: Text("エンジン未起動", style = MaterialTheme.typography.bodySmall)
        }

        // カスタムジェスチャー学習
        SectionCard("カスタムジェスチャー学習") {
            Text(
                "新規の動作名を入力して「記録開始」→ 動作して停止（5 回以上）→「保存」。" +
                    "サンプルは DTW でテンプレートと照合します。スコアは確率ではなく正規化距離（0 に近い = 一致）。",
                style = MaterialTheme.typography.bodySmall,
            )
            val recording = engineStatus?.state == EngineState.RECORDING
            val validating = engineStatus?.state == EngineState.VALIDATING

            if (!recording && !validating) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("ジェスチャー名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            vm.controller.startRecord(newName.trim())
                        }
                    },
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("記録開始") }
            } else if (recording) {
                val count = engineStatus?.recordedCount ?: 0
                StatusChip("記録中: $count / 5 サンプル", Tone.INFO)
                Text("動作して止まるとサンプルが記録されます（最低 5 回）")
                FilledTonalButton(
                    onClick = { vm.controller.stopRecord() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("記録停止") }
            } else if (validating) {
                val count = engineStatus?.recordedCount ?: 0
                val canSave = count >= 5
                Text("$count サンプル収集済み（最低 5 サンプル必要）")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.controller.saveGesture() },
                        enabled = canSave,
                        modifier = Modifier.weight(1f),
                    ) { Text("保存") }
                    FilledTonalButton(
                        onClick = { vm.controller.startRecord(newName.trim().ifBlank { "gesture" }) },
                        modifier = Modifier.weight(1f),
                    ) { Text("再記録") }
                }
            }
        }

        // カスタムジェスチャー一覧
        val customGestures = engineStatus?.gestures?.filter { !it.isPreset }
        if (!customGestures.isNullOrEmpty()) {
            SectionCard("カスタムジェスチャー一覧") {
                customGestures.forEach { g ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name)
                            Text("${g.samples.size} サンプル", style = MaterialTheme.typography.bodySmall)
                        }
                        StatusChip(if (g.enabled) "有効" else "無効", if (g.enabled) Tone.OK else Tone.NEUTRAL)
                        FilledTonalButton(onClick = { vm.controller.setEnabled(g.id, !g.enabled) }) {
                            Text(if (g.enabled) "無効化" else "有効化")
                        }
                        FilledTonalButton(onClick = { vm.controller.deleteGesture(g.id) }) {
                            Text("削除")
                        }
                    }
                }
            }
        }
    }
}

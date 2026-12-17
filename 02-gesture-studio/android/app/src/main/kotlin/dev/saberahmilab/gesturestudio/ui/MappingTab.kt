package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import dev.saberahmilab.gesturestudio.domain.MappingBinding
import dev.saberahmilab.gesturestudio.domain.MappingTarget

@Composable
fun MappingTab(vm: GestureStudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val gestures = state.engineStatus?.gestures ?: emptyList()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("ジェスチャー → アクション マッピング") {
            Text(
                "PC_KEY: PC 上のデモウィンドウがキーを受け取ります（要 PC 接続）。\n" +
                    "LOCAL: Android 内の通知を発行します。\n" +
                    "OSC: ローカルブリッジ経由で UDP OSC を送ります（要 PC 接続）。\n" +
                    "なし: 認識のみ。",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (gestures.isEmpty()) {
            Text("ジェスチャーが登録されていません", modifier = Modifier.padding(8.dp))
            return@Column
        }

        gestures.filter { it.enabled }.forEach { g ->
            val bound = state.bindings.firstOrNull { it.gestureId == g.id }
            GestureBindingRow(
                gestureName = g.name,
                gestureId = g.id,
                current = bound,
                onSet = { vm.controller.addBinding(it) },
                onRemove = { vm.controller.removeBinding(g.id) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GestureBindingRow(
    gestureName: String,
    gestureId: String,
    current: MappingBinding?,
    onSet: (MappingBinding) -> Unit,
    onRemove: () -> Unit,
) {
    var selectedTarget by rememberSaveable { mutableStateOf(current?.target ?: MappingTarget.NONE) }
    var action by rememberSaveable { mutableStateOf(current?.action ?: "") }

    SectionCard(gestureName) {
        // ターゲット選択チップ
        @Suppress("OPT_IN_USAGE")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MappingTarget.entries.forEach { t ->
                FilterChip(
                    selected = selectedTarget == t,
                    onClick = { selectedTarget = t },
                    label = { Text(t.ja) },
                )
            }
        }

        // アクション入力（NONE 以外）
        if (selectedTarget != MappingTarget.NONE) {
            OutlinedTextField(
                value = action,
                onValueChange = { action = it },
                label = {
                    Text(
                        when (selectedTarget) {
                            MappingTarget.PC_KEY -> "キー名 (例: space, enter)"
                            MappingTarget.OSC    -> "OSC パス (例: /gesture)"
                            else                 -> "アクション"
                        },
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = {
                    onSet(MappingBinding(gestureId = gestureId, target = selectedTarget, action = action))
                },
                modifier = Modifier.weight(1f),
            ) { Text("設定") }
            if (current != null) {
                FilledTonalButton(onClick = onRemove, modifier = Modifier.weight(1f)) {
                    Text("解除")
                }
            }
        }

        if (current != null) {
            StatusChip("${current.target.ja}: ${current.action.ifBlank { "(なし)" }}", Tone.OK)
        }
    }
}

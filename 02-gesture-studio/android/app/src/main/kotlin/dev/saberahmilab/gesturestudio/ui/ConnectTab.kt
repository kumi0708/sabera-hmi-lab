package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.gesturestudio.GestureStudioViewModel
import dev.saberahmilab.gesturestudio.control.PcLink
import dev.saberahmilab.gesturestudio.domain.GsProtocol

@Composable
fun ConnectTab(vm: GestureStudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    var pairingCode by androidx.compose.runtime.remember { mutableStateOf("") }
    var portText by rememberSaveable { mutableStateOf(state.port.toString()) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // PC ブリッジ接続
        SectionCard("PC ブリッジ（デフォルト ${GsProtocol.DEFAULT_PORT}）") {
            val (pcLabel, pcTone) = when (state.pcLink) {
                PcLink.READY        -> "接続済み" to Tone.OK
                PcLink.CONNECTING   -> "接続中…" to Tone.WARN
                PcLink.DISCONNECTED -> "未接続" to Tone.DANGER
            }
            StatusChip(pcLabel, pcTone)
            dev.saberahmilab.design.PcPairingField(pairingCode) { pairingCode = it }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("ポート") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val port = portText.toIntOrNull() ?: GsProtocol.DEFAULT_PORT
                        vm.controller.connect(port, pairingCode).also { pairingCode = "" }
                    },
                    enabled = state.pcLink == PcLink.DISCONNECTED,
                ) { Text("接続") }
                FilledTonalButton(
                    onClick = { vm.controller.disconnect() },
                    enabled = state.pcLink != PcLink.DISCONNECTED,
                ) { Text("切断") }
            }
        }

        // グラス接続
        SectionCard("グラス接続") {
            Text(
                "シミュレーターは IMU 信号をランダム生成します。実機使用には SABERA SDK が必要です。",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { vm.connectGlassSim() },
                    modifier = Modifier.weight(1f),
                ) { Text("シミュレーターで接続") }
                FilledTonalButton(
                    onClick = { vm.controller.disconnectGlass() },
                    modifier = Modifier.weight(1f),
                ) { Text("グラス切断") }
            }
            Text(
                "実機（SABERA SDK）接続は MainActivity から Activity 参照を渡す実装が別途必要です（未実装）。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

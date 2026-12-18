package dev.saberahmilab.twinoperator.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.twinoperator.ToViewModel
import dev.saberahmilab.twinoperator.control.PcLink
import dev.saberahmilab.twinoperator.control.ToUiState
import dev.saberahmilab.twinoperator.domain.ToProtocol

@Composable
fun ConnectTab(state: ToUiState, vm: ToViewModel, activity: Activity, modifier: Modifier = Modifier) {
    var pairingCode by androidx.compose.runtime.remember { mutableStateOf("") }
    var portText by remember { mutableStateOf(state.port.toString()) }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "PC ブリッジ") {
            StatusChip(
                text = when (state.pcLink) {
                    PcLink.READY        -> "接続済み"
                    PcLink.CONNECTING   -> "接続中…"
                    PcLink.DISCONNECTED -> "未接続"
                },
                tone = when (state.pcLink) {
                    PcLink.READY        -> Tone.OK
                    PcLink.CONNECTING   -> Tone.INFO
                    PcLink.DISCONNECTED -> Tone.NEUTRAL
                },
            )
            dev.saberahmilab.design.PcPairingField(pairingCode) { pairingCode = it }
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it },
                label = { Text("ポート番号") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.controller.connect(portText.toIntOrNull() ?: ToProtocol.DEFAULT_PORT, pairingCode).also { pairingCode = "" } },
                    enabled = state.pcLink == PcLink.DISCONNECTED,
                ) { Text("接続") }
                Button(
                    onClick = { vm.controller.disconnect() },
                    enabled = state.pcLink != PcLink.DISCONNECTED,
                ) { Text("切断") }
            }
        }

        SectionCard(title = "グラス") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.connectGlassSim()
                        vm.startSim()
                    },
                ) { Text("シミュレーター") }
                Button(
                    onClick = { vm.connectGlassSdk(activity) },
                ) { Text("実機接続") }
                Button(
                    onClick = { vm.controller.disconnectGlass() },
                ) { Text("切断") }
            }
        }

        SectionCard(title = "シミュレーター単体起動") {
            Button(
                onClick = { vm.startSim() },
            ) { Text("シミュレーター開始（グラス不要）") }
        }
    }
}

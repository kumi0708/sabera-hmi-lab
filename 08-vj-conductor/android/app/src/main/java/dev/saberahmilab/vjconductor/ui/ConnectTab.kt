package dev.saberahmilab.vjconductor.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.vjconductor.VjViewModel
import dev.saberahmilab.vjconductor.control.VjUiState
import dev.saberahmilab.vjconductor.domain.PcLink

@Composable
fun ConnectTab(state: VjUiState, vm: VjViewModel, modifier: Modifier = Modifier) {
    val activity = LocalActivity.current
    val permissions = dev.saberahmilab.core.glass.SaberaActivityBinding.requiredPermissions
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (permissions.all { result[it] == true }) activity?.let { vm.connectGlassSdk(it) }
        else android.widget.Toast.makeText(activity, "実機接続には付近のデバイスの許可が必要です", 1).show()
    }
    var pairingCode by androidx.compose.runtime.remember { mutableStateOf("") }
    var portText by rememberSaveable { mutableStateOf(state.port.toString()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "PC ブリッジ接続") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(
                    text = when (state.pcLink) {
                        PcLink.READY -> "接続済"
                        PcLink.CONNECTING -> "接続中..."
                        PcLink.DISCONNECTED -> "未接続"
                    },
                    tone = when (state.pcLink) {
                        PcLink.READY -> Tone.OK
                        PcLink.CONNECTING -> Tone.INFO
                        PcLink.DISCONNECTED -> Tone.NEUTRAL
                    },
                )
                dev.saberahmilab.design.PcPairingField(pairingCode) { pairingCode = it }
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("ポート番号") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { vm.connectBridge(portText.toIntOrNull() ?: state.port, pairingCode).also { pairingCode = "" } },
                        modifier = Modifier.weight(1f),
                    ) { Text("接続") }
                    OutlinedButton(
                        onClick = { vm.disconnectBridge() },
                        modifier = Modifier.weight(1f),
                    ) { Text("切断") }
                }
            }
        }

        SectionCard(title = "グラス接続") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(
                    text = if (state.glassConnected) (if (state.simulated) "シミュレーター" else "実機接続済") else "未接続",
                    tone = if (state.glassConnected) Tone.OK else Tone.NEUTRAL,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { launcher.launch(permissions) },
                        modifier = Modifier.weight(1f),
                    ) { Text("実機接続") }
                    OutlinedButton(
                        onClick = { vm.connectGlassSim() },
                        modifier = Modifier.weight(1f),
                    ) { Text("シミュレーター") }
                    OutlinedButton(
                        onClick = { vm.disconnectGlass() },
                        modifier = Modifier.weight(1f),
                    ) { Text("切断") }
                }
            }
        }
    }
}

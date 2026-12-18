package dev.saberahmilab.urbanexplorer.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.urbanexplorer.UeViewModel
import dev.saberahmilab.urbanexplorer.domain.UeProtocol

@Composable
fun UeConnectTab(vm: UeViewModel, modifier: Modifier = Modifier) {
    val activity = LocalActivity.current
    val state by vm.bridgeState.collectAsState()
    var pairingCode by androidx.compose.runtime.remember { mutableStateOf("") }
    var portText by rememberSaveable { mutableStateOf(UeProtocol.DEFAULT_PORT.toString()) }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val (label, tone) = when (state) {
            is BridgeState.Idle -> "未接続" to Tone.NEUTRAL
            is BridgeState.Connecting, is BridgeState.Authenticating -> "接続中" to Tone.INFO
            is BridgeState.NeedsPairing -> "ペアリング待ち" to Tone.WARN
            is BridgeState.Ready -> "接続済み" to Tone.OK
            is BridgeState.Stale, is BridgeState.Reconnecting -> "再接続中" to Tone.WARN
        }
        StatusChip(text = label, tone = tone)

        dev.saberahmilab.design.PcPairingField(pairingCode) { pairingCode = it }
        OutlinedTextField(
            value = portText,
            onValueChange = { portText = it },
            label = { Text("ポート番号") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                val port = portText.toIntOrNull() ?: UeProtocol.DEFAULT_PORT
                vm.connectBridge(port, pairingCode).also { pairingCode = "" }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("PCブリッジ接続") }

        Button(
            onClick = { vm.disconnectBridge() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("切断") }

        Button(
            onClick = { activity?.let { vm.connectGlassSdk(it) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("グラス接続 (SDK)") }

        Button(
            onClick = { vm.loadDemo() },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("デモデータ読み込み（東京新宿）") }
    }
}

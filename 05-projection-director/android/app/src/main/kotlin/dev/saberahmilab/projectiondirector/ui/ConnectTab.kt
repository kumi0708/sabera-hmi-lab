package dev.saberahmilab.projectiondirector.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.glass.LinkIssue
import dev.saberahmilab.core.glass.LinkPhase
import dev.saberahmilab.design.GlassConnectionCard
import dev.saberahmilab.design.LinkAction
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.MonoNumeric
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.projectiondirector.GlassMode
import dev.saberahmilab.projectiondirector.ProjectionDirectorViewModel
import dev.saberahmilab.projectiondirector.control.toPcLink
import dev.saberahmilab.projectiondirector.domain.PdProtocol

@Composable
fun ConnectTab(vm: ProjectionDirectorViewModel, onRequestBluetoothPermissions: () -> Unit, onSelectLiveDevice: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PcCard(vm)
        GlassCard(vm, onRequestBluetoothPermissions, onSelectLiveDevice)
    }
}

@Composable
private fun PcCard(vm: ProjectionDirectorViewModel) {
    val p = LocalPalette.current
    val savedPort by vm.port.collectAsState()
    val client by vm.controller.bridge.collectAsState()
    var portText by rememberSaveable { mutableStateOf(savedPort.toString()) }
    var code by rememberSaveable { mutableStateOf("") }

    SectionCard("PC（Projection Director サーバー）") {
        val bs = client?.let { c -> key(c) { c.state.collectAsState().value } } ?: BridgeState.Idle
        StatusChip(bridgeText(bs), pcTone(bs.toPcLink()))

        Text(
            "PC で 05-projection-director/desktop の「npm start」を実行し、USB 接続したスマホで " +
                "adb reverse tcp:${portText.ifBlank { PdProtocol.DEFAULT_PORT.toString() }} tcp:${portText.ifBlank { PdProtocol.DEFAULT_PORT.toString() }} を実行してから、" +
                "PC の操作パネル（右上）に出ている 6 桁のペアリングコード（120 秒有効・一回限り）を入力します。",
            style = MaterialTheme.typography.bodySmall, color = p.textDim,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                label = { Text("ポート") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter(Char::isDigit).take(6) },
                label = { Text("ペアリングコード") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.weight(1.4f),
            )
        }
        val port = portText.toIntOrNull()?.takeIf { it in 1..65535 }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.connectPc(port!!, code); code = "" },
                enabled = port != null && (code.length == 6 || vm.hasSavedPairing),
            ) { Text(if (code.length == 6) "ペアリングして接続" else "接続") }
            if (bs !is BridgeState.Idle) OutlinedButton(onClick = vm::disconnectPc) { Text("切断") }
            if (vm.hasSavedPairing) OutlinedButton(onClick = vm::forgetPairing) { Text("ペアリングを解除") }
        }
        client?.let { BridgeStatsLine(it) }
    }
}

@Composable
private fun BridgeStatsLine(client: BridgeClient) {
    val stats by key(client) { client.stats.collectAsState() }
    val rtt = stats.lastHeartbeatRttMs?.let { "${it}ms" } ?: "—"
    Text(
        "心拍 RTT $rtt · 受信 ${stats.received} · 送信 ${stats.sent} · 再接続 ${stats.reconnects} · 破棄（重複/順序/不正）${stats.duplicatesDropped}/${stats.outOfOrderDropped}/${stats.invalidDropped}",
        style = MonoNumeric.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
        color = LocalPalette.current.textDim,
    )
}

private fun bridgeText(s: BridgeState): String = when (s) {
    BridgeState.Idle -> "未接続"
    is BridgeState.Connecting -> "接続中（${s.attempt + 1} 回目）"
    BridgeState.Authenticating -> "認証中"
    is BridgeState.NeedsPairing -> "ペアリングが必要" + (s.reason?.let { "（$it）" } ?: "")
    is BridgeState.Ready -> "接続済み: ${s.serverName}"
    is BridgeState.Stale -> "応答がありません（再接続します）"
    is BridgeState.Reconnecting -> "再接続まで ${s.inMs}ms（${s.reason}）"
}

@Composable
private fun GlassCard(vm: ProjectionDirectorViewModel, onRequestBluetoothPermissions: () -> Unit, onSelectLiveDevice: () -> Unit) {
    val p = LocalPalette.current
    val mode by vm.glassMode.collectAsState()
    val transport by vm.controller.glass.collectAsState()

    SectionCard("グラスの経路") {
        Text("どの経路で HUD を表示し、タッチ入力を受け取るかを選びます。切り替えると新しい経路に HUD を送り直します。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassMode.entries.forEach { m ->
                if (m == mode) {
                    FilledTonalButton(onClick = {}) { Text(m.ja) }
                } else {
                    OutlinedButton(onClick = { vm.selectGlassMode(m) }) { Text(m.ja) }
                }
            }
        }
        Text(mode.hint(), style = MaterialTheme.typography.bodySmall, color = p.textDim)
    }

    transport?.let { t -> key(t) { GlassLinkCard(vm, t, mode, onRequestBluetoothPermissions, onSelectLiveDevice) } }
}

@Composable
private fun GlassLinkCard(
    vm: ProjectionDirectorViewModel,
    t: GlassTransport,
    mode: GlassMode,
    onRequestBluetoothPermissions: () -> Unit,
    onSelectLiveDevice: () -> Unit,
) {
    val link by t.link.collectAsState()
    val battery by t.batteryPercent.collectAsState()
    val actions = buildList {
        when (mode) {
            GlassMode.SIM -> if (link.canSend || link.phase == LinkPhase.CONNECTING) {
                add(LinkAction("切断") { vm.sim.disconnect() })
            } else {
                add(LinkAction("仮想グラスに接続", primary = true) { vm.sim.connect() })
            }
            GlassMode.LIVE -> {
                val sdk = vm.sdk
                when {
                    sdk == null -> Unit
                    !sdk.hasPermissions() -> add(LinkAction("Bluetooth の権限を許可", primary = true, onClick = onRequestBluetoothPermissions))
                    link.issue == LinkIssue.PAUSED_FOR_OTHER_APP -> add(LinkAction("このアプリで再開", primary = true) { vm.resumeLive() })
                    link.canSend -> add(LinkAction("他のアプリに譲る") { vm.pauseLiveForOtherApp() })
                    else -> {
                        if (sdk.hasRegisteredDevice) add(LinkAction("前回のグラスに接続", primary = true) { vm.connectLastLiveDevice() })
                        add(LinkAction("グラスを選ぶ", primary = !sdk.hasRegisteredDevice, onClick = onSelectLiveDevice))
                    }
                }
            }
            GlassMode.NONE -> Unit
        }
    }
    GlassConnectionCard(
        kind = t.kind,
        state = link,
        battery = battery,
        actions = actions,
        detail = if (mode == GlassMode.LIVE) "実機の文字サイズ・表示遅延は未確認です。HUD は推定フォントで収まるように組んでいます。" else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

package dev.saberahmilab.machinelink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.EmptyState
import dev.saberahmilab.design.HoldToConfirmButton
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.MonoNumeric
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.design.toneColor
import dev.saberahmilab.machinelink.MachineLinkViewModel
import dev.saberahmilab.machinelink.domain.EquipmentId
import dev.saberahmilab.machinelink.domain.EquipmentView
import dev.saberahmilab.machinelink.domain.Feedback
import dev.saberahmilab.machinelink.domain.FeedbackKind
import dev.saberahmilab.machinelink.domain.MachineHud
import dev.saberahmilab.machinelink.domain.MachineProtocol
import dev.saberahmilab.machinelink.domain.Mode
import dev.saberahmilab.machinelink.domain.OperatorState
import dev.saberahmilab.machinelink.domain.OperatorViews
import dev.saberahmilab.machinelink.domain.PcLink

/** 開始の長押し時間。誤操作を防ぐ明示確認（SPEC ML-03）。 */
private const val START_HOLD_MS = 1_200

@Composable
fun OperateTab(vm: MachineLinkViewModel, state: OperatorState, now: Long, onOpenConnect: () -> Unit) {
    val c = vm.controller
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.pcLink != PcLink.READY || state.snapshot == null) {
            SectionCard("PC") {
                EmptyState(
                    title = if (state.pcLink == PcLink.READY) "状態を受信中…" else state.pcLink.ja,
                    body = "PC の Machine Link サーバーに接続すると、設備の状態と操作が表示されます。",
                ) { Button(onClick = onOpenConnect) { Text("接続へ") } }
            }
            // 未接続・状態未受信のときは操作ボタンを出さない（押しても送れないため）
            return@Column
        }

        if (OperatorViews.isSnapshotStale(state, now)) {
            val age = OperatorViews.snapshotAgeMs(state, now) ?: 0
            StatusChip("状態が古くなっています（${age / 1000.0} 秒前）。停止以外は押せません", Tone.WARN)
        }

        SectionCard("設備") {
            EquipmentId.entries.forEach { id ->
                OperatorViews.view(state, id, now)?.let { v ->
                    EquipmentRow(v, selected = id == state.selected, onClick = { c.select(id) })
                }
            }
        }

        OperatorViews.view(state, state.selected, now)?.let { v -> ControlCard(vm, v) }

        state.feedback?.let { FeedbackCard(it, now) }

        Button(
            onClick = c::stopAll,
            enabled = state.pcLink == PcLink.READY,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = toneColor(Tone.DANGER)),
        ) { Text("全設備を停止", fontWeight = FontWeight.Bold) }

        Text(
            "グラス: ${MachineHud.HINT_OPERATE}。開始はスマホの長押しでだけ行えます。",
            style = MaterialTheme.typography.bodySmall,
            color = LocalPalette.current.textDim,
        )
    }
}

fun modeTone(v: EquipmentView): Tone = when {
    v.displayMode == "PENDING" -> Tone.INFO
    v.state.mode == Mode.RUNNING -> Tone.OK
    v.state.mode == Mode.ARMED -> Tone.WARN
    v.state.mode == Mode.FAULT -> Tone.DANGER
    else -> Tone.NEUTRAL
}

@Composable
private fun EquipmentRow(v: EquipmentView, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val eq = v.state
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) p.surfaceHigh else p.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.outline, shape)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = "${eq.name} ${v.displayMode} 速度 ${eq.speedPct}% 処理 ${eq.count}個" + if (selected) "（選択中）" else ""
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (selected) "▶ " else "") + eq.name,
                style = MaterialTheme.typography.titleSmall, color = p.text, modifier = Modifier.weight(1f),
            )
            StatusChip(v.displayMode, modeTone(v))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("速度 ${eq.speedPct}%", style = MonoNumeric, color = p.textDim)
            Text("処理 ${eq.count}", style = MonoNumeric, color = p.textDim)
            Text("rev ${eq.revision}", style = MonoNumeric, color = p.textDim)
            v.armRemainingSec?.let { Text("残り ${it}秒", style = MonoNumeric, color = toneColor(Tone.WARN)) }
        }
        faultNote(v)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = toneColor(Tone.DANGER)) }
    }
}

private fun faultNote(v: EquipmentView): String? {
    val eq = v.state
    val code = eq.faultCode ?: return null
    return if (eq.faultActive) {
        "${code.ja}: 原因が残っています。PC で原因を解消してからリセットしてください"
    } else {
        "${code.ja}: 原因は解消済み。リセット後、アームからやり直します（自動では再開しません）"
    }
}

@Composable
private fun ControlCard(vm: MachineLinkViewModel, v: EquipmentView) {
    val c = vm.controller
    val p = LocalPalette.current
    val id = v.state.id
    SectionCard(v.state.name, trailing = { StatusChip(v.displayMode, modeTone(v)) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile("速度", "${v.state.speedPct}", Modifier.weight(1f), unit = "%")
            MetricTile("処理", "${v.state.count}", Modifier.weight(1f), unit = "個")
            MetricTile(
                "アーム残り", v.armRemainingSec?.toString() ?: "—", Modifier.weight(1f), unit = if (v.armRemainingSec != null) "秒" else "",
                tone = if (v.armRemainingSec != null) Tone.WARN else Tone.NEUTRAL,
            )
        }

        // 1. 速度（停止中のみ）
        Text("速度プリセット（停止中に設定）", style = MaterialTheme.typography.labelMedium, color = p.textDim)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MachineProtocol.SPEED_PRESETS.forEach { s ->
                val current = s == v.state.speedPct
                val mod = Modifier.weight(1f)
                if (current) {
                    FilledTonalButton(onClick = {}, enabled = false, modifier = mod) { Text("$s") }
                } else {
                    OutlinedButton(onClick = { c.setSpeed(id, s) }, enabled = v.canSetSpeed, modifier = mod) { Text("$s") }
                }
            }
        }

        // 2. アーム → 3. 開始（長押しで明示確認）
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { c.arm(id) }, enabled = v.canArm, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("アーム（30秒）")
            }
            OutlinedButton(onClick = { c.reset(id) }, enabled = v.canReset, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("リセット")
            }
        }
        HoldToConfirmButton(
            label = if (v.canStart) "長押しで開始（残り ${v.armRemainingSec}秒）" else "開始（アーム後に長押し）",
            holdMs = START_HOLD_MS,
            enabled = v.canStart,
            onConfirm = { c.start(id) },
            tone = Tone.OK,
        )

        // 停止は常に押せる（結果待ち・状態が古いときも）
        Button(
            onClick = { c.stop(id) },
            enabled = v.canStop,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = toneColor(Tone.DANGER)),
        ) { Text("停止", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }

        v.pending?.let {
            Text(
                if (it.acceptedAtMs != null) "${it.action.ja}: 受理済み、実行確認待ち" else "${it.action.ja}: PC の応答待ち",
                style = MaterialTheme.typography.bodySmall, color = toneColor(Tone.INFO),
            )
        }
    }
}

@Composable
private fun FeedbackCard(fb: Feedback, now: Long) {
    val tone = when (fb.kind) {
        FeedbackKind.ACK, FeedbackKind.EXECUTED -> Tone.OK
        FeedbackKind.REJECTED, FeedbackKind.LOST -> Tone.DANGER
        FeedbackKind.TIMEOUT, FeedbackKind.NOT_SENT -> Tone.WARN
        FeedbackKind.INFO -> Tone.INFO
    }
    val label = when (fb.kind) {
        FeedbackKind.ACK -> "受理"
        FeedbackKind.EXECUTED -> "実行確認"
        FeedbackKind.REJECTED -> "拒否"
        FeedbackKind.LOST -> "切断"
        FeedbackKind.TIMEOUT -> "応答なし"
        FeedbackKind.NOT_SENT -> "未送信"
        FeedbackKind.INFO -> "情報"
    }
    SectionCard("直近の結果", trailing = { Text("${(now - fb.atMs) / 1000} 秒前", style = MonoNumeric, color = LocalPalette.current.textDim) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(label, tone)
            Text(fb.text, style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.text)
        }
    }
}

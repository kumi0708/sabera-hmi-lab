package dev.saberahmilab.simulator

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.SectionCard

/**
 * シミュレーターの操作パネル: 接続/切断/通信断注入、グラスのタッチ、遅延と欠落、仮想頭部。
 * ここで行う操作はすべて SIM の入力として記録・表示される。
 */
@Composable
fun SimControlPanel(sim: SimGlassTransport, modifier: Modifier = Modifier, showHead: Boolean = true) {
    val p = LocalPalette.current
    val link by sim.link.collectAsState()
    val faults by sim.faults.collectAsState()
    val stats by sim.stats.collectAsState()
    SectionCard("シミュレーター", modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (link.canSend || link.phase == dev.saberahmilab.core.glass.LinkPhase.CONNECTING) {
                OutlinedButton(onClick = sim::disconnect) { Text("切断") }
                OutlinedButton(onClick = sim::injectLinkLoss) { Text("通信断を注入") }
            } else {
                FilledTonalButton(onClick = { sim.connect() }) { Text("仮想グラスに接続") }
            }
        }
        Text("グラスのタッチ", style = MaterialTheme.typography.labelMedium, color = p.textDim)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { sim.gesture(GestureKind.TAP) }, enabled = link.canSend) { Text("タップ") }
            FilledTonalButton(onClick = { sim.gesture(GestureKind.DOUBLE_TAP) }, enabled = link.canSend) { Text("ダブルタップ") }
            FilledTonalButton(onClick = { sim.gesture(GestureKind.HOLD) }, enabled = link.canSend) { Text("長押し") }
        }
        Text(
            "BLE 遅延 ${faults.latencyMs}ms ± ${faults.jitterMs} · 欠落 ${(faults.dropRate * 100).toInt()}% · 反映 ${stats.opsApplied} / 欠落 ${stats.opsDropped} · 待ち ${stats.queueDepth}",
            style = MaterialTheme.typography.bodySmall, color = p.textDim,
        )
        Slider(
            value = faults.latencyMs.toFloat(), onValueChange = { sim.faults.value = faults.copy(latencyMs = it.toLong()) },
            valueRange = 0f..1500f, modifier = Modifier.semantics { contentDescription = "BLE 遅延" },
        )
        Slider(
            value = faults.dropRate, onValueChange = { sim.faults.value = faults.copy(dropRate = it) },
            valueRange = 0f..0.5f, modifier = Modifier.semantics { contentDescription = "欠落率" },
        )
        if (showHead) {
            Text("仮想頭部（ドラッグで向きを変える）", style = MaterialTheme.typography.labelMedium, color = p.textDim)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeadPad(sim.head, Modifier.width(150.dp).height(110.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = sim.head::nod, enabled = link.canSend) { Text("うなずき") }
                    OutlinedButton(onClick = sim.head::shake, enabled = link.canSend) { Text("首振り") }
                }
            }
        }
    }
}

@Composable
private fun HeadPad(head: VirtualHead, modifier: Modifier) {
    val p = LocalPalette.current
    var yaw by remember { mutableFloatStateOf(head.targetYawDeg) }
    var pitch by remember { mutableFloatStateOf(head.targetPitchDeg) }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(p.surfaceHigh)
            .semantics { contentDescription = "仮想頭部。ヨー ${yaw.toInt()} 度、ピッチ ${pitch.toInt()} 度" }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { },
                ) { change, drag ->
                    change.consume()
                    yaw = (yaw + drag.x / size.width * 90f).coerceIn(-45f, 45f)
                    pitch = (pitch - drag.y / size.height * 60f).coerceIn(-30f, 30f)
                    head.targetYawDeg = yaw
                    head.targetPitchDeg = pitch
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val cx = size.width / 2
            val cy = size.height / 2
            drawLine(Color(0x33FFFFFF), Offset(cx, 0f), Offset(cx, size.height))
            drawLine(Color(0x33FFFFFF), Offset(0f, cy), Offset(size.width, cy))
            val x = cx + yaw / 45f * cx
            val y = cy - pitch / 30f * cy
            drawCircle(p.accent, 9f, Offset(x, y))
            drawCircle(p.accent.copy(alpha = 0.4f), 18f, Offset(x, y), style = Stroke(2f))
        }
    }
}

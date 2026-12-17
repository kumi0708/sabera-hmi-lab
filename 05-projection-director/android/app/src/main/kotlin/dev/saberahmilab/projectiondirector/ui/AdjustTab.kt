package dev.saberahmilab.projectiondirector.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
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
import dev.saberahmilab.projectiondirector.ProjectionDirectorViewModel
import dev.saberahmilab.projectiondirector.control.DirectorUiState
import dev.saberahmilab.projectiondirector.control.PcLink
import dev.saberahmilab.projectiondirector.domain.ParamKey
import dev.saberahmilab.projectiondirector.domain.PdProtocol
import dev.saberahmilab.projectiondirector.domain.ProjectionState
import dev.saberahmilab.projectiondirector.domain.Scene
import dev.saberahmilab.projectiondirector.domain.StepMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val Amber = Color(0xFFF5A524)

/**
 * 調整画面。表示はすべて PC から届いた状態で、ここは要求を送るだけ（SPEC: 未接続では調整を適用しない）。
 */
@Composable
fun AdjustTab(vm: ProjectionDirectorViewModel, ui: DirectorUiState, onOpenConnect: () -> Unit) {
    val s = ui.projection
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (ui.pcLink != PcLink.READY) {
            SectionCard("PC 未接続") {
                EmptyState(
                    title = if (s == null) "PC に接続してください" else "調整は止まっています",
                    body = if (s == null) {
                        "PC で投影サーバーを起動し、接続タブでペアリングします。"
                    } else {
                        "PC との接続が切れています（${ui.pcLink.ja}）。投影は最後の状態のまま続き、暗転は PC の操作パネル・投影ウィンドウ（B キー）でできます。"
                    },
                ) { Button(onClick = onOpenConnect) { Text("接続タブへ") } }
            }
        }
        if (s == null) return@Column
        // 切断中は最後に受け取った状態を薄く見せる（操作はできない）
        Column(Modifier.alpha(if (ui.canOperate) 1f else 0.45f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OverviewCard(vm, ui, s)
            AdjustCard(vm, ui, s)
            HeadCard(vm, ui)
            OutputCard(vm, ui, s)
            SceneCard(vm, ui, s)
            PresetCard(vm, ui, s)
        }
    }
}

@Composable
private fun OverviewCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState, s: ProjectionState) {
    val p = LocalPalette.current
    SectionCard("投影") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusChip(if (s.locked) "LOCK" else "EDIT", if (s.locked) Tone.WARN else Tone.OK)
            if (s.blackout) StatusChip("暗転中", Tone.DANGER)
            if (ui.headArmed) StatusChip("頭で移動中", Tone.INFO)
            StatusChip("${s.outputWidth}×${s.outputHeight}", Tone.NEUTRAL)
        }
        QuadDiagram(
            s = s,
            enabled = ui.canAdjust,
            onSelect = { vm.controller.selectCorner(it) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile("リビジョン", s.revision.toString(), Modifier.weight(1f))
            MetricTile("履歴", s.historySize.toString(), Modifier.weight(1f), unit = "件")
            MetricTile("PC 応答", ui.lastRttMs?.toString() ?: "—", Modifier.weight(1f), unit = "ms")
        }
        val notice = ui.notice ?: s.lastRejectText
        if (notice != null) Text(notice, style = MaterialTheme.typography.bodySmall, color = Amber)
        if (ui.adjustInFlight) Text("PC の応答を待っています…", style = MaterialTheme.typography.bodySmall, color = p.textDim)
    }
}

/** 出力の枠（点線）と四角形、選択中の頂点。頂点をタップすると選択を PC に要求する。 */
@Composable
private fun QuadDiagram(s: ProjectionState, enabled: Boolean, onSelect: (Int) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val aspect = s.outputWidth.toFloat() / s.outputHeight
    // 張り出し分の余白（PC は出力の 25% まで許すが、ここでは 15% を見せて外はふちに寄せる）
    val over = 0.15f
    Box(
        modifier
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black)
            .semantics { contentDescription = "四角形の略図。頂点 ${s.selectedCorner + 1}（${PdProtocol.CORNER_LABELS[s.selectedCorner]}）を選択中" }
            .pointerInput(s.cornersNorm, enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val sc = 1f / (1f + 2 * over)
                    val pts = s.cornersNorm.map { Offset(((it.x.toFloat() + over) * sc) * w, ((it.y.toFloat() + over) * sc) * h) }
                    val nearest = pts.indices.minByOrNull { hypot(pts[it].x - pos.x, pts[it].y - pos.y) } ?: return@detectTapGestures
                    if (hypot(pts[nearest].x - pos.x, pts[nearest].y - pos.y) < 48.dp.toPx()) onSelect(nearest)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val sc = 1f / (1f + 2 * over)
            fun map(x: Double, y: Double) = Offset((((x.toFloat() + over) * sc) * w).coerceIn(0f, w), (((y.toFloat() + over) * sc) * h).coerceIn(0f, h))
            val frame = listOf(map(0.0, 0.0), map(1.0, 0.0), map(1.0, 1.0), map(0.0, 1.0))
            val framePath = Path().apply { moveTo(frame[0].x, frame[0].y); frame.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(framePath, Color(0xFF3A414C), style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
            val q = s.cornersNorm.map { map(it.x, it.y) }
            val quad = Path().apply { moveTo(q[0].x, q[0].y); q.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(quad, p.accent.copy(alpha = 0.10f))
            drawPath(quad, if (s.locked) p.textDim else p.accent, style = Stroke(width = 3f))
            val r = min(w, h) * 0.035f
            q.forEachIndexed { i, o ->
                if (i == s.selectedCorner) {
                    drawCircle(Amber, radius = r * 1.5f, center = o)
                } else {
                    drawCircle(p.accent, radius = r, center = o, style = Stroke(width = 3f))
                }
            }
        }
    }
}

@Composable
private fun AdjustCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState, s: ProjectionState) {
    val p = LocalPalette.current
    val c = vm.controller
    SectionCard("頂点の調整") {
        // 頂点の選択（座標は PC の出力画素）
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.corners.forEachIndexed { i, pt ->
                val sel = i == s.selectedCorner
                val mod = Modifier.weight(1f).semantics { selected = sel }
                val content: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${i + 1} ${PdProtocol.CORNER_LABELS[i]}", fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        Text("${pt.x},${pt.y}", style = MonoNumeric.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize))
                    }
                }
                if (sel) {
                    FilledTonalButton(onClick = {}, enabled = ui.canAdjust, modifier = mod, contentPadding = ButtonDefaults.TextButtonContentPadding) { content() }
                } else {
                    OutlinedButton(onClick = { c.selectCorner(i) }, enabled = ui.canAdjust, modifier = mod, contentPadding = ButtonDefaults.TextButtonContentPadding) { content() }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DPad(enabled = ui.canAdjust) { dx, dy -> c.step(dx, dy) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("増分（PC が出力解像度に合わせて決めます）", style = MaterialTheme.typography.bodySmall, color = p.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepButton("粗 ${s.coarsePx}px", s.stepMode == StepMode.COARSE, ui.canAdjust) { c.setStep(StepMode.COARSE) }
                    StepButton("細 ${s.finePx}px", s.stepMode == StepMode.FINE, ui.canAdjust) { c.setStep(StepMode.FINE) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { c.undo() }, enabled = ui.canAdjust && s.canUndo) { Text("↶ 戻す") }
                    OutlinedButton(onClick = { c.redo() }, enabled = ui.canAdjust && s.canRedo) { Text("↷ やり直す") }
                }
            }
        }
        HoldToConfirmButton(
            label = "長押しで四隅を全画面に戻す",
            holdMs = 800,
            enabled = ui.canAdjust,
            onConfirm = { c.resetCorners() },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

@Composable
private fun StepButton(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    if (selected) {
        FilledTonalButton(onClick = {}, enabled = enabled, modifier = Modifier.semantics { this.selected = true }) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled) { Text(label) }
    }
}

/** 方向ボタン。押しっぱなしで繰り返す（最初 350ms 待ってから 80ms 毎）。 */
@Composable
private fun DPad(enabled: Boolean, onStep: (Int, Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RepeatButton("▲", "上へ", enabled) { onStep(0, -1) }
        Row {
            RepeatButton("◀", "左へ", enabled) { onStep(-1, 0) }
            Spacer(Modifier.size(56.dp))
            RepeatButton("▶", "右へ", enabled) { onStep(1, 0) }
        }
        RepeatButton("▼", "下へ", enabled) { onStep(0, 1) }
    }
}

@Composable
private fun RepeatButton(symbol: String, label: String, enabled: Boolean, action: () -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(56.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) p.surfaceHigh else p.surfaceHigh.copy(alpha = 0.4f))
            .border(1.dp, p.outline, RoundedCornerShape(10.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
                onClick(label) { if (enabled) action(); enabled }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    action()
                    val repeat = scope.launch {
                        delay(350)
                        while (true) {
                            action()
                            delay(80)
                        }
                    }
                    tryAwaitRelease()
                    repeat.cancel()
                })
            },
        contentAlignment = Alignment.Center,
    ) { Text(symbol, color = if (enabled) p.text else p.textDim) }
}

@Composable
private fun HeadCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState) {
    val p = LocalPalette.current
    val cfg by vm.controller.headConfig.collectAsState()
    val glass by vm.controller.glass.collectAsState()
    SectionCard("頭の向きで移動") {
        Text(
            "グラスを長押し（またはこのボタン）で開始し、もう一度で確定します。開始時の向きが基準で、${cfg.deadzoneDeg.roundToInt()}° 以内の傾きは無視、" +
                "速度は最大 ${cfg.maxPxPerSec.roundToInt()}px/s（1920 幅基準）。センサーが途絶えた・PC と切れた・${cfg.maxArmedMs / 1000} 秒経った場合は自動で止まります。",
            style = MaterialTheme.typography.bodySmall, color = p.textDim,
        )
        Button(
            onClick = { vm.controller.toggleHeadArmed() },
            enabled = ui.headArmed || (ui.canAdjust && glass != null),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (ui.headArmed) "確定して止める" else "頭で移動を開始") }
        if (glass == null) Text("グラス（または仮想グラス）を接続タブで選ぶと使えます。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        // 実機でヨー・ピッチの符号は未確認。向きが逆なら反転する
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("左右を反転", Modifier.weight(1f), color = p.text)
            Switch(checked = cfg.invertX, onCheckedChange = { vm.setHeadInvert(it, cfg.invertY) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("上下を反転", Modifier.weight(1f), color = p.text)
            Switch(checked = cfg.invertY, onCheckedChange = { vm.setHeadInvert(cfg.invertX, it) })
        }
        Text("SABERA 実機でのヨー・ピッチの向き（右・上が正か）は未確認です。逆に動く場合は反転してください。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
    }
}

@Composable
private fun OutputCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState, s: ProjectionState) {
    val c = vm.controller
    SectionCard("出力") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { c.toggleBlackout() },
                enabled = ui.canOperate,
                colors = ButtonDefaults.buttonColors(containerColor = if (s.blackout) Color(0xFF7F1D2A) else MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f),
            ) { Text(if (s.blackout) "暗転を解除" else "暗転") }
            OutlinedButton(onClick = { c.toggleLock() }, enabled = ui.canOperate, modifier = Modifier.weight(1f)) {
                Text(if (s.locked) "ロックを解除" else "編集ロック")
            }
        }
        Text(
            "暗転は 0.4 秒かけて切り替わります。編集ロック中は頂点・映像・プリセットを変えられません（暗転とロック解除だけできます）。",
            style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.textDim,
        )
    }
}

@Composable
private fun SceneCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState, s: ProjectionState) {
    val c = vm.controller
    val enabled = ui.canAdjust
    SectionCard("映像") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Scene.entries.forEach { sc ->
                if (sc == s.scene) {
                    FilledTonalButton(onClick = {}, enabled = enabled, modifier = Modifier.semantics { selected = true }) { Text(sc.ja) }
                } else {
                    OutlinedButton(onClick = { c.setScene(sc) }, enabled = enabled) { Text(sc.ja) }
                }
            }
        }
        ParamKey.entries.forEach { k -> ParamSlider(k, s.params[k], enabled) { c.setParam(k, it) } }
    }
}

/** スライダーは動かしている間も間引いて送る（PC 側で 1 件の履歴にまとめる）。表示は PC の値に戻る。 */
@Composable
private fun ParamSlider(k: ParamKey, serverValue: Double?, enabled: Boolean, onSend: (Double) -> Unit) {
    val p = LocalPalette.current
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf((serverValue ?: k.min).toFloat()) }
    var lastSent by remember { mutableLongStateOf(0L) }
    LaunchedEffect(serverValue) { if (!dragging && serverValue != null) local = serverValue.toFloat() }
    val steps = ((k.max - k.min) / k.step).roundToInt() - 1
    fun snap(v: Float) = (k.min + (((v - k.min) / k.step).roundToInt() * k.step)).coerceIn(k.min, k.max)
    Column {
        Row {
            Text(k.ja, Modifier.weight(1f), color = p.text)
            Text(format(k, snap(local)), style = MonoNumeric, color = p.textDim)
        }
        Slider(
            value = local,
            onValueChange = {
                dragging = true
                local = it
                val now = System.nanoTime() / 1_000_000
                if (now - lastSent > 80) {
                    lastSent = now
                    onSend(snap(it))
                }
            },
            onValueChangeFinished = {
                dragging = false
                onSend(snap(local))
            },
            valueRange = k.min.toFloat()..k.max.toFloat(),
            // 段が多すぎるもの（色相・粒子量）は連続にして、送るときに刻みへ丸める
            steps = if (steps in 1..60) steps else 0,
            enabled = enabled && serverValue != null,
            modifier = Modifier.semantics { contentDescription = "${k.ja} ${format(k, snap(local))}" },
        )
    }
}

private fun format(k: ParamKey, v: Double): String = when (k) {
    ParamKey.BRIGHTNESS -> "${(v * 100).roundToInt()}%"
    ParamKey.GRAVITY -> "%.1f %s".format(v, k.unit)
    else -> "${v.roundToInt()} ${k.unit}"
}

@Composable
private fun PresetCard(vm: ProjectionDirectorViewModel, ui: DirectorUiState, s: ProjectionState) {
    val p = LocalPalette.current
    val c = vm.controller
    var name by rememberSaveable { mutableStateOf("") }
    SectionCard("プリセット（${s.outputWidth}×${s.outputHeight}）") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("名前") },
                singleLine = true,
                enabled = ui.canAdjust,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { if (c.savePreset(name)) name = "" }, enabled = ui.canAdjust && name.isNotBlank()) { Text("保存") }
        }
        val applicable = s.applicablePresets
        if (applicable.isEmpty()) {
            Text("この解像度のプリセットはありません。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
        applicable.forEach { pr ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(pr.name, color = p.text)
                    Text(pr.scene?.ja ?: "", style = MaterialTheme.typography.bodySmall, color = p.textDim)
                }
                OutlinedButton(onClick = { c.loadPreset(pr.id) }, enabled = ui.canAdjust) { Text("適用") }
            }
        }
        // 解像度が違うものは適用できないので、件数だけ知らせる（SPEC: 誤適用しない）
        val others = s.presets.size - applicable.size
        if (others > 0) {
            Text("解像度が違うプリセットが $others 件あります（適用できません）。削除・書き出しは PC の操作パネルで行います。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
    }
}

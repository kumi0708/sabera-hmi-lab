package dev.saberahmilab.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberahmilab.core.glass.TransportKind
import kotlinx.coroutines.launch

enum class Tone { OK, WARN, DANGER, INFO, NEUTRAL }

@Composable
fun toneColor(tone: Tone): Color {
    val p = LocalPalette.current
    return when (tone) {
        Tone.OK -> p.ok
        Tone.WARN -> p.warn
        Tone.DANGER -> p.danger
        Tone.INFO -> p.info
        Tone.NEUTRAL -> p.textDim
    }
}

private fun toneIcon(tone: Tone): ImageVector? = when (tone) {
    Tone.OK -> Icons.Filled.CheckCircle
    Tone.WARN -> Icons.Filled.Warning
    Tone.DANGER -> Icons.Filled.Error
    Tone.INFO -> Icons.Filled.Info
    Tone.NEUTRAL -> null
}

/** 状態ラベル。色に加えてアイコンと文字で区別する。 */
@Composable
fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(c.copy(alpha = 0.14f))
            .border(1.dp, c.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        toneIcon(tone)?.let { Icon(it, contentDescription = null, tint = c, modifier = Modifier.size(14.dp)) }
        if (toneIcon(tone) != null) Box(Modifier.width(6.dp))
        Text(text, color = c, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** SIM / LIVE の表示。シミュレーターの結果を実機と取り違えないため、全画面に出す。 */
@Composable
fun ModeBadge(kind: TransportKind, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val (bg, fg, label) = when (kind) {
        TransportKind.SIMULATOR -> Triple(p.warn, Color(0xFF231A00), "SIM · シミュレーター")
        TransportKind.SDK -> Triple(p.ok, Color(0xFF00210F), "LIVE · 実機")
    }
    Text(
        label,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics { contentDescription = if (kind == TransportKind.SIMULATOR) "シミュレーターモード" else "実機モード" },
        color = fg,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.surface)
            .border(1.dp, p.outline, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = p.textDim, modifier = Modifier.weight(1f))
            trailing()
        }
        content()
    }
}

@Composable
fun MetricTile(label: String, value: String, modifier: Modifier = Modifier, unit: String = "", tone: Tone = Tone.NEUTRAL) {
    val p = LocalPalette.current
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(p.surfaceHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = p.textDim)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.titleLarge.merge(MonoNumeric), color = if (tone == Tone.NEUTRAL) p.text else toneColor(tone))
            if (unit.isNotEmpty()) Text(" $unit", style = MaterialTheme.typography.labelMedium, color = p.textDim, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
}

/**
 * 長押しで確定するボタン（重大操作の明示確認）。押している間ゲージが進み、離すと取り消し。
 * アクセシビリティ: スクリーンリーダーのダブルタップでは確定ダイアログ相当の onConfirm を呼ぶ。
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    holdMs: Int,
    enabled: Boolean,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.WARN,
) {
    val p = LocalPalette.current
    val c = if (enabled) toneColor(tone) else p.outline
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .heightIn(min = 56.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.surfaceHigh)
            .border(1.5.dp, c, RoundedCornerShape(12.dp))
            .semantics {
                role = Role.Button
                contentDescription = "$label（${holdMs / 1000.0}秒長押しで確定）"
                if (enabled) onClick(label) { onConfirm(); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(holdMs, easing = LinearEasing))
                        onConfirm()
                        progress.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (job.isActive) {
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(150)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(progress.value)
                .background(c.copy(alpha = 0.28f)),
        )
        Text(label, color = if (enabled) p.text else p.textDim, style = MaterialTheme.typography.titleMedium)
    }
}

/** 状態を示す小さな丸（色だけで意味を持たせない: 隣に必ず文字を置く）。 */
@Composable
fun Dot(tone: Tone, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(toneColor(tone)))
}

/** 空状態・エラー状態の案内。 */
@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = p.text)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = p.textDim)
        action()
    }
}

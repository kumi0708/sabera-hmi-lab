package dev.saberahmilab.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.core.glass.GlassLinkState
import dev.saberahmilab.core.glass.LinkIssue
import dev.saberahmilab.core.glass.LinkPhase
import dev.saberahmilab.core.glass.TransportKind

/** 接続状態の文言と色調。 */
fun linkSummary(state: GlassLinkState): Pair<String, Tone> = when (state.phase) {
    LinkPhase.DISCONNECTED -> (state.issue.messageJa.ifEmpty { "未接続" }) to
        if (state.issue == LinkIssue.NONE || state.issue == LinkIssue.USER_DISCONNECTED) Tone.NEUTRAL else Tone.WARN
    LinkPhase.CONNECTING -> "接続中…" to Tone.INFO
    LinkPhase.READY -> "接続済み" to Tone.OK
    LinkPhase.ACTIVE -> "HUD 表示中" to Tone.OK
    LinkPhase.DEGRADED -> (state.issue.messageJa.ifEmpty { "品質低下" }) to Tone.WARN
}

/** スマホ側の操作項目。どれも実際に動く処理だけを渡す（ダミーのボタンを置かない）。 */
data class LinkAction(val label: String, val primary: Boolean = false, val onClick: () -> Unit)

/**
 * グラス接続カード。原因別の案内と、今できる操作だけを表示する。
 */
@Composable
fun GlassConnectionCard(
    kind: TransportKind,
    state: GlassLinkState,
    battery: Int?,
    actions: List<LinkAction>,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val p = LocalPalette.current
    val (summary, tone) = linkSummary(state)
    SectionCard(
        title = "グラス",
        modifier = modifier,
        trailing = { ModeBadge(kind) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(summary, tone)
            state.deviceName?.let { Text(it, color = p.textDim, style = MaterialTheme.typography.bodyMedium) }
            battery?.let { Text("電池 $it%", color = p.textDim, style = MaterialTheme.typography.bodyMedium) }
        }
        val hint = when (state.issue) {
            LinkIssue.PERMISSION_DENIED -> "設定から「付近のデバイス」の権限を許可してください。"
            LinkIssue.BLUETOOTH_OFF -> "Bluetooth をオンにしてください。"
            LinkIssue.PAUSED_FOR_OTHER_APP -> "別のアプリが使っています。再開するとこのアプリに切り替えます。"
            LinkIssue.NO_REGISTERED_DEVICE -> "「グラスを選ぶ」から登録してください。"
            else -> null
        }
        (detail ?: hint)?.let { Text(it, color = p.textDim, style = MaterialTheme.typography.bodySmall) }
        if (actions.isNotEmpty()) {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { a ->
                        if (a.primary) Button(onClick = a.onClick) { Text(a.label) } else OutlinedButton(onClick = a.onClick) { Text(a.label) }
                    }
                }
            }
        }
    }
}

package dev.saberahmilab.projectiondirector.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.ModeBadge
import dev.saberahmilab.design.Palettes
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.projectiondirector.GlassMode
import dev.saberahmilab.projectiondirector.ProjectionDirectorViewModel
import dev.saberahmilab.projectiondirector.control.PcLink
import kotlinx.coroutines.delay

/** Projection Director の配色。PC の操作パネルと同じ青緑をアクセントにする（状態は色だけでなく文字でも示す）。 */
val ProjectionDirectorPalette = Palettes.Neutral.copy(
    accent = Color(0xFF5EEAD4),
    accentText = Color(0xFF03201C),
)

private enum class Tab(val label: String) { ADJUST("調整"), HUD("HUD"), CONNECT("接続"), LOG("ログ") }

@Composable
fun ProjectionDirectorScreen(
    vm: ProjectionDirectorViewModel,
    onRequestBluetoothPermissions: () -> Unit,
    onSelectLiveDevice: () -> Unit,
) {
    val p = LocalPalette.current
    val state by vm.controller.ui.collectAsState()
    val glassMode by vm.glassMode.collectAsState()
    val glass by vm.controller.glass.collectAsState()
    // PC 接続前は「接続」タブから始める
    var tab by rememberSaveable { mutableIntStateOf(if (state.pcLink == PcLink.READY) Tab.ADJUST.ordinal else Tab.CONNECT.ordinal) }
    val now by rememberTicker(250)

    Column(
        Modifier
            .fillMaxSize()
            .background(p.background)
            .safeDrawingPadding(),
    ) {
        // 上部: アプリ名と、PC・グラスの接続状態（どのタブでも見える）
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("PROJECTION DIRECTOR", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.text)
                Text("投影調整 DIRECTOR", style = MaterialTheme.typography.labelSmall, color = p.textDim)
            }
            StatusChip(state.pcLink.ja, pcTone(state.pcLink))
            glass?.let { ModeBadge(it.kind) } ?: StatusChip("グラス: ${glassMode.ja}", Tone.NEUTRAL)
        }
        TabBar(Tab.entries[tab]) { tab = it.ordinal }
        Box(Modifier.weight(1f)) {
            when (Tab.entries[tab]) {
                Tab.ADJUST -> AdjustTab(vm, state, onOpenConnect = { tab = Tab.CONNECT.ordinal })
                Tab.HUD -> HudTab(vm, glassMode)
                Tab.CONNECT -> ConnectTab(vm, onRequestBluetoothPermissions, onSelectLiveDevice)
                Tab.LOG -> LogTab(vm, now)
            }
        }
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Tab.entries.forEach { t ->
            val isSel = t == selected
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(
                    onClick = { onSelect(t) },
                    modifier = Modifier.fillMaxWidth().semantics {
                        role = Role.Tab
                        this.selected = isSel
                    },
                ) {
                    Text(t.label, color = if (isSel) p.text else p.textDim, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (isSel) p.accent else p.outline))
            }
        }
    }
}

fun pcTone(link: PcLink): Tone = when (link) {
    PcLink.READY -> Tone.OK
    PcLink.CONNECTING -> Tone.INFO
    PcLink.NEEDS_PAIRING -> Tone.WARN
    PcLink.STALE -> Tone.DANGER
    PcLink.OFFLINE -> Tone.NEUTRAL
}

/** 端末の単調時刻を一定間隔で更新する（ログの経過時間などの表示用）。 */
@Composable
fun rememberTicker(intervalMs: Long): State<Long> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(intervalMs) {
        while (true) {
            now.longValue = SystemClock.elapsedRealtime()
            delay(intervalMs)
        }
    }
    return now
}

/** GlassMode の UI 表示補助。 */
fun GlassMode.hint(): String = when (this) {
    GlassMode.NONE -> "グラスを使わず、スマホの画面だけで調整します（HUD はプレビューで確認）。"
    GlassMode.SIM -> "仮想グラス（SIM）。応答時間は実機の結果ではありません。"
    GlassMode.LIVE -> "公式 SDK で SABERA に接続します。実機での動作は未確認です。"
}

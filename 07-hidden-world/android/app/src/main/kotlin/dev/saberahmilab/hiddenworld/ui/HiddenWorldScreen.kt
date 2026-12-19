package dev.saberahmilab.hiddenworld.ui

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
import dev.saberahmilab.hiddenworld.GlassMode
import dev.saberahmilab.hiddenworld.HiddenWorldViewModel
import dev.saberahmilab.hiddenworld.domain.PcLink
import kotlinx.coroutines.delay

/** Hidden World の配色。PC 画面と同じ青緑をアクセントにする（状態は色だけでなく文字でも示す）。 */
val HiddenWorldPalette = Palettes.Neutral.copy(
    accent = Color(0xFF5EEAD4),
    accentText = Color(0xFF03201C),
)

private enum class Tab(val label: String) { PLAY("解析"), HUD("HUD"), CONNECT("接続"), LOG("ログ") }

@Composable
fun HiddenWorldScreen(
    vm: HiddenWorldViewModel,
    onRequestBluetoothPermissions: () -> Unit,
    onSelectLiveDevice: () -> Unit,
) {
    val p = LocalPalette.current
    val state by vm.controller.state.collectAsState()
    val glassMode by vm.glassMode.collectAsState()
    val glass by vm.controller.glass.collectAsState()
    // PC 接続前は「接続」タブから始める
    var tab by rememberSaveable { mutableIntStateOf(if (state.pcLink == PcLink.READY) Tab.PLAY.ordinal else Tab.CONNECT.ordinal) }
    val now by rememberTicker(250)
    val local by vm.local.collectAsState()
    var confirm by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    fun switch() {
        vm.switchMode(local == null)
        tab = Tab.CONNECT.ordinal
        confirm = false
    }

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
                Text("HIDDEN WORLD", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.text)
                Text(if (local == null) "解析担当 DECODER" else "探索担当 OPERATOR", style = MaterialTheme.typography.labelSmall, color = p.textDim)
            }
            if (local == null) StatusChip(state.pcLink.ja, pcTone(state.pcLink))
            glass?.let { ModeBadge(it.kind) } ?: StatusChip("グラス: ${glassMode.ja}", Tone.NEUTRAL)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("PC連携", "PCなし").forEachIndexed { i, label ->
                val active = (i == 1) == (local != null)
                androidx.compose.material3.FilterChip(
                    selected = active,
                    onClick = {
                        if (!active) {
                            if (local?.panel?.finished == false || state.pcLink != PcLink.OFFLINE) confirm = true
                            else switch()
                        }
                    },
                    label = { Text(label) }, modifier = Modifier.weight(1f),
                )
            }
        }
        if (confirm) ConfirmExit(if (local != null) "ミッションを終了してPC連携に戻りますか？" else "PCとの通信を切ってPCなしに切り替えますか？", { confirm = false }) { switch() }
        local?.let {
            LocalPlay(vm, it, onRequestBluetoothPermissions, onSelectLiveDevice, confirm)
            return@Column
        }
        TabBar(Tab.entries[tab]) { tab = it.ordinal }
        Box(Modifier.weight(1f)) {
            when (Tab.entries[tab]) {
                Tab.PLAY -> PlayTab(vm, state, now, onOpenConnect = { tab = Tab.CONNECT.ordinal })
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
    GlassMode.NONE -> "グラスを使わず、スマホの HUD プレビューだけで遊びます（開発・確認用）。"
    GlassMode.SIM -> "仮想グラス（SIM）。応答時間は実機の結果ではありません。"
    GlassMode.LIVE -> "公式 SDK で SABERA に接続します。実機での動作は未確認です。"
}

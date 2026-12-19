package dev.saberahmilab.hiddenworld.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.hiddenworld.GlassMode
import dev.saberahmilab.hiddenworld.HiddenWorldViewModel
import dev.saberahmilab.hiddenworld.domain.HiddenHud
import dev.saberahmilab.hiddenworld.domain.LocalMission.Stage
import dev.saberahmilab.hiddenworld.domain.LocalMission.Course

@Composable
internal fun ConfirmExit(title: String, cancel: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text(title) },
        confirmButton = { TextButton(onClick = accept) { Text("続ける") } },
        dismissButton = { TextButton(onClick = cancel) { Text("キャンセル") } })
}

@Composable
internal fun LocalPlay(
    vm: HiddenWorldViewModel, game: HiddenWorldViewModel.LocalState,
    permissions: () -> Unit, select: () -> Unit, switching: Boolean,
) {
    val p = LocalPalette.current
    val panel = game.panel
    val sdk = vm.sdk ?: return
    val link by sdk.link.collectAsState()
    LaunchedEffect(link.canSend) { if (!link.canSend) vm.pauseLocal() }
    var minutes by rememberSaveable { mutableIntStateOf(8) }
    var selected by rememberSaveable { mutableStateOf(Course.VOICE) }
    val voice = game.course == Course.VOICE
    var exit by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val scroll = rememberScrollState()
    LaunchedEffect(panel?.stage, game.paused) { scroll.scrollTo(0) }
    androidx.activity.compose.BackHandler(enabled = panel != null) {
        if (panel?.finished == true) vm.localLobby() else vm.pauseLocal()
    }
    if (voice && panel != null && !panel.finished && link.canSend && !exit && !switching) {
        VoicePanel(vm, game)
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (panel == null) {
            Text("ふたりで研究施設から脱出せよ", style = MaterialTheme.typography.titleLarge, color = p.text)
            Text("スマホ担当とSABERA担当に分かれます。誤操作は−10秒。コースは開始後に変更できません。", color = p.textDim)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected == Course.VOICE, { selected = Course.VOICE }, { Text("音声専用") })
                FilterChip(selected == Course.TOUCH, { selected = Course.TOUCH }, { Text("タッチ専用") })
            }
            Text(if (selected == Course.VOICE) "色配線 → 帰還路 → 暗証番号\n開始後、マイクをオンにして「再開」。回答は声だけです。"
                else "記号配線 → 通路 → 周波数\n画面をタップして回答します。マイクは使いません。", color = p.accent)
        }
        if (panel == null || game.paused || (!link.canSend && !panel.finished)) {
            if (panel != null) Text("一時停止  ·  " + HiddenHud.formatTime(game.remaining), color = p.accent)
            GlassLinkCard(vm, sdk, GlassMode.LIVE, permissions, select)
            if (panel == null) {
                Text("制限時間", color = p.text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (m in listOf(10, 8, 6)) FilterChip(minutes == m, { minutes = m }, { Text("${m}分") })
                }
                Button({ vm.startLocal(minutes, selected) }, Modifier.fillMaxWidth(), enabled = link.canSend) {
                    Text(if (link.canSend) "ミッション開始" else "SABERA接続後に開始")
                }
            } else {
                if (voice) Text("音声専用  ·  マイクをオンにして「再開」と発話", color = p.text)
                else Button(vm::resumeLocal, Modifier.fillMaxWidth(), enabled = link.canSend) { Text("再開") }
                TextButton({ exit = true }) { Text("ミッションを終了") }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val name = if (voice) when (panel.stage) {
                    Stage.WIRE -> "01  色配線"
                    Stage.GRID -> "02  帰還路"
                    Stage.RADIO -> "03  暗証番号"
                    else -> panel.stage.label
                } else panel.stage.label
                Text(name, Modifier.weight(1f), color = p.accent, style = MaterialTheme.typography.titleLarge)
                Text(HiddenHud.formatTime(game.remaining), color = p.text, style = MaterialTheme.typography.headlineSmall)
                if (!panel.finished) TextButton(vm::pauseLocal) { Text("停止") }
            }
            val size = game.size
            val title = when (panel.stage) {
                Stage.WIRE -> (if (voice) "色" else "記号") + "  ${panel.target}    ·    ${panel.step + 1} / $size"
                Stage.GRID -> "現在地  ${'A' + panel.position % size}${panel.position / size + 1}"
                Stage.RADIO -> (if (voice) "扉" else "通信局") + "  ${panel.target}    ·    ${panel.step + 1} / 3"
                Stage.WIN -> "全装置が復旧しました"
                Stage.LOSS -> "救難信号が途絶えました"
            }
            Text(title, Modifier.fillMaxWidth().background(p.accent.copy(alpha = 0.09f), shape).padding(18.dp),
                color = p.accent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("誤操作 ${panel.mistakes} 回   ${panel.message}", color = p.textDim)
            if (voice && !panel.finished) {
                Text("音声専用", color = p.accent, fontWeight = FontWeight.Bold)
                Text(when (panel.stage) {
                    Stage.WIRE -> "色を相手に伝え、対応する番号を「端子3」のように発話します。"
                    Stage.GRID -> "左上の出口へ進みます。「左」か「上」を1手ずつ発話します。残り ${2 * (size - 1) - panel.step} 手。"
                    else -> "扉の記号を相手に伝え、3桁の番号を「コード523」のように発話します。"
                }, color = p.text, style = MaterialTheme.typography.titleMedium)
                Text("候補を確認して「決定」。違うときは「取り消し」。", color = p.textDim)
            } else when (panel.stage) {
                Stage.WIRE -> {
                    Text("記号を読み上げ、相手が教えた端子を押してください。", color = p.text)
                    (1..size).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { n ->
                                FilledTonalButton({ vm.updateLocal(n) }, Modifier.weight(1f).height(64.dp), shape = shape) { Text("端子  $n") }
                            }
                        }
                    }
                }
                Stage.GRID -> {
                    Text("相手の道順を聞き、右か下の隣のマスをタップして出口へ。", color = p.text)
                    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().align(Alignment.CenterHorizontally)) {
                        repeat(size) { y ->
                            Row {
                                repeat(size) { x ->
                                    val i = y * size + x
                                    val current = i == panel.position
                                    val available = i == panel.position + size || (x > 0 && i == panel.position + 1)
                                    val cell = when {
                                        current -> "●"
                                        i == size * size - 1 -> "出口"
                                        else -> "${'A' + x}${y + 1}"
                                    }
                                    OutlinedButton({ vm.updateLocal(i) },
                                        Modifier.weight(1f).aspectRatio(1f).padding(1.dp),
                                        enabled = available, shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(0.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, p.accent.copy(alpha = if (available) 1f else 0.2f))) {
                                        Text(cell, color = if (current || available) p.accent else p.textDim)
                                    }
                                }
                            }
                        }
                    }
                }
                Stage.RADIO -> {
                    var digits by rememberSaveable(panel.step, panel.mistakes) { mutableStateOf("") }
                    Text("局名を伝え、聞いた周波数を入力してください。", color = p.text)
                    Text(digits.padEnd(3, '–') + " MHz", style = MaterialTheme.typography.headlineMedium, color = p.text)
                    listOf("123", "456", "789", "消0送").forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { c ->
                                FilledTonalButton({
                                    when (c) {
                                        '消' -> digits = digits.dropLast(1)
                                        '送' -> vm.updateLocal(digits.toInt())
                                        else -> if (digits.length < 3) digits += c
                                    }
                                }, Modifier.weight(1f), enabled = c != '送' || digits.length == 3, shape = shape) {
                                    Text(when (c) { '消' -> "削除"; '送' -> "送信"; else -> c.toString() })
                                }
                            }
                        }
                    }
                }
                else -> Button(vm::localLobby, Modifier.fillMaxWidth()) { Text("もう一度遊ぶ") }
            }
        }
        if (exit) ConfirmExit("進行を破棄してロビーへ戻りますか？", { exit = false }) {
            exit = false
            vm.localLobby()
        }
    }
}

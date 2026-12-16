package dev.saberahmilab.hiddenworld.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.EmptyState
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.MetricTile
import dev.saberahmilab.design.MonoNumeric
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.hiddenworld.HiddenWorldViewModel
import dev.saberahmilab.hiddenworld.domain.DecoderState
import dev.saberahmilab.hiddenworld.domain.DecoderViews
import dev.saberahmilab.hiddenworld.domain.FeedbackKind
import dev.saberahmilab.hiddenworld.domain.HiddenHud
import dev.saberahmilab.hiddenworld.domain.HiddenProtocol
import dev.saberahmilab.hiddenworld.domain.PcLink
import dev.saberahmilab.hiddenworld.domain.Phase
import dev.saberahmilab.hiddenworld.domain.PublicState
import dev.saberahmilab.simulator.HudPreview
import dev.saberahmilab.simulator.SimCanvas

/** スマホに出す直近の結果の表示時間。 */
private const val FEEDBACK_SHOW_MS = 8_000L

/**
 * 解析タブ。グラスと同じ操作（ページ・合図）に加え、スマホでだけ行う操作（目標つきの合図・ヒント）を置く。
 * 秘密の中身はスイッチで明示的に表示したときだけ出す。
 */
@Composable
fun PlayTab(vm: HiddenWorldViewModel, s: DecoderState, now: Long, onOpenConnect: () -> Unit) {
    val p = LocalPalette.current
    val pub = s.pub
    if (s.pcLink != PcLink.READY || pub == null) {
        EmptyState(
            title = s.pcLink.ja,
            body = "PC の Hidden World サーバーに接続すると、解析の情報がグラスに届きます。",
            modifier = Modifier.fillMaxSize(),
        ) { Button(onClick = onOpenConnect) { Text("接続へ") } }
        return
    }
    var confirmHint by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf("") }
    val canAct = DecoderViews.canAct(s)
    val secret = s.secret?.takeIf { it.puzzleId == pub.puzzleId }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GameSummary(pub)

        SectionCard("ページ") {
            Text(
                secret?.let { "表示中 ${it.hintPage + 1} / ${it.pageCount} ページ" } ?: if (canAct) "問題を受信しています" else phaseHint(pub),
                style = MaterialTheme.typography.titleMedium, color = p.text,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = vm.controller::previousPage, enabled = canAct && secret != null,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) { Text("◀ 前（2回タップ）") }
                Button(
                    onClick = vm.controller::nextPage, enabled = canAct && secret != null,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) { Text("次（タップ）▶") }
            }
        }

        SectionCard("合図") {
            Text("Operator の PC 画面に合図を出します。区画名（例: C4）や記号を添えられます。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
            OutlinedTextField(
                value = target,
                onValueChange = { target = it.take(HiddenProtocol.MARK_TARGET_MAX) },
                label = { Text("目標（${HiddenProtocol.MARK_TARGET_MAX} 文字まで・省略可）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.controller.mark(target) }, enabled = canAct && target.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("目標つきで合図") }
                OutlinedButton(onClick = { vm.controller.mark("") }, enabled = canAct, modifier = Modifier.heightIn(min = 48.dp)) { Text("合図だけ（長押し）") }
            }
        }

        SectionCard("ヒント") {
            val tutorial = pub.phase == Phase.TUTORIAL
            Text(
                if (tutorial) "練習中のヒントは回数とスコアに数えません。" else "使うとスコアが 200 減ります。残り ${pub.hintsLeft} 回。",
                style = MaterialTheme.typography.bodySmall, color = p.textDim,
            )
            OutlinedButton(
                onClick = { confirmHint = true }, enabled = DecoderViews.hintAvailable(s),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("ヒントを使う…") }
        }

        s.feedback?.takeIf { now - it.atMs <= FEEDBACK_SHOW_MS }?.let { fb ->
            StatusChip(fb.text, if (fb.kind == FeedbackKind.ACCEPTED) Tone.OK else if (fb.kind == FeedbackKind.REJECTED) Tone.DANGER else Tone.WARN)
        }

        SecretPreview(vm)
    }

    if (confirmHint) {
        AlertDialog(
            onDismissRequest = { confirmHint = false },
            title = { Text("ヒントを使いますか？") },
            text = { Text(if (pub.phase == Phase.TUTORIAL) "練習中なので減点はありません。" else "スコアが 200 減ります（残り ${pub.hintsLeft} 回）。ヒントはグラスの本文に追加されます。") },
            confirmButton = { TextButton(onClick = { confirmHint = false; vm.controller.useHint() }) { Text("使う") } },
            dismissButton = { TextButton(onClick = { confirmHint = false }) { Text("やめる") } },
        )
    }
}

@Composable
private fun GameSummary(pub: PublicState) {
    val p = LocalPalette.current
    SectionCard(stageTitle(pub)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("残り時間", if (pub.stage == 0 && pub.phase != Phase.RESULT) "練習" else HiddenHud.formatTime(pub.remainingMs), Modifier.weight(1f), tone = if (pub.remainingMs < 60_000 && pub.phase == Phase.STAGE) Tone.WARN else Tone.NEUTRAL)
            MetricTile("スコア", pub.score.toString(), Modifier.weight(1f))
            MetricTile("誤操作", pub.mistakes.toString(), Modifier.weight(1f))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusChip(if (pub.operatorConnected) "Operator 接続中" else "Operator 未接続", if (pub.operatorConnected) Tone.OK else Tone.WARN)
            if (pub.paused) StatusChip(pub.resumeInMs?.let { "再開まで ${(it + 999) / 1000}" } ?: "一時停止: ${pub.pauseReason ?: ""}", Tone.WARN)
            pub.progress?.let { StatusChip("相手: ${it.text}", Tone.INFO) }
        }
        pub.lastEvent?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = p.text) }
        pub.result?.takeIf { pub.phase == Phase.RESULT }?.let { r ->
            Text("RANK ${r.rank} · スコア ${r.score} · 達成 ${r.stagesCleared}/${pub.stageCount}", style = MonoNumeric, color = p.text)
            Text("再挑戦・新しい問題は PC の画面で選びます。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
    }
}

@Composable
private fun SecretPreview(vm: HiddenWorldViewModel) {
    val p = LocalPalette.current
    val show by vm.showSecretPreview.collectAsState()
    val scene by vm.controller.hudScene.collectAsState()
    SectionCard("グラス表示のプレビュー") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("秘密を表示する", color = p.text, modifier = Modifier.weight(1f))
            Switch(
                checked = show, onCheckedChange = vm::setSecretPreview,
                modifier = Modifier.semantics { contentDescription = "グラス表示のプレビューを表示する" },
            )
        }
        Text("Operator に見えない向きで使ってください。アプリを離れると自動で隠します。", style = MaterialTheme.typography.bodySmall, color = p.textDim)
        if (show) {
            HudPreview(SimCanvas(open = true, texts = scene.texts, images = scene.images), Modifier.fillMaxWidth(), caption = "送信内容（推定フォント）")
        }
    }
}

private fun stageTitle(pub: PublicState): String = when (pub.phase) {
    Phase.LOBBY -> "ロビー（${pub.difficulty.ja}）"
    Phase.RESULT -> "結果"
    else -> if (pub.stage == 0) "練習 ${pub.kind?.ja ?: ""}" else "STAGE ${pub.stage}/${pub.stageCount} ${pub.kind?.ja ?: ""}"
}

private fun phaseHint(pub: PublicState): String = when (pub.phase) {
    Phase.LOBBY -> "Operator が PC で開始するのを待っています"
    Phase.STAGE_CLEAR -> "次の区画へ移動中"
    Phase.RESULT -> "ゲーム終了"
    else -> "問題を受信しています"
}

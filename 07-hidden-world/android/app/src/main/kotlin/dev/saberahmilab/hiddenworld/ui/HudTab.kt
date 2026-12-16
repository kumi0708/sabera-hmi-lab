package dev.saberahmilab.hiddenworld.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.core.hud.HudScheduler
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.design.MonoNumeric
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.hiddenworld.GlassMode
import dev.saberahmilab.hiddenworld.HiddenWorldViewModel
import dev.saberahmilab.simulator.HudPreview
import dev.saberahmilab.simulator.SimCanvas
import dev.saberahmilab.simulator.SimControlPanel

@Composable
fun HudTab(vm: HiddenWorldViewModel, mode: GlassMode) {
    val p = LocalPalette.current
    val scene by vm.controller.hudScene.collectAsState()
    val simCanvas by vm.sim.canvas.collectAsState()
    val scheduler by vm.controller.hudScheduler.collectAsState()
    val showSecret by vm.showSecretPreview.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("グラス表示（576×360）") {
            // 秘密を含むため、解析タブのスイッチで表示を選んだときだけ出す
            if (!showSecret) {
                Text("プレビューは隠しています。解析タブの「秘密を表示する」で表示できます。", color = p.textDim)
            } else if (mode == GlassMode.SIM) {
                // 仮想グラスが「表示している」内容（遅延・欠落の注入後）
                HudPreview(simCanvas, Modifier.fillMaxWidth(), caption = "SIM: 仮想グラスに反映された内容")
            } else {
                // 実機・グラス無し: 組み立てた HUD（送信内容。表示完了ではない）
                HudPreview(
                    SimCanvas(open = true, texts = scene.texts, images = scene.images),
                    Modifier.fillMaxWidth(),
                    caption = if (mode == GlassMode.LIVE) "LIVE: 送信内容の再現（実機の表示は未確認）" else "グラス未使用: 組み立てた HUD",
                )
            }
            Text(
                "文字は推定フォント（実機より大きめ）で折り返しを見積もっています。赤枠ははみ出しを示します。",
                style = MaterialTheme.typography.bodySmall, color = p.textDim,
            )
        }
        scheduler?.let { s -> key(s) { SchedulerStats(s) } }
        if (mode == GlassMode.SIM) SimControlPanel(vm.sim, showHead = false)
    }
}

@Composable
private fun SchedulerStats(s: HudScheduler) {
    val st by s.stats.collectAsState()
    val lat = st.submitToDispatch
    SectionCard("HUD 送信") {
        Text(
            "投入 ${st.submitted} · 送出 ${st.opsDispatched} · 置換（古いフレームを送らず）${st.superseded} · 全体再描画 ${st.fullRedraws} · 未接続 ${st.notConnected}",
            style = MonoNumeric.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize), color = LocalPalette.current.textDim,
        )
        Text(
            "投入→SDK へ渡すまで p50 ${lat.p50}ms / p95 ${lat.p95}ms（n=${lat.count}）。グラスの表示完了までの時間ではありません。",
            style = MaterialTheme.typography.bodySmall, color = LocalPalette.current.textDim,
        )
        if (st.backlogged) Text("送信が滞留しています（Degraded）", color = MaterialTheme.colorScheme.error)
    }
}

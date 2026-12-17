package dev.saberahmilab.projectiondirector.ui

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
import dev.saberahmilab.projectiondirector.GlassMode
import dev.saberahmilab.projectiondirector.ProjectionDirectorViewModel
import dev.saberahmilab.simulator.HudPreview
import dev.saberahmilab.simulator.SimCanvas
import dev.saberahmilab.simulator.SimControlPanel

/** グラスの HUD の確認。SIM では仮想グラスに反映された内容、それ以外は組み立てた HUD を出す。 */
@Composable
fun HudTab(vm: ProjectionDirectorViewModel, mode: GlassMode) {
    val p = LocalPalette.current
    val scene by vm.controller.hudScene.collectAsState()
    val simCanvas by vm.sim.canvas.collectAsState()
    val scheduler by vm.controller.hudScheduler.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("グラス表示（576×360）") {
            if (mode == GlassMode.SIM) {
                HudPreview(simCanvas, Modifier.fillMaxWidth(), caption = "SIM: 仮想グラスに反映された内容")
            } else {
                HudPreview(
                    SimCanvas(open = true, texts = scene.texts, images = scene.images),
                    Modifier.fillMaxWidth(),
                    caption = if (mode == GlassMode.LIVE) "LIVE: 送信内容の再現（実機の表示は未確認）" else "グラス未使用: 組み立てた HUD",
                )
            }
            Text(
                "左の略図は四角形の相対的な形だけを示します（座標の文字は入れません）。画像の更新は最短 1 秒間隔のため、X/Y の文字より遅れて追従します。",
                style = MaterialTheme.typography.bodySmall, color = p.textDim,
            )
        }
        scheduler?.let { s -> key(s) { SchedulerStats(s) } }
        // SIM では仮想の頭を傾けて「頭で移動」を試せる
        if (mode == GlassMode.SIM) SimControlPanel(vm.sim, showHead = true)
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

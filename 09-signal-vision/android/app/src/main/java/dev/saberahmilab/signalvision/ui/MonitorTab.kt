package dev.saberahmilab.signalvision.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.signalvision.SvViewModel
import dev.saberahmilab.signalvision.domain.FreshnessState

@Composable
fun MonitorTab(vm: SvViewModel, modifier: Modifier = Modifier) {
    val freshness by vm.freshnessState.collectAsState()
    val frame by vm.selectedFrame.collectAsState()

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 安全警告ラベルは常に最上部に表示する
        Text(
            "RESEARCH / NOT FOR CROSSING",
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
        Text("本アプリは信号データ研究用です。公道横断・運転には使用しないでください。")

        val (freshnessLabel, freshnessTone) = when (freshness) {
            FreshnessState.FRESH -> "新鮮" to Tone.OK
            FreshnessState.STALE -> "古い" to Tone.WARN
            FreshnessState.INVALID -> "無効" to Tone.DANGER
            FreshnessState.DISCONNECTED -> "切断" to Tone.DANGER
            FreshnessState.NO_SOURCE -> "ソースなし" to Tone.NEUTRAL
        }
        StatusChip(text = freshnessLabel, tone = freshnessTone)

        if (frame != null) {
            SectionCard(title = "最新フレーム") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("交差点ID: ${frame!!.intersectionId}")
                    Text("フェーズ: ${frame!!.phase.ja}")
                    Text("ソース: ${frame!!.sourceMode.ja}")
                    if (frame!!.faultKind.name != "NONE") {
                        Text("⚠ フォルト: ${frame!!.faultKind.ja}")
                    }
                }
            }
        } else {
            Text("フレームなし（データ受信待ち）")
        }
    }
}

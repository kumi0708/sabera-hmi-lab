package dev.saberahmilab.vjconductor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.vjconductor.VjViewModel
import dev.saberahmilab.vjconductor.control.VjUiState
import dev.saberahmilab.vjconductor.domain.TransitionMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapTab(state: VjUiState, vm: VjViewModel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard(title = "IMUマッピング") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("ヨー → 強度 (intensity)")
                Text("ピッチ → 速度 (speed)")
                Text("ロール → 色相シフト (colorShift)")
                Text("デッドゾーン: ±5°、EMAスムージング係数: 0.15")
            }
        }

        SectionCard(title = "ジェスチャーアクション") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("タップ → シーン切り替え実行")
                Text("ダブルタップ → 次のシーンをキュー")
                Text("ホールド → 入力ロック切り替え")
            }
        }

        SectionCard(title = "トランジションモード") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransitionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.transitionMode == mode,
                        onClick = { vm.setTransitionMode(mode) },
                        label = { Text(mode.ja) },
                    )
                }
            }
        }
    }
}

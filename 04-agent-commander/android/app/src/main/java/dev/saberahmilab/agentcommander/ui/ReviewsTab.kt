package dev.saberahmilab.agentcommander.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.agentcommander.AcViewModel
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone

@Composable
fun ReviewsTab(vm: AcViewModel, modifier: Modifier = Modifier) {
    val reviews by vm.reviews.collectAsState()

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("グラスからは確認のみ可能です。承認・実行はPC上でエージェントツールを使用してください。")
        }
        if (reviews.isEmpty()) {
            item { Text("保留中のレビュー要求なし") }
        }
        items(reviews) { r ->
            SectionCard(title = "レビュー要求: ${r.riskClass.ja}リスク") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(
                        text = r.riskClass.ja,
                        tone = when (r.riskClass.name) {
                            "HIGH" -> Tone.DANGER
                            "MEDIUM" -> Tone.WARN
                            else -> Tone.OK
                        }
                    )
                    Text(r.summary)
                    Text("変更ファイル: ${r.changedFiles}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.acknowledgeReview(r.requestId) }) {
                            Text("確認")
                        }
                    }
                }
            }
        }
    }
}

package dev.saberahmilab.urbanexplorer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.urbanexplorer.UeViewModel
import dev.saberahmilab.urbanexplorer.domain.PoiCategory

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PoiListTab(vm: UeViewModel, modifier: Modifier = Modifier) {
    val pois by vm.pois.collectAsState()
    val activeCategories by vm.activeCategories.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PoiCategory.entries.forEach { cat ->
                FilterChip(
                    selected = cat in activeCategories,
                    onClick = { vm.toggleCategory(cat) },
                    label = { Text("${cat.icon} ${cat.ja}") },
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val filtered = pois.filter { it.category in activeCategories }
            if (filtered.isEmpty()) {
                item { Text("該当するPOIがありません") }
            }
            items(filtered) { poi ->
                SectionCard(title = "${poi.category.icon} ${poi.name}") {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                        Text("データ: ${poi.datasetDate}")
                        Text("ライセンス: ${poi.license}")
                    }
                }
            }
        }
    }
}

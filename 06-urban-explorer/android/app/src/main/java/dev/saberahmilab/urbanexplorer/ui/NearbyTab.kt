package dev.saberahmilab.urbanexplorer.ui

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
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.urbanexplorer.UeViewModel

@Composable
fun NearbyTab(vm: UeViewModel, modifier: Modifier = Modifier) {
    val selection by vm.selected.collectAsState()

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("※ 距離はGPS直線距離です。方位・視線推定は行いません。")

        if (selection == null) {
            Text("位置情報待ち、またはPOIなし")
            return@Column
        }
        val sel = selection!!
        val poi = sel.poi

        SectionCard(title = "${poi.category.icon} ${poi.category.ja}") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(poi.name)
                val distText = if (sel.distanceM < 1000) {
                    "直線 ${sel.distanceM.toInt()} m"
                } else {
                    "直線 ${"%.1f".format(sel.distanceM / 1000)} km"
                }
                StatusChip(text = distText, tone = Tone.INFO)
                Text("GPS精度: ±${sel.positionAccuracyM.toInt()} m")
                Text("データ: ${poi.datasetDate}")
                Text("ライセンス: ${poi.license}")
            }
        }
    }
}

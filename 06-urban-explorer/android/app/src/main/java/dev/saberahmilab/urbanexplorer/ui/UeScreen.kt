package dev.saberahmilab.urbanexplorer.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.saberahmilab.urbanexplorer.UeViewModel

@Composable
fun UeScreen(vm: UeViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.LocationOn, null) },
                    label = { Text("近隣POI") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.List, null) },
                    label = { Text("一覧") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text("設定") },
                )
            }
        }
    ) { inner ->
        when (tab) {
            0 -> NearbyTab(vm = vm, modifier = Modifier.padding(inner))
            1 -> PoiListTab(vm = vm, modifier = Modifier.padding(inner))
            2 -> UeConnectTab(vm = vm, modifier = Modifier.padding(inner))
        }
    }
}

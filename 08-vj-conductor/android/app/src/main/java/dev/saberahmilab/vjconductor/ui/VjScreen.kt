package dev.saberahmilab.vjconductor.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.saberahmilab.vjconductor.VjViewModel

@Composable
fun VjScreen(vm: VjViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val tabs = listOf("ライブ", "マップ", "シーン", "BPM", "接続", "ログ")
    val icons = listOf(
        Icons.Filled.PlayArrow,
        Icons.Filled.Adjust,
        Icons.Filled.Settings,
        Icons.Filled.MusicNote,
        Icons.Filled.Link,
        Icons.Filled.List,
    )

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icons[i], contentDescription = label) },
                        label = { Text(label) },
                    )
                }
            }
        }
    ) { inner ->
        when (tab) {
            0 -> LiveTab(state, Modifier.padding(inner))
            1 -> MapTab(state, vm, Modifier.padding(inner))
            2 -> SceneTab(state, vm, Modifier.padding(inner))
            3 -> BpmTab(state, vm, Modifier.padding(inner))
            4 -> ConnectTab(state, vm, Modifier.padding(inner))
            5 -> LogTab(Modifier.padding(inner))
        }
    }
}

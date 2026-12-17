package dev.saberahmilab.sensorfusionlab.ui

import android.app.Activity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.saberahmilab.sensorfusionlab.SflViewModel

private enum class Tab(val label: String) {
    LIVE("ライブ"),
    CALIBRATE("校正"),
    WAVE("波形"),
    STATS("統計"),
    RECORD("記録"),
    CONNECT("接続"),
    LOG("ログ"),
}

@Composable
fun SflScreen(vm: SflViewModel, activity: Activity) {
    val state by vm.uiState.collectAsState()
    var tab by remember { mutableStateOf(Tab.LIVE) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                imageVector = when (t) {
                                    Tab.LIVE      -> Icons.Default.Speed
                                    Tab.CALIBRATE -> Icons.Default.FitnessCenter
                                    Tab.WAVE      -> Icons.Default.AutoGraph
                                    Tab.STATS     -> Icons.Default.List
                                    Tab.RECORD    -> Icons.Default.Save
                                    Tab.CONNECT   -> Icons.Default.Cable
                                    Tab.LOG       -> Icons.Default.List
                                },
                                contentDescription = t.label,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        when (tab) {
            Tab.LIVE      -> LiveTab(state, vm, Modifier.padding(padding))
            Tab.CALIBRATE -> CalibrateTab(state, vm, Modifier.padding(padding))
            Tab.WAVE      -> WaveTab(state, Modifier.padding(padding))
            Tab.STATS     -> StatsTab(state, Modifier.padding(padding))
            Tab.RECORD    -> RecordTab(state, vm, Modifier.padding(padding))
            Tab.CONNECT   -> ConnectTab(state, vm, activity, Modifier.padding(padding))
            Tab.LOG       -> LogTab(state, Modifier.padding(padding))
        }
    }
}

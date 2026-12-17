package dev.saberahmilab.twinoperator.ui

import android.app.Activity
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schema
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.saberahmilab.twinoperator.ToViewModel

private enum class Tab(val label: String) {
    ENTITY("エンティティ"),
    SCENARIO("シナリオ"),
    COMPARE("比較"),
    REPLAY("再生"),
    CONNECT("接続"),
    LOG("ログ"),
}

@Composable
fun ToScreen(vm: ToViewModel, activity: Activity) {
    val state by vm.uiState.collectAsState()
    var tab by remember { mutableStateOf(Tab.ENTITY) }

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
                                    Tab.ENTITY   -> Icons.Default.Dashboard
                                    Tab.SCENARIO -> Icons.Default.Schema
                                    Tab.COMPARE  -> Icons.Default.Compare
                                    Tab.REPLAY   -> Icons.Default.PlayArrow
                                    Tab.CONNECT  -> Icons.Default.Cable
                                    Tab.LOG      -> Icons.Default.List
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
            Tab.ENTITY   -> EntityTab(state, vm, Modifier.padding(padding))
            Tab.SCENARIO -> ScenarioTab(state, vm, Modifier.padding(padding))
            Tab.COMPARE  -> CompareTab(state, Modifier.padding(padding))
            Tab.REPLAY   -> ReplayTab(state, vm, Modifier.padding(padding))
            Tab.CONNECT  -> ConnectTab(state, vm, activity, Modifier.padding(padding))
            Tab.LOG      -> LogTab(state, Modifier.padding(padding))
        }
    }
}

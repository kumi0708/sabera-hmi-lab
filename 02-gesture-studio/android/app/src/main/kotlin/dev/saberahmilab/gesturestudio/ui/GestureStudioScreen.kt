package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.saberahmilab.gesturestudio.GestureStudioViewModel

private val TABS = listOf("校正", "学習", "マッピング", "デバッグ", "接続", "ログ")

@Composable
fun GestureStudioScreen(vm: GestureStudioViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                val icons = listOf(
                    Icons.Filled.Adjust,
                    Icons.Filled.Add,
                    Icons.Filled.Tune,
                    Icons.Filled.BugReport,
                    Icons.Filled.Link,
                    Icons.Filled.List,
                )
                TABS.forEachIndexed { i, label ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icons[i], contentDescription = label) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        when (tab) {
            0 -> CalibrateTab(vm, Modifier.padding(innerPadding))
            1 -> LearnTab(vm, Modifier.padding(innerPadding))
            2 -> MappingTab(vm, Modifier.padding(innerPadding))
            3 -> DebugTab(vm, Modifier.padding(innerPadding))
            4 -> ConnectTab(vm, Modifier.padding(innerPadding))
            5 -> LogTab(vm, Modifier.padding(innerPadding))
        }
    }
}

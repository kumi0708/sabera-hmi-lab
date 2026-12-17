package dev.saberahmilab.twinoperator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.saberahmilab.twinoperator.control.ToUiState

@Composable
fun LogTab(state: ToUiState, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        reverseLayout = true,
    ) {
        items(state.logs.asReversed()) { entry ->
            Text(
                text = "[${entry.category}] ${entry.message}",
                fontSize = 11.sp,
                modifier = Modifier.padding(vertical = 1.dp),
            )
        }
    }
}

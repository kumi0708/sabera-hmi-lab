package dev.saberahmilab.urbanexplorer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.urbanexplorer.ui.UeScreen

class MainActivity : ComponentActivity() {
    private val vm: UeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SaberaTheme {
                UeScreen(vm = vm)
            }
        }
    }
}

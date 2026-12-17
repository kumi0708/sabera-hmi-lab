package dev.saberahmilab.agentcommander

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import dev.saberahmilab.agentcommander.ui.AcScreen
import dev.saberahmilab.design.SaberaTheme

class MainActivity : ComponentActivity() {
    private val vm: AcViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SaberaTheme {
                AcScreen(vm = vm)
            }
        }
    }
}

package dev.saberahmilab.sensorfusionlab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.sensorfusionlab.ui.SflScreen

class MainActivity : ComponentActivity() {
    private val vm: SflViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SaberaTheme {
                SflScreen(vm, this)
            }
        }
    }
}

package dev.saberahmilab.signalvision

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.signalvision.ui.SvScreen

class MainActivity : ComponentActivity() {
    private val vm: SvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SaberaTheme {
                SvScreen(vm = vm)
            }
        }
    }
}

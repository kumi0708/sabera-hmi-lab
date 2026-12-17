package dev.saberahmilab.gesturestudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.gesturestudio.ui.GestureStudioScreen

class MainActivity : ComponentActivity() {
    private val vm: GestureStudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SaberaTheme {
                GestureStudioScreen(vm)
            }
        }
    }
}

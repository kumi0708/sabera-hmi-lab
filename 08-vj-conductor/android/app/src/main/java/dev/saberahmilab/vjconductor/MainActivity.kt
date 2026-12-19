package dev.saberahmilab.vjconductor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.vjconductor.ui.VjScreen

class MainActivity : ComponentActivity() {
    private lateinit var binding: dev.saberahmilab.core.glass.SaberaActivityBinding

    @Deprecated("SDK のデバイス選択結果を転送")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        if (!binding.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = dev.saberahmilab.core.glass.SaberaActivityBinding(this)
        enableEdgeToEdge()
        setContent {
            SaberaTheme {
                VjScreen()
            }
        }
    }
}

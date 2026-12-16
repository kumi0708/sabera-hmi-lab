package dev.saberahmilab.machinelink

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.saberahmilab.core.glass.SaberaActivityBinding
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.machinelink.ui.MachineLinkPalette
import dev.saberahmilab.machinelink.ui.MachineLinkScreen

class MainActivity : ComponentActivity() {
    private val vm: MachineLinkViewModel by viewModels()
    private lateinit var binding: SaberaActivityBinding

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshLiveEnvironment()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // デバイス選択画面を SDK につなぐ（破棄時に自動で外す）
        binding = SaberaActivityBinding(this)
        enableEdgeToEdge()
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = vm.onForeground()

            // 画面消灯・ホームへの移動でも呼ばれる。制御を解除する
            override fun onStop(owner: LifecycleOwner) = vm.onBackground()
        })
        setContent {
            SaberaTheme(MachineLinkPalette) {
                MachineLinkScreen(
                    vm = vm,
                    onRequestBluetoothPermissions = { permissionLauncher.launch(SaberaActivityBinding.requiredPermissions) },
                    onSelectLiveDevice = { vm.selectLiveDevice(this) },
                )
            }
        }
    }

    // SDK のデバイス選択（CompanionDeviceManager）は onActivityResult で結果を返す
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!binding.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }
}

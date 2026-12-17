package dev.saberahmilab.projectiondirector

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.saberahmilab.core.glass.SaberaActivityBinding
import dev.saberahmilab.design.SaberaTheme
import dev.saberahmilab.projectiondirector.ui.ProjectionDirectorPalette
import dev.saberahmilab.projectiondirector.ui.ProjectionDirectorScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: ProjectionDirectorViewModel by viewModels()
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
            override fun onStop(owner: LifecycleOwner) = vm.onBackground()
        })
        // PC と接続して調整している間は画面を消さない（バックグラウンドでの通信維持＝フォアグラウンドサービスは未実装のため）
        lifecycleScope.launch {
            vm.keepScreenOn.collect { on ->
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        setContent {
            SaberaTheme(ProjectionDirectorPalette) {
                ProjectionDirectorScreen(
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

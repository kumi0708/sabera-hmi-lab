package dev.saberahmilab.core.glass

import android.Manifest
import android.app.Activity
import android.app.Application
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.jigglass.ble.BleCompanionDeviceService
import app.jigglass.ble.BleDeviceSelector
import app.jigglass.glass.CommandManager
import app.jigglass.glass.GestureType
import app.jigglass.glass.GlassClient
import app.jigglass.glass.GlassManager
import app.jigglass.glass.GlassesSDK
import app.jigglass.glass.SdkActivityHost
import app.jigglass.glass.SdkDevicePersistence
import app.jigglass.glass.getGlassManager
import dev.saberahmilab.core.hud.CanvasOp
import dev.saberahmilab.core.hud.HudText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * SDK の初期化。Application.onCreate で一度だけ呼ぶ（公式サンプルの GlassesSampleApplication と同じ手順）。
 */
object SaberaSdk {
    @Volatile
    private var initialized = false

    fun initialize(app: Application, logTag: String) {
        if (initialized) return
        initialized = true
        GlassesSDK.setLogger { tag, msg -> Log.d("$logTag/$tag", msg) }
        GlassesSDK.setProd(true)
        GlassesSDK.setDevicePersistence(PrefsDevicePersistence(app))
        SdkActivityHost.showBleDeviceSelectionDialog = null
    }

    private class PrefsDevicePersistence(context: Context) : SdkDevicePersistence {
        private val prefs = context.applicationContext.getSharedPreferences("sabera_sdk_device", Context.MODE_PRIVATE)
        override var lastDeviceId: String?
            get() = prefs.getString(KEY, null)
            set(value) {
                prefs.edit().apply { if (value == null) remove(KEY) else putString(KEY, value) }.apply()
            }

        private companion object {
            const val KEY = "last_device_id"
        }
    }
}

/**
 * Activity とデバイス選択画面をつなぐ。SdkActivityHost はプロセス共通なので、破棄時に必ず null に戻す。
 * Activity.onActivityResult から [onActivityResult] を呼ぶこと。
 */
class SaberaActivityBinding(private val activity: ComponentActivity) : DefaultLifecycleObserver {
    private val selector = BleDeviceSelector(activity)
    private val scope = MainScope()

    init {
        SdkActivityHost.showBleDeviceSelectionDialog = { _: Context, callback: (String?) -> Unit ->
            selector.showDialog(scope = scope, singleTarget = false, callback = callback)
        }
        activity.lifecycle.addObserver(this)
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean =
        selector.onActivityResult(requestCode, resultCode, data, scope)

    override fun onDestroy(owner: LifecycleOwner) {
        SdkActivityHost.showBleDeviceSelectionDialog = null
    }

    companion object {
        val requiredPermissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    }
}

/**
 * 公式 SDK 1.2.1 を使う GlassTransport。SDK の API を呼ぶのはこのクラスだけ（docs/sdk/SDK_API_NOTES.md）。
 */
class SdkGlassTransport(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) : GlassTransport {
    private val appContext = context.applicationContext
    private val manager: GlassManager = getGlassManager(appContext)

    override val kind = TransportKind.SDK

    private val _link = MutableStateFlow(GlassLinkState.Disconnected)
    override val link: StateFlow<GlassLinkState> = _link.asStateFlow()

    private val _gestures = MutableSharedFlow<GlassGesture>(extraBufferCapacity = 32)
    override val gestures: SharedFlow<GlassGesture> = _gestures.asSharedFlow()

    private val _imu = MutableSharedFlow<ImuSample>(extraBufferCapacity = 256)
    override val imu: SharedFlow<ImuSample> = _imu.asSharedFlow()

    private val _imuStreaming = MutableStateFlow(false)
    override val imuStreaming: StateFlow<Boolean> = _imuStreaming.asStateFlow()

    private val _battery = MutableStateFlow<Int?>(null)
    override val batteryPercent: StateFlow<Int?> = _battery.asStateFlow()

    @Volatile
    private var client: GlassClient? = null

    @Volatile
    private var commands: CommandManager? = null
    private var clientJob: Job? = null
    private var wantImu = false
    private var everConnected = false
    private var canvasOpen = false
    private var userDisconnected = false

    init {
        scope.launch {
            combine(manager.connectedDevice, manager.isConnecting, manager.isConnectionPaused) { c, connecting, paused ->
                Triple(c, connecting, paused)
            }.collect { (c, connecting, paused) ->
                if (c !== client) attach(c)
                recomputeLink(connecting, paused)
            }
        }
    }

    /** 権限と Bluetooth の状態。UI で原因別に案内するために使う。 */
    fun hasPermissions(): Boolean = SaberaActivityBinding.requiredPermissions.all {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothOn(): Boolean =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    val hasRegisteredDevice: Boolean get() = manager.hasLastConnectedDevice

    /** 権限付与や Bluetooth 切替の後に呼ぶ。 */
    fun refreshEnvironment() = recomputeLink(manager.isConnecting.value, manager.isConnectionPaused.value)

    /** OS のデバイス選択画面を開く（Activity が必要）。選ばれたら true。 */
    suspend fun selectDevice(activity: Activity): Boolean {
        userDisconnected = false
        return manager.showAutomaticSelectionDialog(activity) != null
    }

    /** 前回登録したグラスへの接続を依頼する。 */
    fun connectLast() {
        userDisconnected = false
        BleCompanionDeviceService.connectToLastDevice(appContext)
    }

    /** 接続を他アプリに譲る（登録は保持）。 */
    suspend fun pauseForOtherApp(): Boolean = client?.let { manager.pauseConnection(it) } ?: false

    suspend fun resumeFromPause(): Boolean {
        userDisconnected = false
        return manager.resumeConnection()
    }

    /** 接続を終了し、前回の接続先の記録を外す。 */
    suspend fun disconnectAndForget() {
        userDisconnected = true
        client?.let { manager.disconnect(it) }
    }

    override fun execute(op: CanvasOp): Boolean {
        val cm = commands ?: return false
        if (!cm.connected.value) return false
        when (op) {
            is CanvasOp.ReplaceTexts -> cm.sendCanvas(op.texts.map(::toElement))
            is CanvasOp.UpdateTexts -> cm.sendCanvasElements(op.texts.map(::toElement))
            is CanvasOp.PutImage -> with(op.image) { cm.sendCanvasImage(id, x, y, width, height, pixels) }
            is CanvasOp.RemoveImage -> cm.removeCanvasImage(op.id)
            CanvasOp.Clear -> cm.clearCanvas()
            CanvasOp.Close -> cm.closeCanvas()
            CanvasOp.Home -> cm.enterHomePage()
        }
        canvasOpen = when (op) {
            CanvasOp.Close, CanvasOp.Home -> false
            else -> true
        }
        recomputeLink(manager.isConnecting.value, manager.isConnectionPaused.value)
        return true
    }

    override fun setImuEnabled(enabled: Boolean) {
        wantImu = enabled
        val cm = commands ?: return
        if (!cm.connected.value) return
        if (enabled) cm.startImuData() else cm.stopImuData()
    }

    override suspend fun dropPendingSends() {
        client?.cancelPendingPackets()
    }

    private fun toElement(t: HudText) = CommandManager.CanvasElement(
        id = t.id, x = t.x, y = t.y, width = t.width, height = t.height, text = t.text,
    )

    private var micOwner: CommandManager? = null

    /** 画面側で購読している間だけ、実機の PCM16 / 16 kHz / mono を転送する。 */
    @androidx.annotation.MainThread
    fun microphonePcm(): Flow<ByteArray> = flow {
        val cm = checkNotNull(commands)
        check(cm.connected.value && micOwner == null)
        micOwner = cm
        try {
            cm.startMicStreaming()
            emitAll(cm.micAudio)
        } finally {
            if (micOwner === cm) stopMicrophone()
        }
    }

    private fun stopMicrophone() {
        val cm = micOwner ?: return
        micOwner = null
        runCatching { cm.stopMicStreaming() }.onFailure { Log.w("SABERA", "マイク停止要求に失敗") }
    }

    private fun attach(newClient: GlassClient?) {
        stopMicrophone()
        clientJob?.cancel()
        client = newClient
        commands = null
        canvasOpen = false
        _imuStreaming.value = false
        _battery.value = null
        if (newClient == null) return
        val cm = newClient.createCommandManager()
        commands = cm
        clientJob = scope.launch {
            launch {
                cm.connected.collect { connected ->
                    if (connected) {
                        everConnected = true
                        // SDK は切断で IMU 送信を止めるため、再接続後に再要求する。
                        if (wantImu) cm.startImuData()
                    } else {
                        if (micOwner === cm) stopMicrophone()
                        canvasOpen = false
                    }
                    recomputeLink(manager.isConnecting.value, manager.isConnectionPaused.value)
                }
            }
            launch {
                cm.gestureEvents.collect { g ->
                    val kind = when (g) {
                        GestureType.SINGLE_TAP -> GestureKind.TAP
                        GestureType.DOUBLE_TAP -> GestureKind.DOUBLE_TAP
                        GestureType.HOLD -> GestureKind.HOLD
                    }
                    _gestures.emit(GlassGesture(kind, SystemClock.elapsedRealtime(), InputSource.GLASS))
                }
            }
            launch {
                cm.imuData.collect { d ->
                    _imu.emit(
                        ImuSample(
                            deviceTimestampMs = d.timestampMs,
                            receivedAtMs = SystemClock.elapsedRealtime(),
                            accelXmg = d.accelXMilliG, accelYmg = d.accelYMilliG, accelZmg = d.accelZMilliG,
                            gyroXdps = d.gyroXDps, gyroYdps = d.gyroYDps, gyroZdps = d.gyroZDps,
                            pitchDeg = d.pitchDegrees, yawDeg = d.yawDegrees,
                            source = InputSource.GLASS,
                        ),
                    )
                }
            }
            launch { cm.imuDataStarted.collect { _imuStreaming.value = it } }
            launch { cm.batteryLevel.collect { _battery.value = it } }
        }
    }

    private fun recomputeLink(connecting: Boolean, paused: Boolean) {
        val c = client
        val connected = commands?.connected?.value == true
        _link.value = when {
            c != null && connected -> GlassLinkState(
                phase = if (canvasOpen) LinkPhase.ACTIVE else LinkPhase.READY,
                deviceName = c.deviceName,
            )
            connecting -> GlassLinkState(LinkPhase.CONNECTING)
            else -> GlassLinkState(LinkPhase.DISCONNECTED, issue = disconnectedIssue(paused))
        }
    }

    private fun disconnectedIssue(paused: Boolean): LinkIssue = when {
        !hasPermissions() -> LinkIssue.PERMISSION_DENIED
        !isBluetoothOn() -> LinkIssue.BLUETOOTH_OFF
        paused -> LinkIssue.PAUSED_FOR_OTHER_APP
        userDisconnected -> LinkIssue.USER_DISCONNECTED
        !manager.hasLastConnectedDevice -> LinkIssue.NO_REGISTERED_DEVICE
        everConnected -> LinkIssue.LINK_LOST
        else -> LinkIssue.NONE
    }
}

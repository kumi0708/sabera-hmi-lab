package dev.saberahmilab.vjconductor.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.roundToInt

/** IMUからマッピングされたビジュアルパラメータ (0.0 - 1.0) */
data class VjParams(
    val intensity: Float = 0.5f,   // ヨーで制御
    val speed: Float = 0.5f,       // ピッチで制御
    val colorShift: Float = 0.0f,  // ロールで制御
    val complexity: Float = 0.5f,  // 追加パラメータ
)

/** タップテンポ管理 */
class TapTempo {
    private val taps = mutableListOf<Long>()
    private val maxTaps = 8

    fun tap(nowMs: Long): Float? {
        taps.add(nowMs)
        if (taps.size > maxTaps) taps.removeAt(0)
        if (taps.size < 2) return null
        val intervals = taps.zipWithNext { a, b -> b - a }
        val avgInterval = intervals.average()
        return if (avgInterval > 0) (60_000.0 / avgInterval).toFloat() else null
    }

    fun reset() { taps.clear() }
}

/** VJエンジン: IMU入力→パラメータ変換、シーン管理、BPM管理 */
class VjEngine {
    // デッドゾーンとスムージング
    private val deadzone = 5.0f   // degrees
    private val smoothing = 0.15f // EMA係数

    private var smoothedYaw = 0f
    private var smoothedPitch = 0f
    private var smoothedRoll = 0f

    // 現在のシーン状態
    var currentScene: VjScene = VjScene.PARTICLES
        private set
    var nextScene: VjScene = VjScene.RIPPLE
        private set
    var transitionMode: TransitionMode = TransitionMode.CROSSFADE
        private set
    var inputLock: InputLock = InputLock.UNLOCKED
        private set
    var currentParams: VjParams = VjParams()
        private set
    var bpm: Float = 120f
        private set
    var beatCount: Int = 0
        private set

    private val tapTempo = TapTempo()
    private var lastBeatMs = 0L

    /** IMUサンプルからパラメータを更新する */
    fun updateFromImu(yawDeg: Float, pitchDeg: Float, rollDeg: Float) {
        if (inputLock == InputLock.LOCKED) return

        // デッドゾーン適用
        val dyaw = if (abs(yawDeg) < deadzone) 0f else yawDeg
        val dpitch = if (abs(pitchDeg) < deadzone) 0f else pitchDeg
        val droll = if (abs(rollDeg) < deadzone) 0f else rollDeg

        // EMAスムージング
        smoothedYaw = smoothedYaw * (1f - smoothing) + dyaw * smoothing
        smoothedPitch = smoothedPitch * (1f - smoothing) + dpitch * smoothing
        smoothedRoll = smoothedRoll * (1f - smoothing) + droll * smoothing

        // -90..90 → 0..1 正規化
        fun norm(v: Float, range: Float = 90f) = ((v / range) + 1f).coerceIn(0f, 1f) / 2f + 0.5f - 0.5f

        currentParams = VjParams(
            intensity = ((smoothedYaw / 90f) * 0.5f + 0.5f).coerceIn(0f, 1f),
            speed = ((smoothedPitch / 90f) * 0.5f + 0.5f).coerceIn(0f, 1f),
            colorShift = ((smoothedRoll / 90f) * 0.5f + 0.5f).coerceIn(0f, 1f),
            complexity = currentParams.complexity,
        )
    }

    /** シーンキュー: 次のシーンを設定して切り替える */
    fun cueScene(scene: VjScene) {
        if (inputLock == InputLock.LOCKED) return
        nextScene = scene
    }

    /** 実際にシーンを切り替える */
    fun triggerTransition() {
        if (inputLock == InputLock.LOCKED) return
        currentScene = nextScene
        // 次のシーンを次の候補に進める
        val scenes = VjScene.entries
        val idx = scenes.indexOf(nextScene)
        nextScene = scenes[(idx + 1) % scenes.size]
    }

    fun setTransitionMode(mode: TransitionMode) { transitionMode = mode }

    fun toggleLock() {
        inputLock = if (inputLock == InputLock.UNLOCKED) InputLock.LOCKED else InputLock.UNLOCKED
    }

    /** タップテンポ: タップ時刻を受け取りBPMを更新する */
    fun tapBeat(nowMs: Long) {
        tapTempo.tap(nowMs)?.let { bpm = it.coerceIn(40f, 300f) }
    }

    fun setBpm(newBpm: Float) { bpm = newBpm.coerceIn(40f, 300f) }

    fun resetTapTempo() { tapTempo.reset() }

    /** ビートティック: BPMに従いbeatCountを増加する */
    fun tick(nowMs: Long) {
        val beatIntervalMs = (60_000f / bpm).toLong()
        if (lastBeatMs == 0L) { lastBeatMs = nowMs; return }
        if (nowMs - lastBeatMs >= beatIntervalMs) {
            beatCount++
            lastBeatMs += beatIntervalMs
        }
    }

    fun beatCountForDisplay(): Int = (beatCount % 4) + 1

    /** BPMをControlメッセージのpayloadに変換する */
    fun controlPayload(): JsonObject = buildJsonObject {
        put("scene", currentScene.id)
        put("bpm", bpm.roundToInt())
        put("intensity", currentParams.intensity)
        put("speed", currentParams.speed)
        put("colorShift", currentParams.colorShift)
        put("transitionMode", transitionMode.id)
        put("inputLock", inputLock == InputLock.LOCKED)
    }

    /** トリガーメッセージのpayload */
    fun triggerPayload(action: String): JsonObject = buildJsonObject {
        put("action", action)
        put("scene", currentScene.id)
        put("nextScene", nextScene.id)
        put("bpm", bpm.roundToInt())
    }

    fun reset() {
        currentScene = VjScene.PARTICLES
        nextScene = VjScene.RIPPLE
        inputLock = InputLock.UNLOCKED
        currentParams = VjParams()
        bpm = 120f
        beatCount = 0
        lastBeatMs = 0L
        smoothedYaw = 0f; smoothedPitch = 0f; smoothedRoll = 0f
        tapTempo.reset()
    }
}

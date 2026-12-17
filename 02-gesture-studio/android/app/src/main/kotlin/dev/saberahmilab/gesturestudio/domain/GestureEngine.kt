package dev.saberahmilab.gesturestudio.domain

import dev.saberahmilab.fusion.HeadGesture
import dev.saberahmilab.fusion.HeadGestureConfig
import dev.saberahmilab.fusion.HeadGestureDetector
import dev.saberahmilab.fusion.HeadGestureKind
import dev.saberahmilab.fusion.HeadPose
import dev.saberahmilab.fusion.PoseValidity
import kotlin.math.abs

// ジェスチャーエンジン FSM。
// 状態: CALIBRATING → RECORDING → VALIDATING → READY → ARMED → PAUSED
// 重大操作（OSC 送信など）を頭部ジェスチャーだけで起動させない（MASTER_SPEC 5.1）。
// 認識はあくまで補助入力。タッチ確認が入力経路に存在することを想定する。

enum class EngineState { CALIBRATING, RECORDING, VALIDATING, READY, ARMED, PAUSED }

data class CalibrationResult(
    val id: String,
    val yawRangeDeg: Float,
    val pitchRangeDeg: Float,
    val complete: Boolean,
)

data class EngineStatus(
    val state: EngineState,
    val calibration: CalibrationResult?,
    val recordingGestureId: String?,
    val recordedCount: Int,
    val lastDetected: LastDetected?,
    val gestures: List<TrainedGesture>,
    val candidate: String?,      // 現在の最有力候補 ID（ARMED 時のみ）
    val candidateScore: Float,
)

data class GestureEngineConfig(
    /** 校正に必要な静止秒数。 */
    val calibrationSecs: Float = 3f,
    /** 1 ジェスチャーあたりの最低サンプル数。 */
    val minSamples: Int = 5,
    /** 記録ウィンドウ ms（この時間動きが止まったら 1 サンプル確定）。 */
    val recordWindowMs: Long = 1200,
    /** 傾きプリセットの閾値 deg（相対ヨー/ピッチ）。 */
    val tiltThresholdDeg: Float = 15f,
    /** STATIC_HOLD の静止判定。HeadPose の stationary フラグを利用する。 */
    val staticHoldMs: Long = 1500,
)

/**
 * ジェスチャーエンジン。Android 非依存。時刻は呼び出し側から渡す（決定的テスト用）。
 */
class GestureEngine(private val cfg: GestureEngineConfig = GestureEngineConfig()) {
    private var state = EngineState.READY
    private var calibrationId = "default"
    private var calibrating = false
    private var calibStartMs = 0L
    private var calibMinYaw = 0f
    private var calibMaxYaw = 0f
    private var calibMinPitch = 0f
    private var calibMaxPitch = 0f
    private var calibration: CalibrationResult? = null

    // 記録中のバッファ
    private var recordingId: String? = null
    private val recordBuffer = mutableListOf<GestureFrame>()
    private var lastMovedMs = 0L
    private val recordedSamples = mutableListOf<GestureSample>()

    // 訓練済みリスト（プリセットを初期登録）
    private val gestures = mutableListOf<TrainedGesture>()

    // 認識ウィンドウ（ARMED 時にフレームを蓄積して DTW 判定）
    private val detectBuffer = ArrayDeque<GestureFrame>()
    private val headDetector = HeadGestureDetector(HeadGestureConfig())
    private var lastDetected: LastDetected? = null
    private var cooldownUntil = Long.MIN_VALUE
    // 連続 STATIC_HOLD 判定用
    private var staticHoldStart: Long? = null

    init {
        // プリセットを初期登録（サンプルなし: 閾値ベースの特殊ハンドラを使う）
        for (k in PresetKind.entries) {
            gestures.add(TrainedGesture(id = k.id, name = k.ja, isPreset = true, enabled = true, samples = emptyList()))
        }
    }

    // --- 外部インターフェース ---

    fun status(nowMs: Long): EngineStatus {
        val (cand, score) = if (state == EngineState.ARMED) detectCandidate() else (null to Float.MAX_VALUE)
        return EngineStatus(
            state = state,
            calibration = calibration,
            recordingGestureId = recordingId,
            recordedCount = recordedSamples.size,
            lastDetected = lastDetected,
            gestures = gestures.toList(),
            candidate = cand,
            candidateScore = if (score == Float.MAX_VALUE) -1f else score,
        )
    }

    /** 頭部姿勢フレームを取り込む（IMU コールバックから毎フレーム呼ぶ）。 */
    fun acceptPose(pose: HeadPose, nowMs: Long): LastDetected? {
        if (!pose.isUsable) {
            if (state == EngineState.CALIBRATING) {
                calibrating = false  // センサー欠落で校正リセット
            }
            detectBuffer.clear()
            staticHoldStart = null
            return null
        }
        val frame = GestureFrame(pose.relYawDeg, pose.relPitchDeg, pose.deviceTimestampMs)

        // 校正中: 静止時間を蓄積してヨー・ピッチの可動域を記録
        if (state == EngineState.CALIBRATING) {
            if (!pose.stationary) {
                calibrating = false
                calibStartMs = nowMs
                calibMinYaw = pose.relYawDeg
                calibMaxYaw = pose.relYawDeg
                calibMinPitch = pose.relPitchDeg
                calibMaxPitch = pose.relPitchDeg
            } else {
                if (!calibrating) {
                    calibrating = true
                    calibStartMs = nowMs
                }
                if (pose.relYawDeg < calibMinYaw) calibMinYaw = pose.relYawDeg
                if (pose.relYawDeg > calibMaxYaw) calibMaxYaw = pose.relYawDeg
                if (pose.relPitchDeg < calibMinPitch) calibMinPitch = pose.relPitchDeg
                if (pose.relPitchDeg > calibMaxPitch) calibMaxPitch = pose.relPitchDeg
                val elapsed = nowMs - calibStartMs
                if (elapsed >= (cfg.calibrationSecs * 1000).toLong()) {
                    calibrationId = nowMs.toString()
                    calibration = CalibrationResult(
                        id = calibrationId,
                        yawRangeDeg = calibMaxYaw - calibMinYaw,
                        pitchRangeDeg = calibMaxPitch - calibMinPitch,
                        complete = true,
                    )
                    state = EngineState.READY
                }
            }
            return null
        }

        // 記録中: バッファに積んで、静止したら 1 サンプル確定
        if (state == EngineState.RECORDING) {
            recordBuffer.add(frame)
            if (!pose.stationary) lastMovedMs = nowMs
            val stillFor = if (pose.stationary) nowMs - lastMovedMs else 0L
            if (recordBuffer.size >= 3 && stillFor >= 600) {
                // 1 サンプル確定
                val sample = GestureSample(recordBuffer.toList(), nowMs)
                recordedSamples.add(sample)
                recordBuffer.clear()
            }
            return null
        }

        // ARMED 時: 検出バッファに積んで認識
        if (state == EngineState.ARMED) {
            detectBuffer.addLast(frame)
            // ウィンドウ外のフレームを破棄
            while (detectBuffer.isNotEmpty() && nowMs - detectBuffer.first().deviceMs > cfg.recordWindowMs) {
                detectBuffer.removeFirst()
            }
            // プリセット検出（sensor-fusion の HeadGestureDetector を使う）
            val headGesture = headDetector.accept(pose)
            if (headGesture != null && nowMs >= cooldownUntil) {
                val detected = presetFromHeadGesture(headGesture)
                if (detected != null) {
                    cooldownUntil = nowMs + 400
                    lastDetected = detected
                    return detected
                }
            }
            // 傾き系プリセット
            val tiltDetected = checkTiltPresets(pose, nowMs)
            if (tiltDetected != null) {
                lastDetected = tiltDetected
                return tiltDetected
            }
            // カスタムジェスチャー DTW 検出
            if (detectBuffer.size >= DtwMatcher.RESAMPLE_LEN / 2 && nowMs >= cooldownUntil) {
                val det = matchCustomGestures(detectBuffer.toList(), nowMs)
                if (det != null) {
                    cooldownUntil = nowMs + (gestures.firstOrNull { it.id == det.gestureId }?.cooldownMs ?: 400)
                    lastDetected = det
                    return det
                }
            }
        }
        return null
    }

    // --- FSM 操作 ---

    fun startCalibrate(nowMs: Long) {
        state = EngineState.CALIBRATING
        calibrating = false
        calibStartMs = nowMs
        headDetector.reset()
    }

    fun startRecord(gestureId: String, nowMs: Long) {
        // ジェスチャーが既存なら上書き準備、新規なら追加
        if (gestures.none { it.id == gestureId }) {
            gestures.add(TrainedGesture(id = gestureId, name = gestureId, isPreset = false, enabled = false, samples = emptyList()))
        }
        recordingId = gestureId
        recordBuffer.clear()
        recordedSamples.clear()
        lastMovedMs = nowMs
        state = EngineState.RECORDING
    }

    fun stopRecord(): Boolean {
        if (state != EngineState.RECORDING) return false
        state = EngineState.VALIDATING
        return true
    }

    fun saveGesture(): Boolean {
        if (state != EngineState.VALIDATING) return false
        val id = recordingId ?: return false
        if (recordedSamples.size < cfg.minSamples) return false
        val (tmplIdx, maxDist) = DtwMatcher.selectTemplate(recordedSamples)
        val idx = gestures.indexOfFirst { it.id == id }
        val updated = (if (idx >= 0) gestures[idx] else TrainedGesture(id = id, name = id, isPreset = false, enabled = true, samples = emptyList()))
            .copy(samples = recordedSamples.toList(), templateIndex = tmplIdx, withinClassMaxDist = maxDist, enabled = true)
        if (idx >= 0) gestures[idx] = updated else gestures.add(updated)
        recordingId = null
        recordedSamples.clear()
        state = EngineState.READY
        return true
    }

    fun deleteGesture(id: String) {
        gestures.removeAll { it.id == id && !it.isPreset }
    }

    fun arm() {
        if (state == EngineState.READY || state == EngineState.PAUSED) {
            headDetector.reset()
            detectBuffer.clear()
            staticHoldStart = null
            state = EngineState.ARMED
        }
    }

    fun disarm() {
        if (state == EngineState.ARMED) {
            detectBuffer.clear()
            staticHoldStart = null
            state = EngineState.READY
        }
    }

    fun pause() { if (state == EngineState.ARMED) state = EngineState.PAUSED }
    fun resume() { if (state == EngineState.PAUSED) state = EngineState.ARMED }

    fun setEnabled(id: String, enabled: Boolean) {
        val idx = gestures.indexOfFirst { it.id == id }
        if (idx >= 0) gestures[idx] = gestures[idx].copy(enabled = enabled)
    }

    fun calibrationProgress(nowMs: Long): Float {
        if (state != EngineState.CALIBRATING || !calibrating) return 0f
        val elapsed = (nowMs - calibStartMs).toFloat()
        return (elapsed / (cfg.calibrationSecs * 1000)).coerceIn(0f, 1f)
    }

    // --- 内部ヘルパー ---

    private fun presetFromHeadGesture(hg: HeadGesture): LastDetected? {
        val kind = when (hg.kind) {
            HeadGestureKind.NOD -> PresetKind.NOD
            HeadGestureKind.SHAKE -> PresetKind.SHAKE
        }
        val g = gestures.firstOrNull { it.id == kind.id && it.enabled } ?: return null
        return LastDetected(g.id, score = 0.1f, durationMs = 400, calibrationId = calibrationId)
    }

    private fun checkTiltPresets(pose: HeadPose, nowMs: Long): LastDetected? {
        if (nowMs < cooldownUntil) return null
        // 傾き（左右・前）：相対角が閾値を超えたとき
        val candidates = mutableListOf<Pair<String, Float>>()
        if (pose.relYawDeg < -cfg.tiltThresholdDeg) {
            candidates.add(PresetKind.TILT_LEFT.id to abs(pose.relYawDeg))
        }
        if (pose.relYawDeg > cfg.tiltThresholdDeg) {
            candidates.add(PresetKind.TILT_RIGHT.id to pose.relYawDeg)
        }
        if (pose.relPitchDeg > cfg.tiltThresholdDeg) {
            candidates.add(PresetKind.TILT_FORWARD.id to pose.relPitchDeg)
        }
        // 静止保持
        if (pose.stationary) {
            if (staticHoldStart == null) staticHoldStart = nowMs
            if (nowMs - (staticHoldStart ?: nowMs) >= cfg.staticHoldMs) {
                val g = gestures.firstOrNull { it.id == PresetKind.STATIC_HOLD.id && it.enabled }
                if (g != null) {
                    cooldownUntil = nowMs + 1200
                    staticHoldStart = null
                    return LastDetected(g.id, score = 0.05f, durationMs = cfg.staticHoldMs, calibrationId = calibrationId)
                }
            }
        } else {
            staticHoldStart = null
        }
        val best = candidates.maxByOrNull { it.second }
        if (best != null) {
            val g = gestures.firstOrNull { it.id == best.first && it.enabled } ?: return null
            cooldownUntil = nowMs + 600
            return LastDetected(g.id, score = 0.2f, durationMs = 200, calibrationId = calibrationId)
        }
        return null
    }

    private fun matchCustomGestures(frames: List<GestureFrame>, nowMs: Long): LastDetected? {
        var bestId: String? = null
        var bestScore = Float.MAX_VALUE
        var secondScore = Float.MAX_VALUE
        for (g in gestures) {
            if (g.isPreset || !g.enabled || g.samples.isEmpty()) continue
            val score = DtwMatcher.matchScore(g, frames)
            val thr = DtwMatcher.threshold(g)
            if (score < thr) {
                if (score < bestScore) {
                    secondScore = bestScore
                    bestScore = score
                    bestId = g.id
                } else if (score < secondScore) {
                    secondScore = score
                }
            }
        }
        // 最良候補と次点の差が小さい場合は拒否（SPEC: 曖昧な動作は拒否する）
        if (bestId == null) return null
        val trained = gestures.first { it.id == bestId }
        val thr = DtwMatcher.threshold(trained)
        if (secondScore < Float.MAX_VALUE && (secondScore - bestScore) < thr * 0.3f) return null
        return LastDetected(bestId, score = bestScore, durationMs = frames.last().deviceMs - frames.first().deviceMs, calibrationId = calibrationId)
    }

    private fun detectCandidate(): Pair<String?, Float> {
        if (detectBuffer.size < 3) return null to Float.MAX_VALUE
        var bestId: String? = null
        var bestScore = Float.MAX_VALUE
        for (g in gestures) {
            if (g.isPreset || !g.enabled || g.samples.isEmpty()) continue
            val score = DtwMatcher.matchScore(g, detectBuffer.toList())
            if (score < bestScore) {
                bestScore = score
                bestId = g.id
            }
        }
        return bestId to bestScore
    }
}

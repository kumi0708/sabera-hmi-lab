package dev.saberahmilab.sensorfusionlab.domain

import dev.saberahmilab.core.glass.ImuSample
import dev.saberahmilab.fusion.HeadPose
import dev.saberahmilab.fusion.ImuStreamStats
import dev.saberahmilab.fusion.ImuTracker
import dev.saberahmilab.fusion.ImuTrackerConfig
/**
 * SflEngine が UI / テストに公開する状態スナップショット。
 */
data class SflEngineStatus(
    val state: SflState,
    val sourceKind: SourceKind?,
    /** 現在の HeadPose。グラス未接続 / 校正前は null。 */
    val pose: HeadPose?,
    val streamStats: ImuStreamStats,
    val calibrationId: String?,
    /** 校正に必要な静止秒数の進捗 0..1。 */
    val calibrationProgress: Float,
    /** 現在の記録バッファのサンプル数。 */
    val recordCount: Int,
    /** 最後に記録を終えたセッションのメタ。 */
    val lastMeta: RecordMeta?,
)

data class SflEngineConfig(
    /** 校正に必要な静止時間 ms。 */
    val calibrationMs: Long = 3_000,
    /** STALE 判定（ImuTracker と同値）。 */
    val staleMs: Long = 500,
    /** 記録バッファの最大サンプル数（約 50Hz × 60s × 30min）。 */
    val maxRecordSamples: Int = 90_000,
)

/**
 * IMU ストリームを受け取り、校正・記録・統計を管理するドメインエンジン。
 * Android 非依存（JVM テスト可）。時刻は呼び出し側から渡す。
 */
class SflEngine(private val cfg: SflEngineConfig = SflEngineConfig()) {

    private var state = SflState.IDLE
    private var sourceKind: SourceKind? = null
    private val imuTracker = ImuTracker(ImuTrackerConfig(staleAfterMs = cfg.staleMs))

    // 校正
    private var calibStartMs = Long.MIN_VALUE
    private var calibrationId: String? = null
    // 記録
    private val imuBuffer = mutableListOf<ImuRecord>()
    private val poseBuffer = mutableListOf<PoseRecord>()
    private var recordStartMs = Long.MIN_VALUE
    private var lastMeta: RecordMeta? = null
    private var sessionCounter = 0

    // 最新姿勢
    private var latestPose: HeadPose? = null

    // --- 外部インターフェース ---

    fun status(nowMs: Long): SflEngineStatus {
        val stats = imuTracker.currentStats
        val progress = when {
            state == SflState.CALIBRATING && calibStartMs != Long.MIN_VALUE ->
                ((nowMs - calibStartMs).toFloat() / cfg.calibrationMs).coerceIn(0f, 1f)
            calibrationId != null -> 1f
            else -> 0f
        }
        return SflEngineStatus(
            state = state,
            sourceKind = sourceKind,
            pose = latestPose,
            streamStats = stats,
            calibrationId = calibrationId,
            calibrationProgress = progress,
            recordCount = imuBuffer.size,
            lastMeta = lastMeta,
        )
    }

    fun setSource(kind: SourceKind?) {
        sourceKind = kind
        imuTracker.recenter()
        latestPose = null
        state = if (kind == null) SflState.IDLE else SflState.LIVE
    }

    fun startCalibrate(nowMs: Long) {
        if (state != SflState.LIVE && state != SflState.CALIBRATING) return
        calibStartMs = nowMs
        state = SflState.CALIBRATING
    }

    fun startRecord(nowMs: Long): Boolean {
        if (state != SflState.LIVE) return false
        imuBuffer.clear()
        poseBuffer.clear()
        recordStartMs = nowMs
        state = SflState.RECORDING
        return true
    }

    fun stopRecord(nowMs: Long): RecordMeta? {
        if (state != SflState.RECORDING) return null
        sessionCounter++
        val meta = RecordMeta(
            sessionId = "session_$sessionCounter",
            sourceKind = sourceKind?.id ?: "unknown",
            startMonoMs = recordStartMs,
            endMonoMs = nowMs,
            sampleCount = imuBuffer.size,
            calibrationId = calibrationId ?: "none",
        )
        lastMeta = meta
        state = SflState.REVIEWING
        return meta
    }

    fun discardRecord() {
        imuBuffer.clear()
        poseBuffer.clear()
        state = if (sourceKind != null) SflState.LIVE else SflState.IDLE
    }

    fun recenter() {
        imuTracker.recenter()
    }

    /**
     * IMU サンプルを受け取る。HeadPose を返す（null = 十分なデータがない）。
     * 記録中は ImuRecord と PoseRecord をバッファに追加する。
     */
    fun accept(sample: ImuSample, nowMs: Long): HeadPose? {
        val pose = imuTracker.accept(sample) ?: return null
        latestPose = pose

        // 校正中：静止していれば時間を進める
        if (state == SflState.CALIBRATING) {
            if (pose.stationary) {
                val progress = ((nowMs - calibStartMs).toFloat() / cfg.calibrationMs).coerceIn(0f, 1f)
                if (progress >= 1f) {
                    calibrationId = "cal_$nowMs"
                    state = SflState.LIVE
                }
            } else {
                // 動いたらリセット
                calibStartMs = nowMs
            }
        }

        // 記録中
        if (state == SflState.RECORDING && imuBuffer.size < cfg.maxRecordSamples) {
            imuBuffer.add(
                ImuRecord(
                    sourceKind = sourceKind?.id ?: "unknown",
                    deviceTimestampMs = sample.deviceTimestampMs,
                    receivedAtMs = sample.receivedAtMs,
                    accelXmg = sample.accelXmg,
                    accelYmg = sample.accelYmg,
                    accelZmg = sample.accelZmg,
                    gyroXdps = sample.gyroXdps,
                    gyroYdps = sample.gyroYdps,
                    gyroZdps = sample.gyroZdps,
                    pitchDeg = sample.pitchDeg,
                    yawDeg = sample.yawDeg,
                ),
            )
            poseBuffer.add(
                PoseRecord(
                    deviceTimestampMs = sample.deviceTimestampMs,
                    receivedAtMs = sample.receivedAtMs,
                    relYawDeg = pose.relYawDeg,
                    relPitchDeg = pose.relPitchDeg,
                    rawYawDeg = pose.rawYawDeg,
                    rawPitchDeg = pose.rawPitchDeg,
                    gyroXdps = pose.gyroDps.first,
                    gyroYdps = pose.gyroDps.second,
                    gyroZdps = pose.gyroDps.third,
                    stationary = pose.stationary,
                    estimatedHz = imuTracker.currentStats.estimatedIntervalMs?.let { 1000f / it },
                ),
            )
        }

        return pose
    }

    /** 現在のバッファの ImuRecord スナップショット（再生・検査用）。 */
    fun imuSnapshot(): List<ImuRecord> = imuBuffer.toList()

    /** 現在のバッファの PoseRecord スナップショット（再生・検査用）。 */
    fun poseSnapshot(): List<PoseRecord> = poseBuffer.toList()
}

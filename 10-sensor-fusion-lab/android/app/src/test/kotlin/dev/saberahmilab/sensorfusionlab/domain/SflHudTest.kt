package dev.saberahmilab.sensorfusionlab.domain

import dev.saberahmilab.fusion.HeadPose
import dev.saberahmilab.fusion.ImuStreamStats
import dev.saberahmilab.fusion.PoseValidity
import org.junit.Test
import org.junit.Assert.*

class SflHudTest {

    private fun makeStatus(
        state: SflState = SflState.LIVE,
        sourceKind: SourceKind? = SourceKind.SIMULATOR,
        pose: HeadPose? = null,
        calibProgress: Float = 0f,
        recordCount: Int = 0,
    ) = SflEngineStatus(
        state = state,
        sourceKind = sourceKind,
        pose = pose,
        streamStats = ImuStreamStats(received = 50),
        calibrationId = null,
        calibrationProgress = calibProgress,
        recordCount = recordCount,
        lastMeta = null,
    )

    @Test
    fun buildReturnsSeven() {
        val scene = SflHud.build(makeStatus(), 0L)
        assertEquals(7, scene.texts.size)
    }

    @Test
    fun idleShowsDashSource() {
        val scene = SflHud.build(makeStatus(state = SflState.IDLE, sourceKind = null), 0L)
        val text0 = scene.texts[0]!!.text
        assertTrue("Expected '---' in source text, got: $text0", text0.contains("---"))
    }

    @Test
    fun recordingShowsRecLabel() {
        val scene = SflHud.build(makeStatus(state = SflState.RECORDING, recordCount = 42), 0L)
        val recText = scene.texts[6]!!.text
        assertTrue("Expected REC label, got: $recText", recText.contains("REC"))
        val subText = scene.texts[4]!!.text
        assertTrue("Expected sample count, got: $subText", subText.contains("42"))
    }

    @Test
    fun poseNodataShowsDashes() {
        val scene = SflHud.build(makeStatus(pose = null), 0L)
        val yawText = scene.texts[2]!!.text
        assertTrue("Expected '---' for no-data yaw, got: $yawText", yawText.contains("---"))
    }
}

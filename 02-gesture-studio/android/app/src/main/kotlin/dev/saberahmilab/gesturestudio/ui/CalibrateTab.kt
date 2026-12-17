package dev.saberahmilab.gesturestudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.saberahmilab.design.SectionCard
import dev.saberahmilab.design.StatusChip
import dev.saberahmilab.design.Tone
import dev.saberahmilab.gesturestudio.GestureStudioViewModel
import dev.saberahmilab.gesturestudio.domain.EngineState

@Composable
fun CalibrateTab(vm: GestureStudioViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val engineStatus = state.engineStatus
    val calibrating = engineStatus?.state == EngineState.CALIBRATING

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("校正") {
            Text(
                "グラスを装着して正面を向き、3 秒間静止します。バイアス推定と可動域を記録します。",
                style = MaterialTheme.typography.bodySmall,
            )
            StatusChip(
                text = if (calibrating) "校正中..." else if (engineStatus?.calibration != null) "校正済み" else "未校正",
                tone = when {
                    calibrating -> Tone.INFO
                    engineStatus?.calibration != null -> Tone.OK
                    else -> Tone.NEUTRAL
                },
            )
            if (calibrating) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            engineStatus?.calibration?.let { cal ->
                Text("ヨー可動域: ${"%.1f".format(cal.yawRangeDeg)}°")
                Text("ピッチ可動域: ${"%.1f".format(cal.pitchRangeDeg)}°")
            }
            Button(
                onClick = { vm.controller.startCalibrate() },
                enabled = !calibrating,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("校正開始")
            }
        }

        SectionCard("モード操作") {
            Text(
                "ARMED モードでジェスチャー認識を開始します。グラスのタップでも切替できます。",
                style = MaterialTheme.typography.bodySmall,
            )
            val armed = engineStatus?.state == EngineState.ARMED
            val paused = engineStatus?.state == EngineState.PAUSED
            StatusChip(
                text = engineStatus?.state?.name ?: "READY",
                tone = if (armed) Tone.INFO else Tone.NEUTRAL,
            )
            if (!armed && !paused) {
                Button(
                    onClick = { vm.controller.arm() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("ARMED（認識開始）") }
            } else {
                FilledTonalButton(
                    onClick = { if (armed) vm.controller.pause() else vm.controller.resume() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (armed) "一時停止" else "再開") }
                Button(
                    onClick = { vm.controller.disarm() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("DISARM（認識停止）") }
            }
        }

        engineStatus?.lastDetected?.let { det ->
            SectionCard("最後に検出したジェスチャー") {
                Text("ID: ${det.gestureId}")
                Text("スコア: ${"%.3f".format(det.score)}")
                Text("長さ: ${det.durationMs} ms")
            }
        }
    }
}

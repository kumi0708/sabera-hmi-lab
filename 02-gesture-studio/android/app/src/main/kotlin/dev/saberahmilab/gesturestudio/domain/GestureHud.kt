package dev.saberahmilab.gesturestudio.domain

import dev.saberahmilab.core.hud.HudScene
import dev.saberahmilab.core.hud.HudText

// ジェスチャースタジオの HUD シーン構築。
// テキスト ID の割当:
//   0: 動作モード行   "TRAIN / LIVE  PAUSED"
//   1: 候補と最高スコア行  "[NOD  0.08]"
//   2: 割当先・発火状態  "PC:SPACE  FIRED"
//   3: 校正プログレスバー  "●●●●○○○○○○  40%"
//   4: ヒントまたは状態の補足

object GestureHud {

    fun build(status: EngineStatus, binding: MappingBinding?, nowMs: Long): HudScene {
        val texts = mutableListOf<HudText>()

        // 0: モード行
        val modeStr = when (status.state) {
            EngineState.CALIBRATING -> "CALIBRATE"
            EngineState.RECORDING   -> "TRAIN${if (status.recordingGestureId != null) "  ${status.recordedCount}/5" else ""}"
            EngineState.VALIDATING  -> "VALIDATE"
            EngineState.READY       -> "READY"
            EngineState.ARMED       -> "LIVE"
            EngineState.PAUSED      -> "PAUSED"
        }
        texts.add(HudText(id = 0, x = 16, y = 10, width = 544, height = 30, text = modeStr))

        // 1: 候補行（ARMED のみ）
        if (status.state == EngineState.ARMED) {
            val candStr = if (status.candidate != null && status.candidateScore >= 0f) {
                val name = status.gestures.firstOrNull { it.id == status.candidate }?.name ?: status.candidate
                val score = "%.2f".format(status.candidateScore)
                "[$name  $score]"
            } else {
                "--"
            }
            texts.add(HudText(id = 1, x = 16, y = 44, width = 544, height = 26, text = candStr))
        } else if (status.state == EngineState.RECORDING) {
            val bar = progressBar(status.recordedCount, 5)
            texts.add(HudText(id = 1, x = 16, y = 44, width = 544, height = 26, text = "サンプル$bar"))
        } else {
            texts.add(HudText(id = 1, x = 16, y = 44, width = 544, height = 26, text = ""))
        }

        // 2: 割当先 + 最後に発火した結果
        val bindStr = if (status.state == EngineState.ARMED && binding != null && binding.target != MappingTarget.NONE) {
            val fired = if (status.lastDetected != null) "  FIRED" else ""
            "${binding.target.ja.take(8)}:${binding.action.take(10)}$fired"
        } else ""
        texts.add(HudText(id = 2, x = 16, y = 74, width = 544, height = 26, text = bindStr))

        // 3: 校正プログレス
        if (status.state == EngineState.CALIBRATING) {
            val pct = (status.calibration?.let { 100 } ?: 0).coerceIn(0, 100)
            val bar = progressBar((pct / 10), 10)
            texts.add(HudText(id = 3, x = 16, y = 104, width = 544, height = 26, text = "校正 $bar $pct%"))
        } else {
            texts.add(HudText(id = 3, x = 16, y = 104, width = 544, height = 26, text = ""))
        }

        // 4: ヒント
        val hint = when (status.state) {
            EngineState.CALIBRATING -> "正面を向いて静止してください"
            EngineState.RECORDING   -> "動作して停止でサンプル確定"
            EngineState.VALIDATING  -> "保存するかスタジオで確認"
            EngineState.READY       -> "タップで認識開始"
            EngineState.ARMED       -> if (status.lastDetected != null) status.lastDetected.gestureId else ""
            EngineState.PAUSED      -> "タップで再開"
        }
        texts.add(HudText(id = 4, x = 16, y = 134, width = 544, height = 24, text = hint.take(24)))

        return HudScene.of(texts = texts, images = emptyList())
    }

    private fun progressBar(filled: Int, total: Int): String {
        val f = filled.coerceIn(0, total)
        return "●".repeat(f) + "○".repeat(total - f)
    }
}

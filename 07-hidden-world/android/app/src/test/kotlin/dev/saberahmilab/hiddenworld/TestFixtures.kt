package dev.saberahmilab.hiddenworld

import dev.saberahmilab.comm.jsonObj
import kotlinx.serialization.json.JsonObject

/** PC サーバー（game.ts の publicFor / secretFor）と同じ形の payload を作る。 */
object Fixtures {
    fun publicPayload(
        phase: String = "STAGE",
        stage: Int = 1,
        kind: String? = "wiring",
        puzzleId: String? = "p1",
        remainingMs: Long = 480_000,
        paused: Boolean = false,
        hintsLeft: Int = 2,
        serverMs: Long = 10_000,
        lastEvent: Map<String, Any?>? = null,
    ): JsonObject = jsonObj(
        "phase" to phase, "stage" to stage, "stageCount" to 3, "kind" to kind, "puzzleId" to puzzleId, "revision" to 3,
        "remainingMs" to remainingMs, "timeLimitMs" to 480_000, "paused" to paused, "pauseReason" to null, "resumeInMs" to null,
        "difficulty" to "normal", "tutorial" to true, "score" to 0, "mistakes" to 0, "hintsUsed" to 0, "hintsLeft" to hintsLeft,
        "roles" to mapOf("operator" to true, "decoder" to true), "decoderPage" to mapOf("page" to 0, "pageCount" to 3),
        "publicObjects" to null, "progress" to mapOf("kind" to kind, "text" to "0/4 接続"), "mark" to null,
        "lastEvent" to lastEvent, "result" to null, "serverMs" to serverMs,
    )

    fun wiringSecret(puzzleId: String = "p1", hintPage: Int = 0, pageCount: Int = 3, hints: List<String> = emptyList()): JsonObject = jsonObj(
        "role" to "decoder", "puzzleId" to puzzleId, "stage" to 1, "kind" to "wiring", "hintPage" to hintPage, "pageCount" to pageCount,
        "privatePayload" to mapOf(
            "kind" to "wiring",
            "entries" to (0 until pageCount * 2).map { i -> mapOf("panelId" to "A-${i + 1}", "order" to listOf("○", "△", "□", "◇")) },
        ),
        "hints" to hints,
    )
}

package dev.saberahmilab.hiddenworld.domain

import dev.saberahmilab.comm.bool
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.obj
import dev.saberahmilab.comm.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Hidden World のアプリ固有メッセージ（SPEC.md 通信の章）。PC 側の定義は desktop/server/protocol.ts。
// 両者の値を変えるときは必ず同時に変え、契約テスト（HiddenProtocolTest・HiddenHudTest）を更新する。

object HiddenProtocol {
    const val APP_ID = "hiddenworld"
    const val ROLE_DECODER = "decoder"

    const val T_PUBLIC = "game.public"
    const val T_SECRET = "game.secret"
    const val T_ACTION = "game.action"
    const val T_RESULT = "game.result"

    /** 合図の目標の最大長（PC は 8 文字で切り、16 文字を超えると形式不正で拒否する）。 */
    const val MARK_TARGET_MAX = 8

    /** 既定の接続先（USB 接続して adb reverse tcp:8702 tcp:8702）。 */
    const val DEFAULT_PORT = 8702
    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

enum class Phase {
    LOBBY, TUTORIAL, STAGE, STAGE_CLEAR, RESULT;

    companion object {
        fun fromWire(s: String?): Phase? = entries.firstOrNull { it.name == s }
    }
}

enum class Difficulty(val wire: String, val ja: String) {
    EASY("easy", "やさしい"),
    NORMAL("normal", "ふつう"),
    HARD("hard", "むずかしい"),
    ;

    companion object {
        fun fromWire(s: String?): Difficulty? = entries.firstOrNull { it.wire == s }
    }
}

enum class PuzzleKind(val wire: String, val ja: String) {
    WIRING("wiring", "配線"),
    ROUTE("route", "ルート"),
    FREQUENCY("frequency", "周波数"),
    ;

    companion object {
        fun fromWire(s: String?): PuzzleKind? = entries.firstOrNull { it.wire == s }
    }
}

/** Decoder が送れる操作（PC の DECODER_ACTIONS）。 */
enum class DecoderAction(val wire: String, val ja: String) {
    PAGE("page", "ページ切替"),
    MARK("mark", "合図"),
    HINT("hint", "ヒント"),
}

/** 拒否理由（PC の REJECT_REASONS と同じ文言）。 */
enum class RejectReason(val ja: String) {
    STALE_PUZZLE("古い問題への入力です"),
    REVISION_MISMATCH("状態が更新されています。最新の画面で操作してください"),
    NOT_PLAYING("いまは操作できません"),
    PAUSED("一時停止中です"),
    ROLE_DENIED("この役割では実行できない操作です"),
    OUT_OF_RANGE("値が範囲外です"),
    NO_HINTS("ヒントが残っていません"),
    SCHEMA("形式が不正です"),
    ;

    companion object {
        fun fromWire(s: String?): RejectReason? = entries.firstOrNull { it.name == s }
    }
}

data class Progress(val kind: PuzzleKind?, val text: String)

data class MarkEvent(val target: String, val label: String, val serverMs: Long, val seq: Long)

data class LastEvent(val kind: String, val text: String, val serverMs: Long, val seq: Long)

data class GameResult(
    val outcome: String,
    val stagesCleared: Int,
    val remainingMs: Long,
    val mistakes: Int,
    val hintsUsed: Int,
    val score: Long,
    val rank: String,
    val seed: Long,
    val difficulty: Difficulty?,
    val durationMs: Long,
)

/** Decoder 宛ての公開状態（PC は publicObjects を Decoder に送らない）。 */
data class PublicState(
    val phase: Phase,
    val stage: Int,
    val stageCount: Int,
    val kind: PuzzleKind?,
    val puzzleId: String?,
    val revision: Long,
    /** PC 基準の残り時間。端末の時刻で数え直さない。 */
    val remainingMs: Long,
    val timeLimitMs: Long,
    val paused: Boolean,
    val pauseReason: String?,
    val resumeInMs: Long?,
    val difficulty: Difficulty,
    val tutorial: Boolean,
    val score: Long,
    val mistakes: Int,
    val hintsUsed: Int,
    val hintsLeft: Int,
    val operatorConnected: Boolean,
    val decoderConnected: Boolean,
    val progress: Progress?,
    val mark: MarkEvent?,
    val lastEvent: LastEvent?,
    val result: GameResult?,
    /** PC の単調時刻。端末の時刻と直接比べない。 */
    val serverMs: Long,
)

data class WiringEntry(val panelId: String, val order: List<String>)
data class FrequencyEntry(val lamps: String, val low: Int, val high: Int)

/** Decoder だけが受け取る秘密（PC の PuzzleSecret）。 */
sealed interface PuzzleSecret {
    data class Wiring(val entries: List<WiringEntry>) : PuzzleSecret
    data class Route(val size: Int, val hazards: List<String>, val start: String, val exit: String, val revealedPosition: String?) : PuzzleSecret
    data class Frequency(val entries: List<FrequencyEntry>) : PuzzleSecret
}

data class SecretState(
    val puzzleId: String,
    val stage: Int,
    val kind: PuzzleKind,
    /** 0 始まり。 */
    val hintPage: Int,
    val pageCount: Int,
    val payload: PuzzleSecret,
    val hints: List<String>,
)

data class ActionResult(
    val commandId: String,
    val accepted: Boolean,
    val consequence: String?,
    val reason: RejectReason?,
    /** 端末が知らない理由コードもそのまま残す。 */
    val reasonCode: String?,
    val reasonText: String?,
    val revision: Long?,
)

/** game.secret の解釈結果。問題が無いとき PC は puzzleId=null を送る。 */
sealed interface SecretMessage {
    data object NoPuzzle : SecretMessage
    data class Puzzle(val secret: SecretState) : SecretMessage
}

/** payload と型の相互変換。形式が合わないものは null（受け取らない）。 */
object HiddenCodec {

    fun parsePublic(p: JsonObject): PublicState? {
        val phase = Phase.fromWire(p.str("phase")) ?: return null
        val difficulty = Difficulty.fromWire(p.str("difficulty")) ?: return null
        val roles = p.obj("roles")
        val kindRaw = p.str("kind")
        val kind = PuzzleKind.fromWire(kindRaw)
        if (kindRaw != null && kind == null) return null
        return PublicState(
            phase = phase,
            stage = p.long("stage")?.toInt() ?: return null,
            stageCount = p.long("stageCount")?.toInt() ?: return null,
            kind = kind,
            puzzleId = p.str("puzzleId"),
            revision = p.long("revision") ?: 0,
            remainingMs = p.long("remainingMs") ?: return null,
            timeLimitMs = p.long("timeLimitMs") ?: return null,
            paused = p.bool("paused") ?: false,
            pauseReason = p.str("pauseReason"),
            resumeInMs = p.long("resumeInMs"),
            difficulty = difficulty,
            tutorial = p.bool("tutorial") ?: false,
            score = p.long("score") ?: 0,
            mistakes = p.long("mistakes")?.toInt() ?: 0,
            hintsUsed = p.long("hintsUsed")?.toInt() ?: 0,
            hintsLeft = p.long("hintsLeft")?.toInt() ?: 0,
            operatorConnected = roles?.bool("operator") ?: false,
            decoderConnected = roles?.bool("decoder") ?: false,
            progress = p.obj("progress")?.let { o -> o.str("text")?.let { Progress(PuzzleKind.fromWire(o.str("kind")), it) } },
            mark = p.obj("mark")?.let { o ->
                MarkEvent(o.str("target") ?: "", o.str("label") ?: return@let null, o.long("serverMs") ?: 0, o.long("seq") ?: 0)
            },
            lastEvent = p.obj("lastEvent")?.let { o ->
                LastEvent(o.str("kind") ?: return@let null, o.str("text") ?: return@let null, o.long("serverMs") ?: 0, o.long("seq") ?: 0)
            },
            result = p.obj("result")?.let(::parseResultSummary),
            serverMs = p.long("serverMs") ?: return null,
        )
    }

    private fun parseResultSummary(o: JsonObject): GameResult? = GameResult(
        outcome = o.str("outcome") ?: return null,
        stagesCleared = o.long("stagesCleared")?.toInt() ?: 0,
        remainingMs = o.long("remainingMs") ?: 0,
        mistakes = o.long("mistakes")?.toInt() ?: 0,
        hintsUsed = o.long("hintsUsed")?.toInt() ?: 0,
        score = o.long("score") ?: 0,
        rank = o.str("rank") ?: "-",
        seed = o.long("seed") ?: 0,
        difficulty = Difficulty.fromWire(o.str("difficulty")),
        durationMs = o.long("durationMs") ?: 0,
    )

    /** game.secret。role が decoder でないもの・形式不正は null。 */
    fun parseSecret(p: JsonObject): SecretMessage? {
        if (p.str("role") != HiddenProtocol.ROLE_DECODER) return null
        val puzzleId = p.str("puzzleId") ?: return SecretMessage.NoPuzzle
        val kind = PuzzleKind.fromWire(p.str("kind")) ?: return null
        val pp = p.obj("privatePayload") ?: return null
        if (pp.str("kind") != kind.wire) return null
        val payload: PuzzleSecret = when (kind) {
            PuzzleKind.WIRING -> PuzzleSecret.Wiring(
                pp.array("entries")?.map { el ->
                    val o = el as? JsonObject ?: return null
                    WiringEntry(o.str("panelId") ?: return null, o.strings("order") ?: return null)
                } ?: return null,
            )
            PuzzleKind.ROUTE -> PuzzleSecret.Route(
                size = pp.long("size")?.toInt() ?: return null,
                hazards = pp.strings("hazards") ?: return null,
                start = pp.str("start") ?: return null,
                exit = pp.str("exit") ?: return null,
                revealedPosition = pp.str("revealedPosition"),
            )
            PuzzleKind.FREQUENCY -> PuzzleSecret.Frequency(
                pp.array("entries")?.map { el ->
                    val o = el as? JsonObject ?: return null
                    FrequencyEntry(o.str("lamps") ?: return null, o.long("low")?.toInt() ?: return null, o.long("high")?.toInt() ?: return null)
                } ?: return null,
            )
        }
        val pageCount = p.long("pageCount")?.toInt() ?: return null
        val hintPage = p.long("hintPage")?.toInt() ?: return null
        if (pageCount < 1 || hintPage !in 0 until pageCount) return null
        return SecretMessage.Puzzle(
            SecretState(
                puzzleId = puzzleId,
                stage = p.long("stage")?.toInt() ?: return null,
                kind = kind,
                hintPage = hintPage,
                pageCount = pageCount,
                payload = payload,
                hints = p.strings("hints") ?: emptyList(),
            ),
        )
    }

    fun parseResult(p: JsonObject): ActionResult? {
        val code = p.str("reason")
        return ActionResult(
            commandId = p.str("commandId") ?: return null,
            accepted = p.bool("accepted") ?: return null,
            consequence = p.str("consequence"),
            reason = RejectReason.fromWire(code),
            reasonCode = code,
            reasonText = p.str("reasonText"),
            revision = p.long("revision"),
        )
    }

    /** Decoder の操作は盤面を変えないので expectedRevision を付けない（PC も確認しない）。 */
    fun actionPayload(commandId: String, puzzleId: String, action: DecoderAction, target: Any? = null): JsonObject {
        require(target == null || target is String || target is Int) { "target は文字列か整数" }
        return jsonObj("commandId" to commandId, "puzzleId" to puzzleId, "action" to action.wire, "target" to target)
    }

    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.strings(key: String): List<String>? =
        array(key)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull ?: return null }
}

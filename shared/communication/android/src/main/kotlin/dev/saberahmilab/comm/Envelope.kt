package dev.saberahmilab.comm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** プロトコル v1 のエンベロープ（docs/architecture/PROTOCOL.md）。 */
@Serializable
data class Envelope(
    val v: Int = PROTOCOL_VERSION,
    val sessionId: String,
    val seq: Long,
    val id: String,
    val type: String,
    val source: String,
    val sentAtMs: Long,
    val payload: JsonObject = JsonObject(emptyMap()),
) {
    companion object {
        const val PROTOCOL_VERSION = 1
    }
}

object MessageTypes {
    const val HELLO = "hello"
    const val HEARTBEAT = "heartbeat"
    const val SNAPSHOT = "state.snapshot"
    const val COMMAND_REQUEST = "command.request"
    const val COMMAND_RESULT = "command.result"
    const val ERROR = "error"
}

object ErrorCodes {
    const val PAIRING_REQUIRED = "PAIRING_REQUIRED"
    const val PAIRING_INVALID = "PAIRING_INVALID"
    const val PAIRING_EXPIRED = "PAIRING_EXPIRED"
    const val TOKEN_INVALID = "TOKEN_INVALID"
    const val APP_MISMATCH = "APP_MISMATCH"
    const val ROLE_DENIED = "ROLE_DENIED"
    const val SCHEMA = "SCHEMA"
    const val RATE_LIMITED = "RATE_LIMITED"

    /** これらを受けたらトークンを捨ててペアリングし直す。 */
    val requiresPairing = setOf(PAIRING_REQUIRED, PAIRING_INVALID, PAIRING_EXPIRED, TOKEN_INVALID, RATE_LIMITED)
}

/** プロトコル用の JSON 設定（未知のキーは無視、既定値は出力する）。 */
val ProtocolJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

sealed interface DecodeResult {
    data class Ok(val envelope: Envelope) : DecodeResult
    data class Invalid(val reason: String) : DecodeResult
}

object EnvelopeCodec {
    fun encode(e: Envelope): String = ProtocolJson.encodeToString(Envelope.serializer(), e)

    fun decode(text: String): DecodeResult {
        val root = try {
            ProtocolJson.parseToJsonElement(text)
        } catch (e: Exception) {
            return DecodeResult.Invalid("JSON として解釈できません: ${e.message?.take(120)}")
        }
        val obj = root as? JsonObject ?: return DecodeResult.Invalid("オブジェクトではありません")
        // 数値フィールドに文字列を許さない（TypeScript 実装と同じ厳しさにする）。
        for (k in listOf("v", "seq", "sentAtMs")) {
            val p = obj[k] as? JsonPrimitive ?: return DecodeResult.Invalid("$k がありません")
            if (p.isString || p.longOrNull == null) return DecodeResult.Invalid("$k は整数が必要です")
        }
        for (k in listOf("sessionId", "id", "type", "source")) {
            val p = obj[k] as? JsonPrimitive ?: return DecodeResult.Invalid("$k がありません")
            if (!p.isString) return DecodeResult.Invalid("$k は文字列が必要です")
        }
        if (obj["payload"] != null && obj["payload"] !is JsonObject) return DecodeResult.Invalid("payload はオブジェクトが必要です")
        val env = try {
            ProtocolJson.decodeFromJsonElement(Envelope.serializer(), obj)
        } catch (e: Exception) {
            return DecodeResult.Invalid("形式が不正です: ${e.message?.take(120)}")
        }
        if (env.v != Envelope.PROTOCOL_VERSION) return DecodeResult.Invalid("未対応のプロトコル版 ${env.v}")
        if (env.id.isBlank() || env.type.isBlank()) return DecodeResult.Invalid("id または type が空です")
        if (env.seq < 1) return DecodeResult.Invalid("seq は 1 以上が必要です")
        return DecodeResult.Ok(env)
    }
}

// payload 読み取りの小さな補助（存在しない・型違いは null）。
fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

/** 簡易ビルダー: jsonObj("a" to 1, "b" to "x") */
fun jsonObj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(
    pairs.filter { it.second != null }.associate { (k, v) -> k to toJson(v) },
)

private fun toJson(v: Any?): JsonElement = when (v) {
    null -> kotlinx.serialization.json.JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to toJson(x) })
    is Iterable<*> -> kotlinx.serialization.json.JsonArray(v.map { toJson(it) })
    else -> JsonPrimitive(v.toString())
}

@Serializable
data class HelloAccepted(
    val accepted: Boolean,
    val sessionId: String,
    val token: String,
    val role: String,
    val serverName: String = "",
    val heartbeatMs: Long = 1_000,
    val staleMs: Long = 3_000,
)

@Serializable
data class ErrorPayload(
    val code: String,
    val message: String = "",
)

@Serializable
data class CommandResultPayload(
    val commandId: String,
    val accepted: Boolean,
    val reason: String? = null,
    val appliedRevision: Long? = null,
    @SerialName("executed") val executed: Boolean? = null,
)

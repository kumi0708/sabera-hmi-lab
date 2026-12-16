package dev.saberahmilab.machinelink.domain

import dev.saberahmilab.comm.bool
import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.comm.long
import dev.saberahmilab.comm.obj
import dev.saberahmilab.comm.str
import dev.saberahmilab.core.hud.HudScene
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// Machine Link のアプリ固有メッセージ（SPEC.md 5章）。PC 側は desktop/server/protocol.ts。
// 両者の値を変えるときは必ず同時に変え、契約テスト（MachineProtocolTest）を更新する。

object MachineProtocol {
    const val APP_ID = "machinelink"
    const val ROLE_OPERATOR = "operator"

    const val T_STATE = "machine.state"
    const val T_RESULT = "machine.result"
    const val T_ARM = "machine.arm"
    const val T_COMMAND = "machine.command"
    const val T_HUD_MIRROR = "hud.mirror"

    /** 速度プリセット（仮想値 %）。 */
    val SPEED_PRESETS = listOf(0, 25, 50, 75, 100)

    /** アームの有効期限（SPEC 4章）。期限の判定は PC が行い、端末は残り時間の表示だけに使う。 */
    const val ARM_WINDOW_MS = 30_000L

    /** 既定の接続先（USB 接続して adb reverse tcp:8701 tcp:8701）。 */
    const val DEFAULT_PORT = 8701
    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

enum class EquipmentId(val wire: String, val tag: String) {
    CONVEYOR("conveyor", "CV-1"),
    TURNTABLE("turntable", "RT-2"),
    GATE("gate", "IG-3"),
    ;

    companion object {
        fun fromWire(s: String?): EquipmentId? = entries.firstOrNull { it.wire == s }
    }
}

enum class Mode {
    IDLE, ARMED, RUNNING, STOPPED, FAULT;

    companion object {
        fun fromWire(s: String?): Mode? = entries.firstOrNull { it.name == s }
    }
}

enum class FaultCode(val ja: String) {
    JAM("ジャム"),
    SENSOR_LOSS("センサー欠落"),
    COMM_LOSS("通信断"),
    PROCESS_DELAY("処理遅延"),
    WATCHDOG("ウォッチドッグ"),
    ;

    companion object {
        fun fromWire(s: String?): FaultCode? = entries.firstOrNull { it.name == s }
    }
}

/** 命令の種類。arm は別メッセージ（machine.arm）だが、端末内では同じ流れで扱う。 */
enum class Action(val wire: String, val ja: String) {
    ARM("arm", "アーム"),
    START("start", "開始"),
    STOP("stop", "停止"),
    SET_SPEED("setSpeed", "速度設定"),
    RESET("reset", "リセット"),
    ;

    companion object {
        fun fromWire(s: String?): Action? = entries.firstOrNull { it.wire == s }
    }
}

/**
 * 拒否理由。[ja] はスマホ用（PC の REJECT_REASONS と同じ文言）、[hud] はグラス 1 行に収まる短縮形。
 */
enum class RejectReason(val ja: String, val hud: String) {
    REVISION_MISMATCH("状態が更新されています。最新の状態で再操作してください", "状態が更新済み 再操作を"),
    NOT_ARMED("アームされていません", "アームされていません"),
    ARM_EXPIRED("アームの期限（30秒）が切れました", "アーム期限切れ"),
    INVALID_STATE("この状態では実行できません", "この状態では不可"),
    FAULT_ACTIVE("異常が解消されていません", "異常が未解消"),
    RUNNING_SPEED_LOCKED("運転中は速度を変更できません。停止してから設定してください", "運転中は速度変更不可"),
    OUT_OF_RANGE("値が範囲外です", "値が範囲外"),
    UNKNOWN_EQUIPMENT("設備が見つかりません", "設備が見つかりません"),
    SCHEMA("形式が不正です", "形式が不正"),
    COMM_BLACKOUT("通信断の注入中です", "通信断の注入中"),
    ;

    companion object {
        fun fromWire(s: String?): RejectReason? = entries.firstOrNull { it.name == s }
    }
}

data class EquipmentState(
    val id: EquipmentId,
    val name: String,
    val mode: Mode,
    val speedPct: Int,
    val count: Long,
    val faultCode: FaultCode?,
    /** 異常の原因が残っているか（解消されてもリセットするまで FAULT のまま）。 */
    val faultActive: Boolean,
    val revision: Long,
    /** アーム期限（PC の単調時刻）。端末の時刻と直接比べない。 */
    val armExpiresAtServerMs: Long?,
    val stopReason: String?,
)

/** 操作端末向けの状態（PC は品物の位置 items を省いて送る）。 */
data class MachineSnapshot(
    /** PC の単調時刻。端末の時刻と直接比べず、差分（残り時間）にだけ使う。 */
    val serverTimeMs: Long,
    val equipment: List<EquipmentState>,
    val operatorConnected: Boolean,
    val operatorSilenceMs: Long?,
    val watchdogMs: Long,
    val commBlackoutUntilMs: Long?,
    val processDelayMs: Long,
    val passed: Long,
    val rejected: Long,
) {
    operator fun get(id: EquipmentId): EquipmentState? = equipment.firstOrNull { it.id == id }
}

data class MachineResult(
    val commandId: String,
    val accepted: Boolean,
    val reason: RejectReason?,
    /** 端末が知らない理由コードもそのまま残す（表示はコードで行う）。 */
    val reasonCode: String?,
    val reasonText: String?,
    val appliedRevision: Long?,
    val equipmentId: EquipmentId?,
    val action: Action?,
)

/** payload と型の相互変換。形式が合わないものは null（受け取らない）。 */
object MachineCodec {

    fun parseState(p: JsonObject): MachineSnapshot? {
        val serverTime = p.long("serverTimeMs") ?: return null
        val arr = p["equipment"] as? JsonArray ?: return null
        val equipment = arr.map { el -> parseEquipment(el as? JsonObject ?: return null) ?: return null }
        // 3 設備がそろい、重複が無いこと
        if (equipment.map { it.id }.toSet() != EquipmentId.entries.toSet() || equipment.size != EquipmentId.entries.size) return null
        val inj = p.obj("injections")
        val stats = p.obj("stats")
        return MachineSnapshot(
            serverTimeMs = serverTime,
            equipment = EquipmentId.entries.map { id -> equipment.first { it.id == id } },
            operatorConnected = p.bool("operatorConnected") ?: false,
            operatorSilenceMs = p.long("operatorSilenceMs"),
            watchdogMs = p.long("watchdogMs") ?: 500,
            commBlackoutUntilMs = inj?.long("commBlackoutUntilMs"),
            processDelayMs = inj?.long("processDelayMs") ?: 0,
            passed = stats?.long("passed") ?: 0,
            rejected = stats?.long("rejected") ?: 0,
        )
    }

    private fun parseEquipment(o: JsonObject): EquipmentState? {
        val id = EquipmentId.fromWire(o.str("equipmentId")) ?: return null
        val mode = Mode.fromWire(o.str("mode")) ?: return null
        val speed = o.long("speedPct") ?: return null
        val revision = o.long("revision") ?: return null
        val faultRaw = o.str("faultCode")
        val fault = FaultCode.fromWire(faultRaw)
        if (faultRaw != null && fault == null) return null
        return EquipmentState(
            id = id,
            name = o.str("name") ?: id.tag,
            mode = mode,
            speedPct = speed.toInt(),
            count = o.long("count") ?: 0,
            faultCode = fault,
            faultActive = o.bool("faultActive") ?: false,
            revision = revision,
            armExpiresAtServerMs = o.long("armExpiresAtServerMs"),
            stopReason = o.str("stopReason"),
        )
    }

    fun parseResult(p: JsonObject): MachineResult? {
        val commandId = p.str("commandId") ?: return null
        val accepted = p.bool("accepted") ?: return null
        val code = p.str("reason")
        return MachineResult(
            commandId = commandId,
            accepted = accepted,
            reason = RejectReason.fromWire(code),
            reasonCode = code,
            reasonText = p.str("reasonText"),
            appliedRevision = p.long("appliedRevision"),
            equipmentId = EquipmentId.fromWire(p.str("equipmentId")),
            action = Action.fromWire(p.str("action")),
        )
    }

    fun armPayload(commandId: String, id: EquipmentId, expectedRevision: Long): JsonObject =
        jsonObj("commandId" to commandId, "equipmentId" to id.wire, "expectedRevision" to expectedRevision)

    /** 停止は revision を問わない（PC が常時受け付ける）ので expectedRevision を付けない。 */
    fun commandPayload(commandId: String, id: EquipmentId, action: Action, expectedRevision: Long?, speedPct: Int? = null): JsonObject {
        require(action != Action.ARM) { "arm は armPayload を使う" }
        return jsonObj(
            "commandId" to commandId, "equipmentId" to id.wire, "action" to action.wire,
            "speedPct" to speedPct, "expectedRevision" to expectedRevision,
        )
    }

    /** PC 監視画面のグラス表示ミラー（desktop の HudMirror 型）。送信内容であり、表示完了ではない。 */
    fun hudMirrorPayload(scene: HudScene, modeLabel: String, open: Boolean = true): JsonObject = jsonObj(
        "open" to open,
        "mode" to modeLabel,
        "texts" to scene.texts.values.sortedBy { it.id }.map {
            mapOf("id" to it.id, "x" to it.x, "y" to it.y, "width" to it.width, "height" to it.height, "text" to it.text)
        },
        "images" to JsonArray(emptyList()),
    )
}

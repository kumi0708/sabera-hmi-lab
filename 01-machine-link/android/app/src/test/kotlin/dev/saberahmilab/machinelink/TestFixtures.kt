package dev.saberahmilab.machinelink

import dev.saberahmilab.comm.jsonObj
import dev.saberahmilab.machinelink.domain.EquipmentId
import dev.saberahmilab.machinelink.domain.MachineCodec
import dev.saberahmilab.machinelink.domain.MachineSnapshot
import dev.saberahmilab.machinelink.domain.Mode
import kotlinx.serialization.json.JsonObject
import java.io.File

/** PC サーバー（cell.ts の snapshot から items を除いたもの）と同じ形の payload を作る。 */
object Fixtures {
    data class Eq(
        val mode: Mode = Mode.IDLE,
        val speed: Int = 50,
        val count: Long = 0,
        val fault: String? = null,
        val faultActive: Boolean = false,
        val revision: Long = 1,
        val armExpires: Long? = null,
        val stopReason: String? = null,
    )

    private val names = mapOf(
        EquipmentId.CONVEYOR to "CV-1 搬送コンベア",
        EquipmentId.TURNTABLE to "RT-2 回転台",
        EquipmentId.GATE to "IG-3 検査ゲート",
    )

    fun statePayload(serverTimeMs: Long = 10_000, eqs: Map<EquipmentId, Eq> = emptyMap()): JsonObject = jsonObj(
        "serverTimeMs" to serverTimeMs,
        "equipment" to EquipmentId.entries.map { id ->
            val e = eqs[id] ?: Eq()
            mapOf(
                "equipmentId" to id.wire, "name" to names.getValue(id), "mode" to e.mode.name, "speedPct" to e.speed,
                "count" to e.count, "faultCode" to e.fault, "faultActive" to e.faultActive, "revision" to e.revision,
                "armExpiresAtServerMs" to e.armExpires, "stopReason" to e.stopReason,
            ).filterValues { it != null }
        },
        "operatorConnected" to true,
        "operatorSilenceMs" to 12,
        "watchdogMs" to 500,
        "injections" to mapOf("commBlackoutUntilMs" to null, "processDelayMs" to 0),
        "stats" to mapOf("passed" to 3, "rejected" to 1),
    )

    fun snapshot(serverTimeMs: Long = 10_000, eqs: Map<EquipmentId, Eq> = emptyMap()): MachineSnapshot =
        MachineCodec.parseState(statePayload(serverTimeMs, eqs))!!

    /** desktop/server/protocol.ts を探す（Android の単体テストはモジュール直下、検証用 JVM プロジェクトは環境変数）。 */
    fun protocolTs(): File? {
        System.getenv("ML_REPO_ROOT")?.let { root -> File(root, "01-machine-link/desktop/server/protocol.ts").takeIf { it.isFile }?.let { return it } }
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            listOf("desktop/server/protocol.ts", "01-machine-link/desktop/server/protocol.ts")
                .map { File(dir, it) }.firstOrNull { it.isFile }?.let { return it }
            dir = dir.parentFile
        }
        return null
    }
}

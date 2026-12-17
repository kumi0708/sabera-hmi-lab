package dev.saberahmilab.machinelink

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.saberahmilab.comm.*
import java.util.UUID
import kotlinx.serialization.json.*

class MainActivity : ComponentActivity() {
    private val bridge by lazy {
        BridgeClient(BridgeConfig("ws://127.0.0.1:8701/bridge", "machinelink", "operator", "Machine Link SIM"),
            MemoryTokenStore(), lifecycleScope, SystemClock::elapsedRealtime, OkHttpWsFactory())
    }

    override fun onPause() {
        bridge.stop()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by bridge.state.collectAsState()
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("MACHINE LINK  /  SIM", style = MaterialTheme.typography.headlineSmall)
                        val ready = state as? BridgeState.Ready
                        if (ready == null) {
                            var code by remember { mutableStateOf("") }
                            Text("仮想設備専用  •  USB / adb reverse 8701")
                            Text(when (state) {
                                is BridgeState.NeedsPairing -> "PCの新しいコードを入力してください"
                                is BridgeState.Connecting -> "接続中…"
                                else -> "未接続"
                            })
                            OutlinedTextField(code, { code = it }, singleLine = true, label = { Text("ペアリングコード") })
                            Button({ if (code.isNotBlank()) bridge.forgetPairing()
                                bridge.start(code) }) { Text("接続（空欄で再接続）") }
                        } else key(ready.sessionId) { Controls(bridge, ready) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(bridge: BridgeClient, session: BridgeState.Ready) {
    var devices by remember { mutableStateOf(listOf<JsonObject>()) }
    var index by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("READY") }
    var pending by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        bridge.messages.collect { e ->
            if (e.sessionId != session.sessionId) return@collect
            val p = e.payload
            when (e.type) {
                "machine.state" -> devices = (p["equipment"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
                "machine.result" -> if (p["commandId"]?.jsonPrimitive?.content == pending) {
                    pending = null
                    result = if (p["accepted"]?.jsonPrimitive?.booleanOrNull == true) "ACK" else "拒否 " + p["reason"]
                }
            }
        }
    }
    TextButton({ bridge.stop() }) { Text("切断") }
    val device = devices.getOrNull(index) ?: return
    fun field(name: String) = device[name]?.jsonPrimitive?.contentOrNull.orEmpty()
    val id = field("equipmentId")
    val mode = field("mode")
    val revision = field("revision").toIntOrNull() ?: return
    fun command(action: String, speed: Int? = null) {
        if (bridge.state.value != session) return
        val request = UUID.randomUUID().toString()
        val sent = bridge.send(if (action == "arm") "machine.arm" else "machine.command", buildJsonObject {
            put("equipmentId", id)
            put("expectedRevision", revision)
            put("commandId", request)
            if (action != "arm") put("action", action)
            speed?.let { put("speedPct", it) }
        })
        pending = if (sent is SendResult.Sent) request else null
        result = if (pending == null) "送信失敗" else "PENDING"
    }
    val status = "$mode " + field("faultCode")
    val metrics = field("speedPct") + "%   /   " + field("count") + " pcs"
    val lines = listOf("MACHINE LINK   SIM", id, status, metrics, result, "TAP > NEXT   /   STOP")
    LaunchedEffect(lines) {
        bridge.send("hud.mirror", buildJsonObject {
            put("open", true)
            put("mode", "SIM")
            putJsonArray("texts") {
                lines.forEachIndexed { i, line -> addJsonObject {
                    put("id", i + 1)
                    put("x", 16)
                    put("y", 16 + i * 57)
                    put("width", 544)
                    put("height", 40)
                    put("text", line)
                } }
            }
        })
    }
    OutlinedButton({ index = (index + 1) % devices.size; result = "READY" }, enabled = pending == null) {
        Text("$id    → 次の設備")
    }
    Text(status, style = MaterialTheme.typography.headlineMedium)
    Text(metrics)
    Text(result)
    Button({ command("stop") }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
        Text("停止  STOP")
    }
    if (pending != null) return
    when (mode) {
        "IDLE", "STOPPED" -> {
            Text("速度プリセット (%)")
            Row(Modifier.fillMaxWidth()) {
                listOf(0, 25, 50, 75, 100).forEach { speed ->
                    TextButton({ command("setSpeed", speed) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("$speed") }
                }
            }
            Button({ command("arm") }) { Text("アーム") }
        }
        "ARMED" -> Button({ command("start") }) { Text("$id の開始を確認") }
        "FAULT" -> Button({ command("reset") }, enabled = field("faultActive") == "false") { Text("原因解消後にリセット") }
    }
}

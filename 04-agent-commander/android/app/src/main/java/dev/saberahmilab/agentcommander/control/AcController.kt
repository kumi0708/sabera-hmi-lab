package dev.saberahmilab.agentcommander.control

import dev.saberahmilab.agentcommander.domain.AcEngine
import dev.saberahmilab.agentcommander.domain.AcProtocol
import dev.saberahmilab.agentcommander.domain.ReviewRequest
import dev.saberahmilab.agentcommander.domain.RiskClass
import dev.saberahmilab.agentcommander.domain.WorkflowPhase
import dev.saberahmilab.agentcommander.domain.buildAcHud
import dev.saberahmilab.comm.BridgeClient
import dev.saberahmilab.comm.BridgeState
import dev.saberahmilab.core.glass.GestureKind
import dev.saberahmilab.core.glass.GlassTransport
import dev.saberahmilab.core.hud.HudScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

class AcController(
    private val engine: AcEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val bridgeFactory: ((port: Int) -> BridgeClient)? = null,
) {
    private var bridge: BridgeClient? = null
    private var scheduler: HudScheduler? = null
    private val _bridgeState = MutableStateFlow<BridgeState>(BridgeState.Idle)
    val bridgeState: StateFlow<BridgeState> = _bridgeState.asStateFlow()
    val log = mutableListOf<String>()

    fun connectBridge(port: Int = AcProtocol.DEFAULT_PORT, pairingCode: String? = null) {
        if (port !in 1..65535) return
        val factory = bridgeFactory ?: return
        bridge?.stop()
        val b = factory(port)
        bridge = b
        scope.launch {
            b.state.collect { state ->
                _bridgeState.value = state
                when (state) {
                    is BridgeState.Idle -> {}
                    is BridgeState.Connecting -> log.add("接続中...")
                    is BridgeState.Authenticating -> log.add("認証中...")
                    is BridgeState.NeedsPairing -> log.add("ペアリング待ち")
                    is BridgeState.Ready -> {
                        log.add("ブリッジ接続完了")
                        pushHud()
                    }
                    is BridgeState.Stale -> log.add("接続が古くなりました")
                    is BridgeState.Reconnecting -> log.add("再接続中...")
                }
            }
        }
        scope.launch {
            b.messages.collect { msg ->
                when (msg.type) {
                    AcProtocol.T_AGENT_EVENT -> handleAgentEvent(msg.payload)
                    AcProtocol.T_REVIEW_REQUEST -> handleReviewRequest(msg.payload)
                }
            }
        }
        b.start(pairingCode)
    }

    fun disconnectBridge() {
        bridge?.stop()
        bridge = null
        _bridgeState.value = BridgeState.Idle
    }

    fun connectGlass(transport: GlassTransport) {
        val sched = HudScheduler(transport, scope, clock)
        scheduler = sched
        sched.start()
        scope.launch {
            transport.gestures.collect { gesture ->
                when (gesture.kind) {
                    GestureKind.TAP -> pushHud()
                    GestureKind.DOUBLE_TAP -> acknowledgeFirst()
                    GestureKind.HOLD -> {}
                }
            }
        }
    }

    private fun handleAgentEvent(payload: JsonObject) {
        val eventId = payload["eventId"]?.jsonPrimitive?.content ?: return
        val sessionId = payload["sessionId"]?.jsonPrimitive?.content ?: return
        val name = payload["name"]?.jsonPrimitive?.content ?: sessionId
        val phaseStr = payload["phase"]?.jsonPrimitive?.content ?: "WAITING"
        val phase = WorkflowPhase.entries.firstOrNull { it.name == phaseStr } ?: WorkflowPhase.WAITING
        val ts = payload["timestampMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: System.currentTimeMillis()
        val passed = payload["testsPassed"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val failed = payload["testsFailed"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val summary = payload["summary"]?.jsonPrimitive?.content ?: ""
        engine.applyEvent(eventId, sessionId, name, phase, ts, passed, failed, summary)
        engine.pruneExpired(System.currentTimeMillis())
        pushHud()
    }

    private fun handleReviewRequest(payload: JsonObject) {
        val requestId = payload["requestId"]?.jsonPrimitive?.content ?: return
        val sessionId = payload["sessionId"]?.jsonPrimitive?.content ?: ""
        val riskStr = payload["riskClass"]?.jsonPrimitive?.content ?: "LOW"
        val risk = RiskClass.entries.firstOrNull { it.name == riskStr } ?: RiskClass.LOW
        val summary = payload["summary"]?.jsonPrimitive?.content ?: ""
        val files = payload["changedFiles"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val expires = payload["expiresAtMs"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: (System.currentTimeMillis() + 3_600_000)
        engine.addReviewRequest(ReviewRequest(requestId, sessionId, risk, summary, files, expires))
        pushHud()
    }

    fun acknowledgeFirst(requestId: String) {
        val acked = engine.acknowledgeReview(requestId, System.currentTimeMillis())
        if (acked) {
            bridge?.send(AcProtocol.T_REVIEW_NOTE, engine.reviewNotePayload(requestId, "acknowledged"))
            log.add("レビュー確認: $requestId")
        }
        pushHud()
    }

    private fun acknowledgeFirst() {
        val review = engine.reviews.firstOrNull() ?: return
        val acked = engine.acknowledgeReview(review.requestId, System.currentTimeMillis())
        if (acked) {
            bridge?.send(AcProtocol.T_REVIEW_NOTE, engine.reviewNotePayload(review.requestId, "acknowledged"))
            log.add("レビュー確認: ${review.requestId}")
        }
        pushHud()
    }

    private fun pushHud() {
        val scene = buildAcHud(engine.sessions, engine.pendingReviewCount)
        scheduler?.submit(scene)
    }

    fun shutdown() {
        disconnectBridge()
        scheduler?.shutdown()
    }
}

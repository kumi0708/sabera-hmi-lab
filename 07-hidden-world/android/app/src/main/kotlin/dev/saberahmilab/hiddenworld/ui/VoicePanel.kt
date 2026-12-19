package dev.saberahmilab.hiddenworld.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.saberahmilab.design.LocalPalette
import dev.saberahmilab.hiddenworld.HiddenWorldViewModel
import dev.saberahmilab.hiddenworld.domain.LocalMission.Stage
import dev.saberahmilab.hiddenworld.domain.VoiceCommands
import dev.saberahmilab.hiddenworld.domain.VoiceCommands.Control
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 1発話ごとにリスナーを分離。終了した認識から遅れて届く結果は無視する。 */
private class Utterance(
    context: Context,
    private val preview: (String) -> Unit,
    private val finish: (String?, Int?, Boolean) -> Unit,
) : RecognitionListener {
    private val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    private var done = false

    @androidx.annotation.RequiresApi(33)
    fun start(audio: GlassAudioPipe) {
        engine.setRecognitionListener(this)
        engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            audio.setup(this)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        })
    }

    fun close() {
        done = true
        engine.destroy()
    }

    private fun first(data: Bundle?) = data?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
    override fun onReadyForSpeech(params: Bundle?) { if (!done) preview("") }
    override fun onPartialResults(data: Bundle?) { if (!done) first(data)?.let(preview) }
    override fun onResults(data: Bundle?) = complete(first(data), null)
    override fun onError(error: Int) = complete(null, error)
    fun acceptInterim(text: String) = complete(text, null, true)
    private fun complete(text: String?, error: Int?, interim: Boolean = false) {
        if (done) return
        done = true
        finish(text, error, interim)
    }
    override fun onBeginningOfSpeech() {}
    override fun onEndOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}
}

@Composable
internal fun VoicePanel(vm: HiddenWorldViewModel, game: HiddenWorldViewModel.LocalState) {
    val panel = game.panel ?: return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val p = LocalPalette.current
    var enabled by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var pending by remember(panel, game.paused, enabled) { mutableStateOf<VoiceCommands.Pending?>(null) }
    var partial by remember(panel, game.paused, enabled) { mutableStateOf("") }
    var lastHeard by remember(enabled) { mutableStateOf("") }
    var verdict by remember(enabled) { mutableStateOf("") }
    var round by remember { mutableIntStateOf(0) }
    var busy by remember { mutableIntStateOf(0) }
    var receiving by remember(enabled) { mutableStateOf(false) }
    var reading by remember(enabled) { mutableStateOf(false) }
    val route = remember { mutableStateOf<GlassAudioPipe?>(null) }
    LaunchedEffect(enabled) { if (!enabled) vm.pauseLocal() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        enabled = allowed
        notice = if (allowed) "" else "端末設定でマイクを許可してください"
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) enabled = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(pending) {
        if (pending != null) {
            delay(12_000)
            pending = null
            notice = "候補が失効しました"
        }
    }
    if (enabled) {
        LaunchedEffect(Unit) {
            var lastFrame = SystemClock.elapsedRealtime()
            val watchdog = launch {
                while (true) {
                    delay(250)
                    if (SystemClock.elapsedRealtime() - lastFrame > 4000) {
                        notice = "SABERAの音声が届きません。接続を確認してください"
                        enabled = false
                        break
                    }
                }
            }
            try {
                checkNotNull(vm.sdk).microphonePcm().collect { pcm ->
                    if (!enabled || pcm.isEmpty() || pcm.size % 2 != 0) return@collect
                    lastFrame = SystemClock.elapsedRealtime()
                    receiving = true
                    route.value?.offer(pcm)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                enabled = false
                notice = "SABERAマイクの転送を停止しました。再接続してください"
            } finally {
                watchdog.cancel()
            }
        }
    }
    if (enabled && receiving && Build.VERSION.SDK_INT >= 33) {
        LaunchedEffect(round, panel, game.paused) {
            reading = false
            partial = ""
            val interim = VoiceCommands.Interim(panel, game.size, game.paused)
            delay(if (busy > 0) 1200L else 350L)
            var session: Utterance? = null
            var pipe: GlassAudioPipe? = null
            try {
                val audio = GlassAudioPipe()
                pipe = audio
                session = Utterance(context, { raw ->
                    // 表示だけに使用し、認識文をログや永続ストレージに送らない。
                    interim.update(raw, SystemClock.elapsedRealtime())
                    partial = raw.takeLast(48)
                }) { raw, error, fromInterim ->
                    val current = vm.local.value
                    if (!enabled || current?.panel != panel || current.paused != game.paused ||
                        !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@Utterance
                    val heard = raw?.takeIf { it.isNotBlank() } ?: interim.text
                    if (heard.isNotBlank()) {
                        val label = when {
                            fromInterim -> "途中から採用"
                            raw.isNullOrBlank() -> "未確定"
                            else -> "確定"
                        }
                        lastHeard = "$label「${heard.takeLast(48)}」"
                        verdict = "確定できませんでした。短く言い直してください"
                    }
                    partial = ""
                    round++
                    busy = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) busy + 1 else 0
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> return@Utterance
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (busy < 3) return@Utterance
                        null -> Unit
                        else -> {
                            enabled = false
                            notice = when (error) {
                                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "端末の日本語音声認識データを確認してください"
                                else -> "認識停止（$error）。マイクをオンにして再試行"
                            }
                            return@Utterance
                        }
                    }
                    if (busy >= 3) {
                        enabled = false
                        notice = "音声認識が使用中です"
                        return@Utterance
                    }
                    if (!runCatching { audio.checkReader() }.getOrDefault(false)) {
                        enabled = false
                        notice = "認識サービスがSABERA音声を読み取れません"
                        return@Utterance
                    }
                    val now = SystemClock.elapsedRealtime()
                    when (val command = VoiceCommands.parse(raw.orEmpty(), panel, game.size, game.paused)) {
                        Control.PAUSE -> { notice = ""; vm.pauseLocal(); verdict = "一時停止しました" }
                        Control.RESUME -> {
                            notice = ""
                            vm.resumeLocal()
                            verdict = if (vm.local.value?.paused == false) "再開しました" else "再開できません。グラスの接続を確認してください"
                        }
                        Control.CANCEL -> { pending = null; notice = ""; verdict = "取り消しました" }
                        Control.CONFIRM -> {
                            val value = pending?.confirm(panel, now)
                            pending = null
                            notice = ""
                            verdict = if (value == null) "候補がありません。先に回答を発話してください" else "回答を送信しました"
                            if (value != null) vm.updateLocal(value, source = dev.saberahmilab.hiddenworld.domain.LocalMission.Course.VOICE)
                        }
                        is VoiceCommands.Choice -> {
                            pending = VoiceCommands.Pending(command, panel, now)
                            verdict = "候補を受け付けました"
                            notice = ""
                        }
                        null -> {
                            pending = null
                            notice = ""
                            verdict = if (game.paused) "開始語と一致しません。「スタート」と話してください"
                                else "この場面で使えない言葉です"
                        }
                    }
                }
                session.start(audio)
                route.value = audio
                repeat(80) {
                    delay(250)
                    reading = audio.checkReader()
                    if (reading) interim.stable(SystemClock.elapsedRealtime())?.let { session.acceptInterim(it) }
                }
                if (interim.text.isNotBlank()) {
                    lastHeard = "未確定「${interim.text.takeLast(48)}」"
                    verdict = "時間切れ。短く言い直してください"
                }
                round++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                enabled = false
                notice = "SABERA音声を認識サービスに渡せません。外部入力の対応を確認してください"
            } finally {
                if (route.value === pipe) route.value = null
                try { session?.close() } finally { pipe?.close() }
            }
        }
    }
    val example = when {
        game.paused -> "「再開」または「スタート」"
        panel.stage == Stage.WIRE -> "例「端子3」"
        panel.stage == Stage.GRID -> "「左」または「上」"
        else -> "例「コード523」"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(when {
                !enabled -> "SABERAマイク  ·  オフ"
                !receiving -> "SABERA音声を待機中"
                !reading -> "SABERA受信中  ·  認識準備中"
                else -> "SABERAマイク  ·  聞き取り中"
            }, color = p.accent)
            val guide = if (game.paused) example else "$example →「決定」  /  「停止」"
            Text(pending?.let { "${it.choice.label}  →「決定」か「取消」" }
                ?: notice.ifEmpty { if (enabled) guide else "マイクをオンにして「再開」" },
                style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
        Switch(enabled, { on ->
            notice = ""
            busy = 0
            when {
                !on -> enabled = false
                Build.VERSION.SDK_INT < 33 -> notice = "SABERA音声入力にはAndroid 13以上が必要です"
                !SpeechRecognizer.isOnDeviceRecognitionAvailable(context) -> notice = "端末内の音声認識に非対応です"
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> enabled = true
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        })
    }
    if (enabled) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(if (partial.isBlank()) "途中  ·  発話待ち" else "途中「$partial」",
                color = p.text, maxLines = 2)
            if (lastHeard.isNotBlank()) {
                Text(lastHeard, color = p.accent, maxLines = 2)
                Text(verdict, style = MaterialTheme.typography.bodySmall, color = p.textDim)
            }
        }
    }
}

package dev.saberahmilab.hiddenworld.ui

import android.content.Intent
import android.media.AudioFormat
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import dev.saberahmilab.hiddenworld.domain.GlassAudioGate
import java.io.Closeable

/** 発話ごとに作り直し、過去の音声を次の認識に混ぜない。 */
internal class GlassAudioPipe : Closeable {
    private val ends = ParcelFileDescriptor.createPipe()
    private val source = ParcelFileDescriptor.AutoCloseInputStream(ends[0])
    private val sink = ends[1]
    private val gate = GlassAudioGate(SystemClock.elapsedRealtime())

    @RequiresApi(33)
    fun setup(intent: Intent) {
        // 認識サービスが入力を読まなくてもUIやBLE受信をブロックしない。
        val fd = sink.fileDescriptor
        val flags = Os.fcntlInt(fd, OsConstants.F_GETFL, 0)
        Os.fcntlInt(fd, OsConstants.F_SETFL, flags or OsConstants.O_NONBLOCK)
        intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, ends[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
    }

    fun offer(pcm: ByteArray) {
        if (pcm.isEmpty() || pcm.size % 2 != 0) return
        try {
            gate.written(Os.write(sink.fileDescriptor, pcm, 0, pcm.size))
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.EAGAIN) throw e
        }
    }

    fun checkReader(): Boolean {
        val now = SystemClock.elapsedRealtime()
        gate.observe(source.available(), now)
        check(!gate.stalled(now))
        return gate.accepts(now)
    }

    override fun close() {
        try { sink.close() } finally { source.close() }
    }
}

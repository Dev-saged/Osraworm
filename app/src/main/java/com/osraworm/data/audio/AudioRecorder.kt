package com.osraworm.data.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Captures 16kHz mono PCM from the microphone as a cold Flow of chunks.
 *
 * The flow is owned by [com.osraworm.service.VoiceService]: collecting it
 * opens the mic, cancelling closes it. Chunk size (~100ms) balances wake-word
 * latency against CPU wake-ups.
 *
 * A simple RMS energy gate is exposed so the pipeline can drop silence
 * before it reaches STT, saving battery on long listening sessions.
 */
class AudioRecorder {

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val CHUNK_MS = 100L
    }

    @SuppressLint("MissingPermission") // VoiceService verifies RECORD_AUDIO first
    fun stream(): Flow<ShortArray> = callbackFlow {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE, CHANNEL, ENCODING,
            minBuf * 4,
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            close(IllegalStateException("AudioRecord failed to initialize"))
            return@callbackFlow
        }
        record.startRecording()

        val chunkSamples = (SAMPLE_RATE * CHUNK_MS / 1000).toInt()
        val buffer = ShortArray(chunkSamples)

        val flowContext = kotlinx.coroutines.coroutineContext
        val reader = Thread {
            while (flowContext.isActive) {
                val read = record.read(buffer, 0, chunkSamples)
                if (read > 0) trySend(buffer.copyOf(read))
            }
        }.apply { priority = Thread.NORM_PRIORITY + 1; start() }

        awaitClose {
            reader.interrupt()
            runCatching { record.stop() }
            record.release()
        }
    }

    /** Root-mean-square loudness of a chunk, 0..32767. Used as a poor-man's VAD. */
    fun rms(pcm: ShortArray): Double =
        if (pcm.isEmpty()) 0.0
        else kotlin.math.sqrt(pcm.sumOf { it.toDouble() * it } / pcm.size)
}

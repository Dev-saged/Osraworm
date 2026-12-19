package com.osraworm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.osraworm.OsraWormApp
import com.osraworm.R
import com.osraworm.data.audio.AudioRecorder
import com.osraworm.domain.model.PipelineState
import com.osraworm.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the mic open while the app is minimized.
 *
 * Idle: audio feeds the wake-word engine only (cheap, grammar-restricted).
 * After "Hey Osra": the same stream switches to the full STT recognizer,
 * silence ends the utterance, and the orchestrator takes over. The mic
 * releases during LLM inference and TTS so other apps can use it.
 */
class VoiceService : Service() {

    private val scope = CoroutineScope(SupervisorJob())
    private val app by lazy { application as OsraWormApp }
    private val recorder = AudioRecorder()

    companion object {
        const val CHANNEL_ID = "osra_voice"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.osraworm.STOP"

        fun start(context: android.content.Context) {
            ContextCompat.startForegroundService(context, Intent(context, VoiceService::class.java))
        }

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, VoiceService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat()
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            // The UI asks for the permission; without it there is nothing to do here.
            stopSelf()
            return
        }
        listenLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        app.orchestrator.tts.shutdown()
        app.voskStt.close()
        super.onDestroy()
    }

    /**
     * The continuous loop: wake word -> record until silence -> STT ->
     * orchestrator. Runs for the lifetime of the service.
     */
    private fun listenLoop() = scope.launch {
        val orchestrator = app.orchestrator

        recorder.stream().collectLatest { chunk ->
            when (orchestrator.state.value) {
                PipelineState.IDLE, PipelineState.ERROR -> {
                    val wake = app.wakeWord
                    if (wake != null && wake.accept(chunk)) {
                        wake.reset()
                        captureUtterance(orchestrator)
                    }
                }
                else -> Unit // busy: speaking, thinking, executing; drop audio
            }
        }
    }

    /** Records until ~800ms of silence, then hands the utterance to the pipeline. */
    private fun captureUtterance(orchestrator: com.osraworm.domain.AgentOrchestrator) = scope.launch {
        orchestrator.markListening()
        val stt = app.voskStt
        stt.reset()

        val silenceThreshold = 700.0        // RMS below this counts as silence
        val silenceChunksToEnd = 8          // ~800ms at 100ms chunks
        var silentChunks = 0

        recorder.stream().collectLatest { chunk ->
            val result = stt.accept(chunk)
            if (result != null && result.text.isNotBlank()) {
                stt.reset()
                orchestrator.handleUtterance(result.text)
                return@collectLatest
            }
            silentChunks = if (recorder.rms(chunk) < silenceThreshold) silentChunks + 1 else 0
            if (silentChunks >= silenceChunksToEnd) {
                stt.finishUtterance()?.let { final ->
                    if (final.text.isNotBlank()) orchestrator.handleUtterance(final.text)
                }
                return@collectLatest
            }
        }
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, VoiceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.notif_listening))
            .setContentText("Say \"Hey Osra\"")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel_voice),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

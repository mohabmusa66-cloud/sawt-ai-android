package com.sawtai.agent.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sawtai.agent.MainActivity
import com.sawtai.agent.R

/**
 * Foreground service that listens in the background for the wake word "يا ليلي" / "ليلي".
 *
 * NOTE on real-world Android limitations:
 * - Uses Android's built-in SpeechRecognizer loop with safe backoff and automatic pause during
 *   active commands / TTS so Layla never hears herself or fights for the microphone.
 * - For ultra-low-battery true offline wake-word in a commercial release, plug openWakeWord,
 *   Sherpa-ONNX KWS, or Porcupine in place of the SpeechRecognizer loop.
 */
class LaylaWakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var running = false
    private var errorStreak = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LaylaAI::WakeServiceLock").apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        if (!running) {
            running = true
            isRunning = true
            runCatching { wakeLock?.acquire(10 * 60 * 1000L) }
            scheduleListen(delayMs = 300L)
        }
        return START_STICKY
    }

    private fun scheduleListen(delayMs: Long) {
        if (!running) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (!running) return@postDelayed
            val am = getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            val inCall = am != null && am.mode in setOf(
                android.media.AudioManager.MODE_IN_CALL,
                android.media.AudioManager.MODE_IN_COMMUNICATION,
                android.media.AudioManager.MODE_RINGTONE
            )
            if (pausedForActiveSession || inCall) {
                scheduleListen(delayMs = 900L)
                return@postDelayed
            }
            startListeningCycle()
        }, delayMs)
    }

    private fun startListeningCycle() {
        destroyRecognizer()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            scheduleListen(delayMs = 5000L)
            return
        }
        runCatching {
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    val candidates = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    for (c in candidates) {
                        val match = LaylaWakeWords.match(c)
                        if (match.matched && match.commandAfterWake.length >= 4) {
                            errorStreak = 0
                            destroyRecognizer()
                            launchLayla(match.commandAfterWake)
                            scheduleListen(delayMs = 4500L)
                            return
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    errorStreak = 0
                    val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    var triggered = false
                    for (c in candidates) {
                        val match = LaylaWakeWords.match(c)
                        if (match.matched) {
                            triggered = true
                            destroyRecognizer()
                            launchLayla(match.commandAfterWake)
                            break
                        }
                    }
                    scheduleListen(delayMs = if (triggered) 4500L else 450L)
                }

                override fun onError(error: Int) {
                    errorStreak = (errorStreak + 1).coerceAtMost(6)
                    val delay = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 400L
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1500L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            stopSelfCleanly()
                            return
                        }
                        else -> (800L * errorStreak).coerceAtMost(6000L)
                    }
                    destroyRecognizer()
                    scheduleListen(delayMs = delay)
                }
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            sr.startListening(intent)
        }.onFailure {
            scheduleListen(delayMs = 3000L)
        }
    }

    private fun launchLayla(oneShotCommand: String) {
        if (oneShotCommand.isNotBlank() && LaylaFloatingAvatarService.executeInPlaceIfRunning(oneShotCommand)) {
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (oneShotCommand.isNotBlank()) {
                putExtra(EXTRA_WAKE_COMMAND, oneShotCommand)
            } else {
                putExtra(SawtVoiceSessionService.EXTRA_START_LISTENING, true)
            }
        }
        runCatching { startActivity(intent) }
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun stopSelfCleanly() {
        running = false
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار دائم لخدمة الاستماع لكلمة «يا ليلي» في الخلفية"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LaylaWakeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.wake_notif_title))
            .setContentText(getString(R.string.wake_notif_text))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.wake_notif_stop), stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "layla_wake_channel"
        const val NOTIFICATION_ID = 2001
        const val ACTION_STOP = "com.sawtai.agent.STOP_WAKE_SERVICE"
        const val EXTRA_WAKE_COMMAND = "com.sawtai.agent.WAKE_COMMAND"

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var pausedForActiveSession: Boolean = false

        fun start(context: Context) {
            val intent = Intent(context, LaylaWakeService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LaylaWakeService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}

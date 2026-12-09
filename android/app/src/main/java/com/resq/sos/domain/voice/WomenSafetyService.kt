package com.resq.sos.domain.voice

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.resq.sos.R
import com.resq.sos.container
import com.resq.sos.core.Channels
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertKind
import com.resq.sos.data.AlertSource
import com.resq.sos.ui.MainActivity
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Women safety module.
 *
 * Arms a foreground microphone service that continuously transcribes speech and
 * watches for a distress keyword ("help me", "bachao", "बचाओ", …). On a hit it
 * sends the alert with live location, then records a 12 second audio clip as
 * evidence and uploads it with the alert.
 *
 * Shaking the phone five times does the same thing silently, which matters when
 * speaking out loud is dangerous.
 */
class WomenSafetyService : Service(), RecognitionListener, SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val matcher = KeywordMatcher()

    private lateinit var prefs: Prefs
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var dispatching = false
    private var lastTriggerAt = 0L

    private var sensorManager: SensorManager? = null
    private var shakePeaks = 0
    private var lastPeakAt = 0L
    private var windowStart = 0L

    private var recorder: MediaRecorder? = null

    private val restartRunnable = Runnable {
        if (!dispatching && hasMic()) startListening()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (!hasMic()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_SIMULATE) {
            startForegroundSafely("Demo: simulated keyword")
            isArmed.value = true
            trigger(null, "Simulated keyword from settings", AlertSource.VOICE)
            return START_STICKY
        }

        startForegroundSafely("Listening for your safety keyword")
        isArmed.value = true
        startListening()
        startShakeDetection()
        return START_STICKY
    }

    /* ── speech recognition ────────────────────────────────── */

    private fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun createRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return null
        return runCatching {
            SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
        }.getOrNull()
    }

    private fun startListening() {
        if (dispatching || listening || !hasMic()) return
        val engine = recognizer ?: createRecognizer()?.also { recognizer = it } ?: run {
            notifyState("Speech recogniser unavailable — use the SOS button")
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.voiceLanguage)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, prefs.voiceOfflineOnly)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
        }

        listening = true
        runCatching { engine.startListening(intent) }.onFailure {
            listening = false
            scheduleRestart(1_500)
        }
    }

    private fun stopListening() {
        listening = false
        runCatching { recognizer?.stopListening() }
    }

    private fun releaseRecognizer() {
        listening = false
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    private fun scheduleRestart(delayMs: Long) {
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    /* RecognitionListener */

    override fun onReadyForSpeech(params: Bundle?) = Unit

    override fun onBeginningOfSpeech() = Unit

    override fun onRmsChanged(rmsdB: Float) = Unit

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
        listening = false
    }

    override fun onError(error: Int) {
        listening = false
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleRestart(250)

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                releaseRecognizer()
                scheduleRestart(1_200)
            }

            SpeechRecognizer.ERROR_CLIENT -> scheduleRestart(500)

            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            SpeechRecognizer.ERROR_AUDIO -> {
                notifyState("Microphone unavailable — women safety paused")
                stopSelf()
            }

            else -> scheduleRestart(1_000)
        }
    }

    override fun onResults(results: Bundle?) {
        listening = false
        inspect(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
        if (!dispatching) scheduleRestart(200)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        // partial results fire ~1 s earlier than final results — that second matters
        inspect(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private fun inspect(candidates: List<String>?) {
        if (dispatching || candidates.isNullOrEmpty()) return
        for (text in candidates) {
            val hit = matcher.match(text) ?: continue
            trigger(hit, text, AlertSource.VOICE)
            return
        }
    }

    /* ── trigger + dispatch ────────────────────────────────── */

    private fun trigger(hit: KeywordMatcher.Hit?, transcript: String, source: AlertSource) {
        val now = System.currentTimeMillis()
        if (dispatching || now - lastTriggerAt < COOLDOWN_MS) return
        lastTriggerAt = now
        dispatching = true

        handler.removeCallbacks(restartRunnable)
        stopListening()
        releaseRecognizer()
        notifyState("Keyword detected — sending alert")
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService<android.os.VibratorManager>()?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService<android.os.Vibrator>()
            }
            vibrator?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 300, 120, 300), -1))
        }

        scope.launch {
            val outcome = container.dispatcher.dispatch(
                kind = AlertKind.WOMEN_SAFETY,
                source = source,
                note = hit?.let { "Keyword \"${it.phrase}\" heard: \"${transcript.take(90)}\"" }
                    ?: "Shake gesture on a women-safety armed device",
            )
            notifyState(
                when {
                    outcome.delivered -> "Alert sent · live location sharing on"
                    outcome.queued -> "No data — SMS sent to guardians, alert queued"
                    else -> "Alert failed — call 112"
                },
            )
            captureEvidence(outcome.alert?.id)
            dispatching = false
            // arming is the source of truth: a simulated run that was never armed stops here
            if (prefs.womenArmed) startListening() else stopSelf()
        }
    }

    /** Records a short clip after the alert is sent so it cannot delay the SOS. */
    private suspend fun captureEvidence(alertId: String?) {
        if (alertId == null) return
        val file = startRecording() ?: return
        delay(EVIDENCE_MS)
        stopRecording()

        val bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull() }
        if (bytes != null && bytes.isNotEmpty()) {
            container.dispatcher.attachEvidence(alertId, bytes)
        }
        runCatching { file.delete() }
    }

    private fun startRecording(): File? {
        val directory = File(cacheDir, "evidence").apply { mkdirs() }
        val file = File(directory, "sos-${System.currentTimeMillis()}.m4a")

        return runCatching {
            val engine = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            engine.setAudioSource(MediaRecorder.AudioSource.MIC)
            engine.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            engine.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            engine.setAudioChannels(1)
            engine.setAudioSamplingRate(16_000)
            engine.setAudioEncodingBitRate(48_000)
            engine.setOutputFile(file.absolutePath)
            engine.prepare()
            engine.start()
            recorder = engine
            file
        }.getOrElse {
            stopRecording()
            runCatching { file.delete() }
            null
        }
    }

    private fun stopRecording() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
    }

    /* ── shake fallback ────────────────────────────────────── */

    private fun startShakeDetection() {
        val manager = getSystemService<SensorManager>() ?: return
        sensorManager = manager
        manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val sample = event ?: return
        if (sample.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        val x = sample.values[0].toDouble()
        val y = sample.values[1].toDouble()
        val z = sample.values[2].toDouble()
        val magnitude = sqrt(x * x + y * y + z * z)
        val now = SystemClock.elapsedRealtime()

        if (now - windowStart > SHAKE_WINDOW_MS) {
            windowStart = now
            shakePeaks = 0
        }
        if (magnitude > SHAKE_THRESHOLD && now - lastPeakAt > 120) {
            lastPeakAt = now
            shakePeaks++
            if (shakePeaks >= SHAKE_PEAKS) {
                shakePeaks = 0
                trigger(null, "Device shaken $SHAKE_PEAKS times", AlertSource.SHAKE)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /* ── notifications ─────────────────────────────────────── */

    private fun canNotify(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            21,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disarm = PendingIntent.getService(
            this,
            22,
            Intent(this, WomenSafetyService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Channels.VOICE)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setContentTitle("Women safety armed")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Disarm", disarm)
            .build()
    }

    private fun startForegroundSafely(text: String) {
        ServiceCompat.startForeground(
            this,
            FOREGROUND_ID,
            buildNotification(text),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
        )
    }

    private fun notifyState(text: String) {
        if (!canNotify()) return
        runCatching { NotificationManagerCompat.from(this).notify(FOREGROUND_ID, buildNotification(text)) }
    }

    /* ── lifecycle ─────────────────────────────────────────── */

    private fun shutdown() {
        prefs.womenArmed = false
        dispatching = false
        handler.removeCallbacks(restartRunnable)
        stopRecording()
        releaseRecognizer()
        runCatching { sensorManager?.unregisterListener(this) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(restartRunnable)
        stopRecording()
        releaseRecognizer()
        runCatching { sensorManager?.unregisterListener(this) }
        isArmed.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.resq.sos.voice.START"
        const val ACTION_STOP = "com.resq.sos.voice.STOP"
        const val ACTION_SIMULATE = "com.resq.sos.voice.SIMULATE"

        private const val FOREGROUND_ID = 2001
        private const val COOLDOWN_MS = 20_000L
        private const val EVIDENCE_MS = 12_000L
        private const val SHAKE_THRESHOLD = 19.0
        private const val SHAKE_PEAKS = 5
        private const val SHAKE_WINDOW_MS = 3_000L

        val isArmed = MutableStateFlow(false)

        fun start(context: Context) {
            val intent = Intent(context, WomenSafetyService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WomenSafetyService::class.java))
        }

        /** Runs the keyword -> dispatch path without speaking into the microphone. */
        fun simulate(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WomenSafetyService::class.java).setAction(ACTION_SIMULATE),
            )
        }
    }
}

package com.resq.sos.domain.crash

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
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.google.android.gms.location.LocationServices
import com.resq.sos.R
import com.resq.sos.container
import com.resq.sos.core.Channels
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertKind
import com.resq.sos.data.AlertSource
import com.resq.sos.domain.SosDispatcher
import com.resq.sos.domain.location.LiveTrackingService
import com.resq.sos.ui.MainActivity
import com.resq.sos.ui.crash.CrashCountdownActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps accelerometer + gyroscope alive (and the CPU awake)
 * so detection works with the screen off or another app in front.
 *
 * On a suspected crash: alarm + full-screen countdown activity, then the SOS is
 * dispatched automatically unless the user cancels.
 */
class CrashMonitorService : Service(), SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs

    private var detector = CrashDetector()
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var vibrator: Vibrator? = null

    private var gyroX = 0.0
    private var gyroY = 0.0
    private var gyroZ = 0.0
    private var gyroAt = 0L

    private var pendingSuggestion: CrashDetector.Suggestion? = null
    private var countdownJob: Job? = null
    private var siren: Ringtone? = null

    /** Lets the power button cancel a false alarm when the screen cannot be touched. */
    private var powerCancel: PowerButtonCancel? = null

    /** The alert that is still cancellable right after it went out. */
    private var lastAlertId: String? = null
    private var lastAlertAtMs = 0L

    private val speedTicker = object : Runnable {
        override fun run() {
            refreshSpeed()
            handler.postDelayed(this, SPEED_REFRESH_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService<VibratorManager>()?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService<Vibrator>()
        }
        powerCancel = PowerButtonCancel(context = this) { onPowerButtonCancel() }.also { it.register() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafely()

        when (intent?.action) {
            ACTION_SIMULATE -> {
                // demo / viva hook: run the real countdown + dispatch path on a synthetic impact
                beginCountdown(
                    CrashDetector.Suggestion(
                        confidence = 0.92,
                        peakImpactG = 4.8,
                        peakRotation = 6.1,
                        freeFall = true,
                        speedKmh = 48.0,
                        atMs = SystemClock.elapsedRealtime(),
                    ),
                )
                return START_STICKY
            }
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_CANCEL -> {
                cancelCountdown()
                return START_STICKY
            }
            ACTION_SEND_NOW -> {
                sendNow()
                return START_STICKY
            }
        }

        detector = CrashDetector(impactThresholdG = prefs.impactThresholdG.toDouble())
        if (!startSensors()) {
            notifyPlain("This device has no accelerometer — crash detection unavailable")
            stopSelf()
            return START_NOT_STICKY
        }
        isArmed.value = true
        handler.post(speedTicker)
        return START_STICKY
    }

    private fun startSensors(): Boolean {
        val manager = getSystemService<SensorManager>() ?: return false
        sensorManager = manager
        accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        manager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { gyro ->
            manager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
        }
        acquireWakeLock()
        return true
    }

    private fun acquireWakeLock() {
        val power = getSystemService<PowerManager>() ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "resq:crash-monitor").apply {
            setReferenceCounted(false)
            acquire((12 * 60 * 60 * 1000L))
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val sample = event ?: return
        val now = SystemClock.elapsedRealtime()

        when (sample.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                gyroX = sample.values[0].toDouble()
                gyroY = sample.values[1].toDouble()
                gyroZ = sample.values[2].toDouble()
                gyroAt = now
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val recentGyro = now - gyroAt < 150
                val suggestion = detector.onSample(
                    ax = sample.values[0].toDouble(),
                    ay = sample.values[1].toDouble(),
                    az = sample.values[2].toDouble(),
                    gx = if (recentGyro) gyroX else 0.0,
                    gy = if (recentGyro) gyroY else 0.0,
                    gz = if (recentGyro) gyroZ else 0.0,
                    atMs = now,
                )
                if (suggestion != null && suggestion.confidence >= MIN_CONFIDENCE) {
                    beginCountdown(suggestion)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun refreshSpeed() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            LocationServices.getFusedLocationProviderClient(this).lastLocation
                .addOnSuccessListener { location ->
                    detector.speedKmh = location?.speed?.takeIf { it > 0 }?.let { it * 3.6 }
                }
        }
    }

    private fun beginCountdown(suggestion: CrashDetector.Suggestion) {
        if (countdownJob?.isActive == true) return

        pendingSuggestion = suggestion
        val seconds = prefs.countdownSeconds
        remainingSeconds.value = seconds

        showCountdownNotification(seconds)
        launchCountdownActivity(suggestion)
        startSiren()

        countdownJob = scope.launch {
            try {
                for (second in seconds downTo 1) {
                    remainingSeconds.value = second
                    delay(1_000)
                }
                remainingSeconds.value = 0
                fireSos(suggestion)
            } finally {
                stopSiren()
            }
        }
    }

    private suspend fun fireSos(suggestion: CrashDetector.Suggestion) {
        stopSiren()
        val outcome = container.dispatcher.dispatch(
            kind = AlertKind.ACCIDENT,
            source = AlertSource.SENSOR,
            impactG = suggestion.peakImpactG,
            rotationRate = suggestion.peakRotation,
            confidence = suggestion.confidence,
            note = "Auto-detected crash: %.1fg impact, %.1f rad/s".format(suggestion.peakImpactG, suggestion.peakRotation),
        )
        pendingSuggestion = null
        detector.reset()
        remainingSeconds.value = 0
        NotificationManagerCompat.from(this).cancel(COUNTDOWN_ID)
        // keep this alert cancellable by the power button for a few minutes: a false
        // SOS from a phone that fell out of a bag is usually noticed late
        outcome.alert?.let {
            lastAlertId = it.id
            lastAlertAtMs = SystemClock.elapsedRealtime()
        }
        notifyResult(outcome)
        if (prefs.crashArmed) {
            startForegroundSafely()
        } else {
            stopSelf()
        }
    }

    private fun sendNow() {
        val suggestion = pendingSuggestion ?: return
        countdownJob?.cancel()
        countdownJob = null
        NotificationManagerCompat.from(this).cancel(COUNTDOWN_ID)
        countdownJob = scope.launch {
            try {
                fireSos(suggestion)
            } finally {
                stopSiren()
            }
        }
    }

    /**
     * Three power-button presses in quick succession. Nothing here needs the touch layer, so a
     * cracked or dead display can still say "that was not a crash": during the countdown it stops
     * the SOS before it leaves the phone, and after the SOS went out it cancels the alert on the
     * server so responders, the console and the family link all see the person is safe.
     */
    private fun onPowerButtonCancel() {
        if (countdownJob?.isActive == true || remainingSeconds.value > 0) {
            cancelCountdown()
            notifyPlain("False alarm — countdown cancelled with the power button")
            return
        }

        val id = lastAlertId ?: return
        if (SystemClock.elapsedRealtime() - lastAlertAtMs > POWER_CANCEL_WINDOW_MS) {
            lastAlertId = null
            return
        }
        lastAlertId = null

        scope.launch {
            val cancelled = runCatching {
                container.repository.cancelAlert(
                    id = id,
                    deviceId = prefs.deviceId,
                    reason = "False alarm — cancelled with the power button",
                )
            }.isSuccess

            if (cancelled) {
                prefs.lastAlert?.takeIf { it.id == id }?.let { prefs.lastAlert = it.copy(status = "CANCELLED") }
                runCatching { LiveTrackingService.stop(this@CrashMonitorService) }
                notifyPlain("False alarm cancelled — responders and family see you are safe")
            } else {
                notifyPlain("Could not cancel the alert (no data?) — call 112 if you need help")
            }
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        pendingSuggestion = null
        remainingSeconds.value = 0
        stopSiren()
        detector.reset()
        NotificationManagerCompat.from(this).cancel(COUNTDOWN_ID)
        notifyPlain("Countdown cancelled — marked safe")
        if (prefs.crashArmed) startForegroundSafely()
    }

    /* ── alarm ─────────────────────────────────────────────── */

    private fun startSiren() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            siren = RingtoneManager.getRingtone(this, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 450, 200, 450, 200), 1))
    }

    private fun stopSiren() {
        runCatching { siren?.stop() }
        siren = null
        runCatching { vibrator?.cancel() }
    }

    /* ── notifications ─────────────────────────────────────── */

    private fun canNotify(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        1,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildForegroundNotification(text: String): Notification =
        NotificationCompat.Builder(this, Channels.CRASH)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setContentTitle("Crash detection armed")
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun startForegroundSafely() {
        ServiceCompat.startForeground(
            this,
            FOREGROUND_ID,
            buildForegroundNotification("Monitoring accelerometer + gyroscope"),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    private fun notifyPlain(text: String) {
        if (!canNotify()) return
        NotificationManagerCompat.from(this).notify(
            RESULT_ID,
            NotificationCompat.Builder(this, Channels.ALERTS)
                .setSmallIcon(R.drawable.ic_stat_sos)
                .setContentTitle("Crash detection")
                .setContentText(text)
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun notifyResult(outcome: SosDispatcher.Outcome) {
        val text = when {
            outcome.delivered && outcome.smsSent > 0 -> "Responders notified · ${outcome.smsSent} guardian SMS sent"
            outcome.delivered -> "Responders notified with your live location"
            outcome.queued -> "No data — SMS sent to guardians, alert queued for upload"
            else -> "Alert could not be sent. Call 112 now."
        }
        notifyPlain(text)
    }

    private fun showCountdownNotification(seconds: Int) {
        if (!canNotify()) return
        val fullScreen = PendingIntent.getActivity(
            this,
            2,
            Intent(this, CrashCountdownActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancel = PendingIntent.getService(
            this,
            3,
            Intent(this, CrashMonitorService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, Channels.CRASH)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setContentTitle("Possible crash detected")
            .setContentText("Sending SOS in $seconds s — tap cancel, or press power 3× if the screen is broken")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, "I'm OK — cancel", cancel)
            .build()
        NotificationManagerCompat.from(this).notify(COUNTDOWN_ID, notification)
    }

    private fun launchCountdownActivity(suggestion: CrashDetector.Suggestion) {
        // Works when the app is in the foreground; the full-screen notification
        // covers the locked / backgrounded case.
        val intent = Intent(this, CrashCountdownActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(CrashCountdownActivity.EXTRA_IMPACT_G, suggestion.peakImpactG)
            .putExtra(CrashCountdownActivity.EXTRA_CONFIDENCE, suggestion.confidence)
            .putExtra(CrashCountdownActivity.EXTRA_SECONDS, prefs.countdownSeconds)
        runCatching { startActivity(intent) }
    }

    private fun stopEverything() {
        prefs.crashArmed = false
        countdownJob?.cancel()
        countdownJob = null
        handler.removeCallbacks(speedTicker)
        stopSiren()
        sensorManager?.unregisterListener(this)
        NotificationManagerCompat.from(this).cancel(COUNTDOWN_ID)
        remainingSeconds.value = 0
        isArmed.value = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(speedTicker)
        countdownJob?.cancel()
        stopSiren()
        powerCancel?.unregister()
        runCatching { sensorManager?.unregisterListener(this) }
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        remainingSeconds.value = 0
        isArmed.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.resq.sos.crash.START"
        const val ACTION_STOP = "com.resq.sos.crash.STOP"
        const val ACTION_CANCEL = "com.resq.sos.crash.CANCEL"
        const val ACTION_SEND_NOW = "com.resq.sos.crash.SEND_NOW"
        const val ACTION_SIMULATE = "com.resq.sos.crash.SIMULATE"

        private const val FOREGROUND_ID = 1001
        private const val COUNTDOWN_ID = 1002
        private const val RESULT_ID = 1003
        private const val MIN_CONFIDENCE = 0.55
        private const val SPEED_REFRESH_MS = 30_000L

        /** How long an already-sent alert stays cancellable with the power button. */
        private const val POWER_CANCEL_WINDOW_MS = 10 * 60 * 1_000L

        /** Published to the countdown screen. */
        val remainingSeconds = MutableStateFlow(0)
        val isArmed = MutableStateFlow(false)

        fun start(context: Context) {
            val intent = Intent(context, CrashMonitorService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CrashMonitorService::class.java))
        }

        fun cancelCountdown(context: Context) {
            context.startService(Intent(context, CrashMonitorService::class.java).setAction(ACTION_CANCEL))
        }

        fun sendNow(context: Context) {
            context.startService(Intent(context, CrashMonitorService::class.java).setAction(ACTION_SEND_NOW))
        }

        /** Runs the full detection -> countdown -> dispatch path with a synthetic impact. */
        fun simulate(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CrashMonitorService::class.java).setAction(ACTION_SIMULATE),
            )
        }
    }
}

package com.resq.sos.domain.location

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.resq.sos.R
import com.resq.sos.container
import com.resq.sos.core.Channels
import com.resq.sos.data.LocationPing
import com.resq.sos.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * Pushes GPS fixes to the open alert so responders and the family page follow the
 * phone live. Stops itself when the alert closes (server returns 400) or after
 * 20 minutes.
 */
class LiveTrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var locationProvider: LocationProvider
    private var alertId: String = ""
    private var callback: LocationCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locationProvider = LocationProvider(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val id = intent?.getStringExtra(EXTRA_ALERT_ID).orEmpty()
        if (id.isBlank() || !locationProvider.hasPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }

        alertId = id
        startForegroundSafely()
        startUpdates()

        scope.launch {
            delay(MAX_DURATION_MS)
            stopSelf()
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
            .setMinUpdateIntervalMillis(MIN_INTERVAL_MS)
            .setMaxUpdateDelayMillis(8_000L)
            .build()

        val listener = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { publish(it) }
            }
        }
        callback = listener

        runCatching {
            val client = LocationServices.getFusedLocationProviderClient(this)
            client.lastLocation.addOnSuccessListener { location -> location?.let { publish(it) } }
            client.requestLocationUpdates(request, listener, Looper.getMainLooper())
        }.onFailure { stopSelf() }
    }

    private fun publish(location: Location) {
        val ping = LocationPing(
            lat = location.latitude,
            lng = location.longitude,
            accuracy = location.accuracy.toDouble(),
            speedKmh = location.speed.takeIf { it > 0 }?.let { it * 3.6 },
        )
        scope.launch {
            runCatching { container.repository.pingLocation(alertId, ping) }
                .onFailure { error ->
                    // the alert was resolved or cancelled — no point tracking further
                    if (error is HttpException && error.code() in listOf(400, 404)) stopSelf()
                }
        }
    }

    private fun startForegroundSafely() {
        val open = PendingIntent.getActivity(
            this,
            31,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, Channels.TRACKING)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setContentTitle("Sharing your live location")
            .setContentText("Responders and your family can follow this alert")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        ServiceCompat.startForeground(
            this,
            FOREGROUND_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
    }

    override fun onDestroy() {
        runCatching { callback?.let { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(it) } }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.resq.sos.tracking.STOP"
        const val EXTRA_ALERT_ID = "alert_id"

        private const val FOREGROUND_ID = 3001
        private const val UPDATE_INTERVAL_MS = 5_000L
        private const val MIN_INTERVAL_MS = 3_000L
        private const val MAX_DURATION_MS = 20 * 60 * 1_000L

        fun start(context: Context, alertId: String) {
            val intent = Intent(context, LiveTrackingService::class.java)
                .putExtra(EXTRA_ALERT_ID, alertId)
                .setAction("com.resq.sos.tracking.START")
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveTrackingService::class.java))
        }
    }
}

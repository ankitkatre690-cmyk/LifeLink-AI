package com.resq.sos.domain.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class LocationProvider(context: Context) {

    private val appContext = context.applicationContext
    private val client by lazy { LocationServices.getFusedLocationProviderClient(appContext) }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Best effort fix, in order: a fresh fused fix, the fused cache, then the platform
     * LocationManager. The last step is what keeps alerts carrying coordinates on AOSP and
     * de-Googled phones, where Play Services — and so the fused client — is absent; without
     * it the alert would still reach responders but with no location and no nearest hospital.
     */
    suspend fun currentLocation(timeoutMs: Long = 9_000): Location? {
        if (!hasPermission()) return null
        val fresh = runCatching { withTimeoutOrNull(timeoutMs) { requestCurrent() } }.getOrNull()
        val cached = fresh ?: runCatching { lastKnown() }.getOrNull()
        return cached ?: platformLocation(timeoutMs)
    }

    @SuppressLint("MissingPermission")
    private suspend fun platformLocation(timeoutMs: Long): Location? {
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) return null

        return withContext(Dispatchers.Default) {
            val fix = CompletableDeferred<Location?>()
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (!fix.isCompleted) fix.complete(location)
                }
            }
            val registered = runCatching {
                providers.forEach { manager.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) }
            }.isSuccess
            val fresh = if (registered) withTimeoutOrNull(timeoutMs) { fix.await() } else null
            val location = fresh ?: providers.firstNotNullOfOrNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }
            runCatching { manager.removeUpdates(listener) }
            location
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestCurrent(): Location? = suspendCancellableCoroutine { continuation ->
        val token = CancellationTokenSource()
        continuation.invokeOnCancellation { token.cancel() }
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
            .addOnSuccessListener { location -> if (continuation.isActive) continuation.resume(location) }
            .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
    }

    @SuppressLint("MissingPermission")
    suspend fun lastKnown(): Location? {
        if (!hasPermission()) return null
        return suspendCancellableCoroutine { continuation ->
            client.lastLocation
                .addOnSuccessListener { location -> if (continuation.isActive) continuation.resume(location) }
                .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
        }
    }
}

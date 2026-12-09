package com.resq.sos.domain

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.resq.sos.R
import com.resq.sos.core.Channels
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertDto
import com.resq.sos.data.AlertKind
import com.resq.sos.data.AlertRequest
import com.resq.sos.data.AlertSource
import com.resq.sos.data.LastAlert
import com.resq.sos.data.ResqRepository
import com.resq.sos.domain.location.LiveTrackingService
import com.resq.sos.domain.location.LocationProvider
import com.resq.sos.ui.MainActivity

/**
 * Turns a detection into an alert that actually reaches people:
 *
 *   1. grab the freshest GPS fix
 *   2. POST the alert (responders + family tracking link)
 *   3. start live location sharing while the incident is open
 *   4. always SMS guardians — the message carries the track link and a map link
 *   5. if the network failed, queue the alert and say so plainly in a notification
 */
class SosDispatcher(
    private val context: Context,
    private val prefs: Prefs,
    private val repository: ResqRepository,
    private val locationProvider: LocationProvider = LocationProvider(context),
) {

    data class Outcome(
        val alert: AlertDto? = null,
        val queued: Boolean = false,
        val smsSent: Int = 0,
        val error: String? = null,
    ) {
        val delivered: Boolean get() = alert != null
    }

    suspend fun dispatch(
        kind: AlertKind,
        source: AlertSource,
        impactG: Double? = null,
        rotationRate: Double? = null,
        confidence: Double? = null,
        note: String? = null,
    ): Outcome {
        val location = locationProvider.currentLocation()
        val request = AlertRequest(
            kind = kind.name,
            source = source.name,
            deviceId = prefs.deviceId,
            victimName = prefs.victimName.ifBlank { null },
            victimPhone = prefs.victimPhone.ifBlank { null },
            lat = location?.latitude,
            lng = location?.longitude,
            accuracy = location?.accuracy?.toDouble(),
            speedKmh = location?.speed?.takeIf { it > 0 }?.let { it * 3.6 },
            impactG = impactG,
            rotationRate = rotationRate,
            confidence = confidence,
            bloodGroup = prefs.medicalProfile.bloodGroup.ifBlank { null },
            age = prefs.medicalProfile.age,
            medicalNotes = medicalSnapshot(),
            note = note,
            guardians = prefs.guardians,
        )

        return try {
            val alert = repository.createAlert(request)
            prefs.lastAlert = LastAlert(
                id = alert.id,
                kind = alert.kind,
                status = alert.status,
                trackToken = alert.trackToken,
                trackUrl = alert.trackUrl,
                createdAt = alert.createdAt,
            )
            prefs.lastDispatchError = null
            LiveTrackingService.start(context, alert.id)

            val sms = sendGuardianSms(kind, alert = alert, request = request)
            notify(
                title = "${alertTitle(kind)} sent",
                text = buildString {
                    append("Responders notified")
                    if (sms > 0) append(" · $sms guardian${if (sms == 1) "" else "s"} texted")
                    if (alert.lat == null) append(" · location pending")
                },
                trackUrl = alert.trackUrl,
            )
            Outcome(alert = alert, smsSent = sms)
        } catch (error: Exception) {
            val message = error.message ?: "Unknown network error"
            prefs.enqueuePending(prefs.pendingRequest(request))
            prefs.lastDispatchError = message

            val sms = sendGuardianSms(kind, alert = null, request = request)
            notify(
                title = "Server unreachable — alert queued",
                text = if (sms > 0) "SMS sent to $sms guardian${if (sms == 1) "" else "s"}. The alert will be uploaded when data returns."
                else "No data and no SMS permission — call 112 yourself.",
                trackUrl = null,
            )
            Outcome(queued = true, smsSent = sms, error = message)
        }
    }

    /** Short audio clip captured by women-safety mode; failure never blocks the alert. */
    suspend fun attachEvidence(alertId: String, bytes: ByteArray) {
        runCatching { repository.uploadEvidence(alertId, bytes) }
    }

    private fun alertTitle(kind: AlertKind): String = when (kind) {
        AlertKind.WOMEN_SAFETY -> "Women safety alert"
        AlertKind.MEDICAL -> "Medical emergency alert"
        AlertKind.FIRE -> "Fire alert"
        AlertKind.ASSAULT -> "Assault alert"
        AlertKind.OTHER -> "Emergency alert"
        AlertKind.ACCIDENT -> "Crash alert"
    }

    /** Compact medical note responders can read before touching the casualty. */
    private fun medicalSnapshot(): String? {
        val profile = prefs.medicalProfile
        val parts = buildList {
            if (profile.gender.isNotBlank()) add("Gender: ${profile.gender}")
            if (profile.conditions.isNotBlank()) add("Conditions: ${profile.conditions}")
            if (profile.allergies.isNotBlank()) add("Allergies: ${profile.allergies}")
        }
        return parts.joinToString(" · ").ifBlank { null }
    }

    private fun sendGuardianSms(kind: AlertKind, alert: AlertDto?, request: AlertRequest): Int {
        val guardians = prefs.guardians
        if (guardians.isEmpty()) return 0

        val who = request.victimName ?: "A LIFE-LINK user"
        val label = if (kind == AlertKind.WOMEN_SAFETY) "may be in danger" else "may be injured in a crash"
        val maps = if (request.lat != null && request.lng != null) {
            "https://maps.google.com/?q=${"%.6f".format(request.lat)},${"%.6f".format(request.lng)}"
        } else {
            null
        }
        val link = alert?.trackUrl?.takeIf { it.isNotBlank() } ?: maps

        val message = buildString {
            append("LIFE-LINK SOS: $who $label.")
            if (alert?.trackToken != null) append("\nLive status: ${alert.trackUrl}")
            if (maps != null && link != alert?.trackUrl) append("\nLocation: $maps")
            if (!request.victimPhone.isNullOrBlank()) append("\nCall: ${request.victimPhone}")
            append("\nEmergency: 112")
        }
        return SmsNotifier.sendToGuardians(context, guardians, message)
    }

    private fun notify(title: String, text: String, trackUrl: String?) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            context,
            11,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, Channels.ALERTS)
            .setSmallIcon(R.drawable.ic_stat_sos)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        if (trackUrl.isNullOrBlank()) {
            builder.addAction(0, "Call 112", dialIntent())
        } else {
            builder.addAction(0, "Open tracking link", shareIntent(trackUrl))
        }

        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build()) }
    }

    private fun dialIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        12,
        Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:112")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun shareIntent(url: String): PendingIntent = PendingIntent.getActivity(
        context,
        13,
        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val NOTIFICATION_ID = 4001
    }
}

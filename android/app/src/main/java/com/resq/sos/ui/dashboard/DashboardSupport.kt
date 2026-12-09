package com.resq.sos.ui.dashboard

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.resq.sos.R
import com.resq.sos.core.Channels
import com.resq.sos.data.AlertDto
import com.resq.sos.data.CitizenFeedDto
import com.resq.sos.data.QueueDto
import com.resq.sos.data.ResqRepository
import com.resq.sos.ui.Pill
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.theme.ResqPalette

/**
 * Shared pieces of the role dashboards: the two dashboard data sources (a civilian
 * accident feed and the staff queue), one card that renders an accident the same way
 * everywhere, and the emergency-call buttons.
 */

internal class WatchFeedState {
    var feed by mutableStateOf<CitizenFeedDto?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    internal val announced = mutableSetOf<String>()
    internal var firstLoad = true
}

internal suspend fun WatchFeedState.refresh(
    repo: ResqRepository,
    token: String?,
    context: Context,
    announceFresh: Boolean,
) {
    if (token.isNullOrBlank()) {
        error = "Sign in again to load this dashboard."
        return
    }
    loading = true
    error = null
    runCatching { repo.citizenFeed(token) }
        .onSuccess { data ->
            val fresh = data.alerts.filter { announced.add(it.id) }
            if (!firstLoad && announceFresh) fresh.forEach { announceAccident(context, it) }
            firstLoad = false
            feed = data
        }
        .onFailure {
            val message = it.message ?: "Alert feed unavailable"
            error = if (message.contains("401")) "Your session expired — sign in again." else message.take(160)
        }
    loading = false
}

internal class QueueState {
    var queue by mutableStateOf<QueueDto?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

internal suspend fun QueueState.refresh(repo: ResqRepository, token: String?) {
    if (token.isNullOrBlank()) {
        error = "Sign in again to load this dashboard."
        return
    }
    loading = true
    error = null
    runCatching { repo.staffQueue(token) }
        .onSuccess { queue = it }
        .onFailure {
            val message = it.message ?: "Queue unavailable"
            error = if (message.contains("401")) "Your session expired — sign in again." else message.take(160)
        }
    loading = false
}

/** Highlights an accident that arrived since the last dashboard read. */
private fun announceAccident(context: Context, alert: AlertDto) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    val where = alert.address?.takeIf { it.isNotBlank() }
        ?: if (alert.lat != null && alert.lng != null) "%.4f, %.4f".format(alert.lat, alert.lng!!)
        else "location pending"
    val who = alert.victimName?.takeIf { it.isNotBlank() } ?: "An accident was reported"
    val text = "$who · $where · ${alert.status.replace('_', ' ').lowercase()}"

    val pending = PendingIntent.getActivity(
        context,
        alert.id.hashCode(),
        Intent(context, com.resq.sos.ui.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, Channels.ALERTS)
        .setSmallIcon(R.drawable.ic_stat_sos)
        .setContentTitle("Accident alert")
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(pending)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .build()
    runCatching { NotificationManagerCompat.from(context).notify(alert.id.hashCode(), notification) }
}

internal fun statusColor(status: String): Color = when (status) {
    "REPORTED" -> ResqPalette.red
    "ACKNOWLEDGED", "EN_ROUTE" -> ResqPalette.amber
    "ON_SCENE", "TRANSPORTING" -> ResqPalette.blue
    "RESOLVED" -> ResqPalette.green
    else -> ResqPalette.muted
}

/** One accident, with the unit, hospital and casualty details every dashboard shows. */
@Composable
internal fun AccidentCard(alert: AlertDto, showVictim: Boolean) {
    val color = statusColor(alert.status)
    ResqCard(accent = color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (showVictim) alert.victimName?.takeIf { it.isNotBlank() } ?: "Accident reported"
                    else alert.kind.replace('_', ' '),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
                Text(alert.id, fontSize = 10.sp, color = ResqPalette.muted)
            }
            Pill(alert.status.replace('_', ' '), color)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            listOfNotNull(
                alert.address?.takeIf { it.isNotBlank() },
                alert.lat?.let { "%.4f, %.4f".format(it, alert.lng ?: 0.0) },
            ).joinToString(" · ").ifEmpty { "Location pending" },
            fontSize = 12.sp,
            color = ResqPalette.muted,
        )
        alert.assignedUnit?.let { unit ->
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append("Ambulance ").append(unit.badgeId).append(" · ").append(unit.name)
                    unit.etaMinutes?.let { append(" · ~").append(it).append(" min") }
                },
                fontSize = 11.sp,
                color = ResqPalette.blue,
            )
        }
        alert.policeStation?.name?.takeIf { it.isNotBlank() }?.let { station ->
            Spacer(Modifier.height(2.dp))
            Text("Police: $station", fontSize = 11.sp, color = ResqPalette.muted)
        }
        alert.hospital?.let {
            Spacer(Modifier.height(2.dp))
            Text(
                "Hospital: ${it.name} · ${it.availableBeds} beds / ${it.icuAvailable} ICU" +
                    (it.etaMinutes?.let { eta -> " · ~$eta min" } ?: ""),
                fontSize = 11.sp,
                color = ResqPalette.muted,
            )
        }
        alert.casualtyLevel?.let {
            Spacer(Modifier.height(2.dp))
            Text(
                "Casualty $it · ${alert.transport ?: "transport pending"}",
                fontSize = 11.sp,
                color = ResqPalette.muted,
            )
        }
        alert.medicalNotes?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(2.dp))
            Text(it, fontSize = 11.sp, color = ResqPalette.muted)
        }
        Text(
            "${alert.ageSeconds / 60} min ago",
            fontSize = 10.sp,
            color = ResqPalette.muted,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun EmergencyCalls(extraNumber: String? = null, extraLabel: String = "Call them") {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { dial(context, "112") }) { Text("Call 112", fontSize = 12.sp) }
        TextButton(onClick = { dial(context, "108") }) { Text("Ambulance 108", fontSize = 12.sp) }
        if (!extraNumber.isNullOrBlank()) {
            TextButton(onClick = { dial(context, extraNumber) }) { Text(extraLabel, fontSize = 12.sp) }
        }
    }
}

internal fun dial(context: Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
}

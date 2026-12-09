package com.resq.sos.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertDto
import com.resq.sos.data.AlertEventDto
import com.resq.sos.data.CasualtyLevel
import com.resq.sos.data.ResqRepository
import com.resq.sos.domain.location.LiveTrackingService
import com.resq.sos.ui.theme.ResqPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun MyAlertsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val last = remember { prefs.lastAlert }

    var alert by remember { mutableStateOf<AlertDto?>(null) }
    var loading by remember { mutableStateOf(last != null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        val current = prefs.lastAlert
        if (current == null) {
            loading = false
            return
        }
        loading = true
        runCatching { ResqRepository(context).track(current.trackToken) }
            .onSuccess { response ->
                alert = response.alert
                prefs.lastAlert = current.copy(status = response.alert.status)
                error = null
            }
            .onFailure { error = it.message ?: "Could not load the alert" }
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    ResqScaffold(
        title = "My alert",
        onBack = onBack,
        actions = {
            IconButton(onClick = { scope.launch { load() } }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
        },
    ) { padding ->
        if (last == null) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("No alert raised from this phone yet", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Arm crash detection or women safety on the home screen, or hold the SOS button.",
                    fontSize = 12.sp,
                    color = ResqPalette.muted,
                )
            }
            return@ResqScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (loading) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = ResqPalette.red)
                }
            }

            error?.let {
                ResqCard(accent = ResqPalette.red) {
                    Text("Could not refresh", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(it, fontSize = 12.sp, color = ResqPalette.muted)
                }
            }

            val data = alert
            if (data != null) {
                ResqCard(accent = statusColor(data.status)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(data.id, fontSize = 12.sp, color = ResqPalette.muted)
                            Text(
                                if (data.isWomenSafety) "Women safety alert" else "Crash alert",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                        }
                        Pill(data.status.replace('_', ' '), statusColor(data.status))
                    }
                    Spacer(Modifier.height(10.dp))
                    LabelValue("Detected by", data.source)
                    Spacer(Modifier.height(6.dp))
                    LabelValue("Responding unit", data.responder ?: "Waiting for acknowledgement")
                    Spacer(Modifier.height(6.dp))
                    LabelValue("Casualty level", CasualtyLevel.label(data.casualtyLevel))
                    if (data.triageNotes?.isNotBlank() == true) {
                        Spacer(Modifier.height(6.dp))
                        LabelValue("Responder note", data.triageNotes ?: "")
                    }
                }

                data.hospital?.let { hospital ->
                    ResqCard(accent = ResqPalette.blue) {
                        Text("Hospital", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(hospital.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(hospital.address, fontSize = 11.sp, color = ResqPalette.muted)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill("${hospital.availableBeds} beds", ResqPalette.green)
                            Pill("${hospital.icuAvailable} ICU", ResqPalette.green)
                            Pill(hospital.phone, ResqPalette.blue)
                        }
                    }
                }

                ResqCard {
                    Text("Next steps", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(nextStep(data), fontSize = 12.sp, color = ResqPalette.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Track this LIFE-LINK alert live: ${data.trackUrl}",
                                    )
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(share, "Share tracking link"))
                                }
                            },
                        ) { Text("Share live link") }

                        if (data.isOpen) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            RepositoryCancel(context, prefs, data.id)
                                        }.onSuccess {
                                            LiveTrackingService.stop(context)
                                            notice = "Alert cancelled — your guardians can see it was closed."
                                            load()
                                        }.onFailure { error = it.message }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) { Text("I am safe") }
                        }
                    }
                }

                ResqCard {
                    Text("Timeline", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    data.events.takeLast(10).forEach { event -> TimelineRow(event) }
                }
            }

            notice?.let { Text(it, fontSize = 12.sp, color = ResqPalette.green) }
            TextButton(onClick = { scope.launch { load() } }) { Text("Refresh status") }
        }
    }
}

private suspend fun RepositoryCancel(context: android.content.Context, prefs: Prefs, alertId: String) =
    ResqRepository(context).cancelAlert(alertId, prefs.deviceId, "Reported safe from the LIFE-LINK app")

@Composable
private fun TimelineRow(event: AlertEventDto) {
    val time = remember(event.at) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.at))
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(time, fontSize = 11.sp, color = ResqPalette.muted, modifier = Modifier.width(70.dp))
        Column(Modifier.weight(1f)) {
            Text(event.type.replace('_', ' '), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (event.note.isNotBlank()) {
                Text(event.note, fontSize = 11.sp, color = ResqPalette.muted)
            }
        }
    }
}

private fun statusColor(status: String): Color = when (status) {
    "REPORTED" -> ResqPalette.red
    "ACKNOWLEDGED" -> ResqPalette.amber
    "EN_ROUTE" -> ResqPalette.blue
    "ON_SCENE" -> ResqPalette.purple
    "TRANSPORTING", "RESOLVED" -> ResqPalette.green
    else -> ResqPalette.muted
}

private fun nextStep(alert: AlertDto): String = when (alert.status) {
    "REPORTED" -> "Your alert has reached the dispatch console. A responder will acknowledge it shortly."
    "ACKNOWLEDGED" -> "A unit has accepted the alert and is getting ready to move."
    "EN_ROUTE" -> "Emergency services are on the way. Keep this phone with you and stay reachable."
    "ON_SCENE" -> "The responder is with you and recording the casualty level."
    "TRANSPORTING" -> "You are being moved to hospital. The destination is shown above."
    "RESOLVED" -> "This incident is closed. If you still need help, raise a new alert."
    "CANCELLED" -> "This alert was cancelled, so responders were informed you are safe."
    else -> ""
}

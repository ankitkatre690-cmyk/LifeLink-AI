package com.resq.sos.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.ResqRepository
import com.resq.sos.data.Role
import com.resq.sos.data.SosRequest
import com.resq.sos.domain.crash.CrashMonitorService
import com.resq.sos.domain.location.LocationProvider
import com.resq.sos.ui.LabelValue
import com.resq.sos.ui.Pill
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The injured person's dashboard: one-tap SOS, automatic crash detection, their own
 * accidents and the medical profile responders will read.
 */
@Composable
fun CitizenDashboardScreen(
    onSignedOut: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenHospitals: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val repo = remember { ResqRepository(context) }
    val session = remember { prefs.session }
    val scope = rememberCoroutineScope()
    val state = remember { WatchFeedState() }
    val location = remember { LocationProvider(context) }

    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var armed by remember { mutableStateOf(prefs.crashArmed) }

    LaunchedEffect(session?.token) {
        state.refresh(repo, session?.token, context, announceFresh = true)
        while (true) {
            delay(15_000)
            state.refresh(repo, session?.token, context, announceFresh = true)
        }
    }

    fun signOut() {
        scope.launch {
            session?.let { repo.logout(it.token) }
            prefs.clearAccess()
            onSignedOut()
        }
    }

    fun sendSos() {
        val token = session?.token ?: return
        if (sending) return
        sending = true
        message = null
        scope.launch {
            val fix = runCatching { location.currentLocation(8_000) }.getOrNull()
            val profile = prefs.medicalProfile
            runCatching {
                repo.citizenSos(
                    token,
                    SosRequest(
                        note = note.trim().ifBlank { "SOS from the citizen dashboard" },
                        lat = fix?.latitude,
                        lng = fix?.longitude,
                        accuracy = fix?.accuracy?.toDouble(),
                        bloodGroup = profile.bloodGroup.takeIf { it.isNotBlank() },
                        age = profile.age,
                        medicalNotes = listOfNotNull(
                            profile.conditions.takeIf { it.isNotBlank() }?.let { "Conditions: $it" },
                            profile.allergies.takeIf { it.isNotBlank() }?.let { "Allergies: $it" },
                        ).joinToString("; ").takeIf { it.isNotBlank() },
                    ),
                )
            }
                .onSuccess { alert ->
                    state.announced.add(alert.id)
                    message = if (fix == null) {
                        "SOS sent — ${alert.id}. Dispatch has it; turn location on for your exact position."
                    } else {
                        "SOS sent — ${alert.id}. Nearest ambulance and hospital are assigned."
                    }
                    note = ""
                    state.refresh(repo, token, context, announceFresh = false)
                }
                .onFailure {
                    message = it.message?.take(160) ?: "Could not send the SOS — call 112."
                }
            sending = false
        }
    }

    val feed = state.feed
    val account = feed?.responder
    val alerts = feed?.alerts ?: emptyList()
    val phone = feed?.phone?.takeIf { it.isNotBlank() }
    val profile = prefs.medicalProfile

    ResqScaffold(
        title = "Citizen dashboard",
        actions = {
            IconButton(onClick = { scope.launch { state.refresh(repo, session?.token, context, true) } }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
            IconButton(onClick = { signOut() }) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign out")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ResqCard(accent = ResqPalette.green) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            account?.name?.takeIf { it.isNotBlank() } ?: session?.name ?: "Citizen",
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            listOfNotNull(
                                account?.badgeId?.takeIf { it.isNotBlank() } ?: session?.badgeId,
                                phone?.let { "SOS line $it" },
                            ).joinToString(" · "),
                            fontSize = 11.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Pill(Role.CITIZEN.wire, ResqPalette.green)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    LabelValue("Open accidents", alerts.count { it.isOpen }.toString())
                    LabelValue("My accidents", alerts.size.toString())
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "You are the person in the accident. Dispatch gets your name, number and " +
                        "location, while the family watching this number is notified.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                state.error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = ResqPalette.red)
                }
            }

            ResqCard(accent = ResqPalette.red) {
                Text("I was in an accident — send help", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "One tap sends your live location and medical profile. No typing needed.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text("What happened? (optional)") },
                    placeholder = { Text("e.g. Bike crash on Karve Road, conscious") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { sendSos() },
                    enabled = !sending,
                    colors = ButtonDefaults.buttonColors(containerColor = ResqPalette.red),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    if (sending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (sending) "Sending SOS…" else "Send accident SOS", fontWeight = FontWeight.SemiBold)
                }
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 12.sp, color = ResqPalette.green)
                }
            }

            ResqCard(accent = ResqPalette.amber) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Automatic crash detection", fontWeight = FontWeight.SemiBold)
                        Text(
                            "The phone's accelerometer and gyroscope watch for an impact, then " +
                                "start a countdown you can cancel before the SOS goes out.",
                            fontSize = 11.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Switch(
                        checked = armed,
                        onCheckedChange = { on ->
                            armed = on
                            prefs.crashArmed = on
                            if (on) CrashMonitorService.start(context) else CrashMonitorService.stop(context)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = ResqPalette.red),
                    )
                }
            }

            Text("Your accidents", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (alerts.isEmpty() && !state.loading) {
                ResqCard {
                    Text("Nothing yet.", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Press SOS above if you are hurt. Your own crashes and what responders did show up here.",
                        fontSize = 12.sp,
                        color = ResqPalette.muted,
                    )
                }
            }
            alerts.forEach { AccidentCard(it, showVictim = false) }

            ResqCard {
                Text("Your safety profile", fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        profile.bloodGroup.takeIf { it.isNotBlank() }?.let { "Blood $it" },
                        profile.age?.let { "Age $it" },
                        profile.allergies.takeIf { it.isNotBlank() }?.let { "Allergies: $it" },
                    ).joinToString(" · ").ifEmpty { "Add blood group, age and allergies so responders know before they reach you." },
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onOpenProfile) { Text("Edit profile", fontSize = 12.sp) }
                    TextButton(onClick = onOpenAlerts) { Text("My alerts", fontSize = 12.sp) }
                    TextButton(onClick = onOpenHospitals) { Text("Hospitals", fontSize = 12.sp) }
                }
            }

            EmergencyCalls()

            Text(
                "Only your own accidents appear here. Dispatch sees the full incident, medical " +
                    "notes and live location on its own queue.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

/**
 * The family member's dashboard: the one person whose accidents reach this account,
 * with the assigned ambulance, destination hospital and live status.
 */
@Composable
fun FamilyDashboardScreen(
    onSignedOut: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val repo = remember { ResqRepository(context) }
    val session = remember { prefs.session }
    val scope = rememberCoroutineScope()
    val state = remember { WatchFeedState() }

    LaunchedEffect(session?.token) {
        state.refresh(repo, session?.token, context, announceFresh = true)
        while (true) {
            delay(15_000)
            state.refresh(repo, session?.token, context, announceFresh = true)
        }
    }

    fun signOut() {
        scope.launch {
            session?.let { repo.logout(it.token) }
            prefs.clearAccess()
            onSignedOut()
        }
    }

    val feed = state.feed
    val account = feed?.responder
    val alerts = feed?.alerts ?: emptyList()
    val watches = feed?.watches?.takeIf { it.isNotBlank() }

    ResqScaffold(
        title = "Family dashboard",
        actions = {
            IconButton(onClick = { scope.launch { state.refresh(repo, session?.token, context, true) } }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
            IconButton(onClick = { signOut() }) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign out")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ResqCard(accent = ResqPalette.green) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            account?.name?.takeIf { it.isNotBlank() } ?: session?.name ?: "Family member",
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            listOfNotNull(
                                account?.badgeId?.takeIf { it.isNotBlank() } ?: session?.badgeId,
                                watches?.let { "watching $it" } ?: "nobody watched yet",
                            ).joinToString(" · "),
                            fontSize = 11.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Pill(Role.FAMILY.wire, ResqPalette.green)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    LabelValue("Open accidents", alerts.count { it.isOpen }.toString())
                    LabelValue("Alerts received", alerts.size.toString())
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Their accidents reach this phone from the moment they press SOS until " +
                        "responders close the incident.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                state.error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = ResqPalette.red)
                }
                if (state.loading) {
                    Spacer(Modifier.height(6.dp))
                    Text("Checking for new alerts…", fontSize = 11.sp, color = ResqPalette.muted)
                }
            }

            ResqCard {
                Text(
                    watches?.let { "Watching $it" } ?: "Watching nobody yet",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
                Text(
                    "They press SOS on their own citizen account when they are hurt; the nearest " +
                        "ambulance and hospital are assigned and you see it here. For your own " +
                        "emergency call 112.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(4.dp))
                EmergencyCalls()
            }

            Text("Their accidents", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (alerts.isEmpty() && !state.loading) {
                ResqCard {
                    Text("Nothing yet.", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "The moment they press SOS or their phone reports a crash, it appears here.",
                        fontSize = 12.sp,
                        color = ResqPalette.muted,
                    )
                }
            }
            alerts.forEach { AccidentCard(it, showVictim = true) }

            Text(
                "This dashboard only ever shows that one person's accidents. Dispatch sees the " +
                    "full incident, medical notes and live location on its own queue.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

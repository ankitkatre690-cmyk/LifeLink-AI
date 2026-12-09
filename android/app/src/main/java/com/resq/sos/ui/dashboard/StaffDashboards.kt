package com.resq.sos.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertDto
import com.resq.sos.data.HospitalDto
import com.resq.sos.data.ResqRepository
import com.resq.sos.data.Role
import com.resq.sos.ui.LabelValue
import com.resq.sos.ui.Pill
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The three dispatch dashboards. They share the live queue but each role lands on its
 * own screen with the picture that role needs: an ambulance crew sees nearest beds,
 * police sees the women-safety and assault load, the hospital desk sees inbound
 * casualties and its own bed counts.
 */
@Composable
fun StaffDashboardScreen(
    role: Role,
    onSignedOut: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHospitals: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val repo = remember { ResqRepository(context) }
    val session = remember { prefs.session }
    val scope = rememberCoroutineScope()
    val state = remember { QueueState() }

    LaunchedEffect(session?.token, role) {
        state.refresh(repo, session?.token)
        while (true) {
            delay(15_000)
            state.refresh(repo, session?.token)
        }
    }

    fun signOut() {
        scope.launch {
            session?.let { repo.logout(it.token) }
            prefs.clearAccess()
            onSignedOut()
        }
    }

    val alerts = state.queue?.alerts ?: emptyList()
    val hospitals = state.queue?.hospitals ?: emptyList()
    val open = alerts.filter { it.isOpen }
    val visible = when (role) {
        Role.AMBULANCE -> open.filter { it.kind in setOf("ACCIDENT", "MEDICAL", "FIRE") }
        Role.POLICE -> open.filter { it.kind in setOf("ASSAULT", "WOMEN_SAFETY", "ACCIDENT") }
        Role.HOSPITAL_ADMIN -> open
        else -> open
    }

    val accent = when (role) {
        Role.POLICE -> ResqPalette.blue
        Role.HOSPITAL_ADMIN -> ResqPalette.purple
        else -> ResqPalette.red
    }
    val title = when (role) {
        Role.AMBULANCE -> "Ambulance dashboard"
        Role.POLICE -> "Police dashboard"
        Role.HOSPITAL_ADMIN -> "Hospital dashboard"
        else -> "Dashboard"
    }

    ResqScaffold(
        title = title,
        actions = {
            IconButton(onClick = { scope.launch { state.refresh(repo, session?.token) } }) {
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
            ResqCard(accent = accent) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(session?.name ?: role.label, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(session?.badgeId, session?.station?.takeIf { it.isNotBlank() })
                                .joinToString(" · "),
                            fontSize = 11.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Pill(role.wire.replace('_', ' '), accent)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    LabelValue("Open incidents", open.size.toString())
                    LabelValue("Awaiting ack", alerts.count { it.status == "REPORTED" }.toString())
                    if (role == Role.AMBULANCE) {
                        LabelValue("Assigned to me", alerts.count { it.assignedUnit?.badgeId == session?.badgeId }.toString())
                    }
                    if (role == Role.POLICE) {
                        LabelValue("Women safety", alerts.count { it.kind == "WOMEN_SAFETY" }.toString())
                    }
                    if (role == Role.HOSPITAL_ADMIN) {
                        LabelValue("Inbound", alerts.count { it.hospital != null }.toString())
                    }
                }
                if (state.loading) {
                    Spacer(Modifier.height(6.dp))
                    Text("Refreshing…", fontSize = 11.sp, color = ResqPalette.muted)
                }
                state.error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, fontSize = 12.sp, color = ResqPalette.red)
                }
            }

            when (role) {
                Role.AMBULANCE -> AmbulanceSection(alerts, hospitals, onOpenHospitals)
                Role.POLICE -> PoliceSection(alerts)
                Role.HOSPITAL_ADMIN -> HospitalSection(alerts, hospitals, onOpenHospitals)
                else -> Unit
            }

            Text(
                when (role) {
                    Role.AMBULANCE -> "Medical pickups"
                    Role.POLICE -> "Assault & women-safety incidents"
                    Role.HOSPITAL_ADMIN -> "Casualties inbound & intake"
                    else -> "Open incidents"
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )

            if (visible.isEmpty() && !state.loading) {
                ResqCard {
                    Text("Nothing waiting right now.", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "New citizen reports appear here as they arrive from the app.",
                        fontSize = 12.sp,
                        color = ResqPalette.muted,
                    )
                }
            }

            visible.forEach { AccidentCard(it, showVictim = role == Role.AMBULANCE || role == Role.HOSPITAL_ADMIN) }

            Text(
                "Dispatch actions (acknowledge, triage, resolve, beds) stay on the web console — " +
                    "this is the field view for your role.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun AmbulanceSection(alerts: List<AlertDto>, hospitals: List<HospitalDto>, onOpenHospitals: () -> Unit) {
    val nearest = alerts
        .mapNotNull { it.hospital }
        .distinctBy { it.id }
        .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        .take(3)
    val beds = hospitals.sortedByDescending { it.availableBeds }.take(3)

    ResqCard {
        Text("Facilities with free beds", fontWeight = FontWeight.SemiBold)
        Text(
            "Bed and ICU counts reported by the facilities. Confirm by phone before transport.",
            fontSize = 11.sp,
            color = ResqPalette.muted,
        )
        Spacer(Modifier.height(8.dp))
        val list = (nearest + beds).distinctBy { it.id }.take(4)
        if (list.isEmpty()) {
            Text("No facility data yet.", fontSize = 12.sp, color = ResqPalette.muted)
        }
        list.forEach { hospital ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(hospital.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        listOfNotNull(
                            hospital.distanceKm?.let { "%.1f km".format(it) },
                            hospital.etaMinutes?.let { "~$it min" },
                            hospital.traumaLevel.takeIf { it <= 2 }?.let { "Trauma L$it" },
                        ).joinToString(" · "),
                        fontSize = 11.sp,
                        color = ResqPalette.muted,
                    )
                }
                Text(
                    "${hospital.availableBeds} beds · ${hospital.icuAvailable} ICU",
                    fontSize = 11.sp,
                    color = if (hospital.acceptsEmergency) ResqPalette.green else ResqPalette.red,
                )
            }
        }
        TextButton(onClick = onOpenHospitals) { Text("All hospitals near me", fontSize = 12.sp) }
    }

    val assigned = alerts.mapNotNull { it.assignedUnit }.distinctBy { it.badgeId }
    if (assigned.isNotEmpty()) {
        ResqCard {
            Text("Units on the road", fontWeight = FontWeight.SemiBold)
            assigned.forEach { unit ->
                Text(
                    "${unit.badgeId} · ${unit.name}" +
                        (unit.etaMinutes?.let { " · ~$it min" } ?: "") +
                        (unit.distanceKm?.let { " · ${it} km" } ?: ""),
                    fontSize = 12.sp,
                    color = ResqPalette.muted,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PoliceSection(alerts: List<AlertDto>) {
    val context = LocalContext.current
    val stations = alerts.mapNotNull { it.policeStation }.distinctBy { it.id }
    ResqCard(accent = ResqPalette.blue) {
        Text("Stations on these incidents", fontWeight = FontWeight.SemiBold)
        if (stations.isEmpty()) {
            Text(
                "No station attached yet — incidents get one as soon as coordinates arrive.",
                fontSize = 12.sp,
                color = ResqPalette.muted,
            )
        }
        stations.take(4).forEach { station ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(station.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        listOfNotNull(
                            station.zone.takeIf { it.isNotBlank() },
                            station.distanceKm?.let { "$it km" },
                        ).joinToString(" · "),
                        fontSize = 11.sp,
                        color = ResqPalette.muted,
                    )
                }
                TextButton(onClick = { dial(context, station.phone) }) {
                    Text("Call", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun HospitalSection(alerts: List<AlertDto>, hospitals: List<HospitalDto>, onOpenHospitals: () -> Unit) {
    val inbound = alerts.filter { it.hospital != null && it.isOpen }
    ResqCard(accent = ResqPalette.purple) {
        Text("Incoming casualties", fontWeight = FontWeight.SemiBold)
        Text(
            "Every accident already has a destination hospital and a casualty level once " +
                "responders triage it on scene.",
            fontSize = 11.sp,
            color = ResqPalette.muted,
        )
        Spacer(Modifier.height(6.dp))
        if (inbound.isEmpty()) {
            Text("No casualty is inbound right now.", fontSize = 12.sp, color = ResqPalette.muted)
        }
        inbound.take(4).forEach { alert ->
            Text(
                listOfNotNull(
                    alert.hospital?.name,
                    alert.casualtyLevel?.let { "Casualty $it" },
                    alert.status.replace('_', ' ').lowercase(),
                ).joinToString(" · "),
                fontSize = 12.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }

    ResqCard {
        Text("Beds across facilities", fontWeight = FontWeight.SemiBold)
        hospitals.sortedByDescending { it.availableBeds }.take(4).forEach { hospital ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(hospital.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Trauma L${hospital.traumaLevel} · ${hospital.type}",
                        fontSize = 11.sp,
                        color = ResqPalette.muted,
                    )
                }
                Text(
                    "${hospital.availableBeds}/${hospital.totalBeds} · ICU ${hospital.icuAvailable}",
                    fontSize = 11.sp,
                    color = if (hospital.availableBeds > 0) ResqPalette.green else ResqPalette.red,
                )
            }
        }
        TextButton(onClick = onOpenHospitals) { Text("Open hospital list", fontSize = 12.sp) }
    }
}

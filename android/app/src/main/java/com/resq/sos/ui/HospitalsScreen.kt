package com.resq.sos.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.data.HospitalDto
import com.resq.sos.data.ResqRepository
import com.resq.sos.domain.location.LocationProvider
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.launch

@Composable
fun HospitalsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hospitals by remember { mutableStateOf<List<HospitalDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        loading = true
        error = null
        val location = LocationProvider(context).currentLocation()
        if (location == null) {
            error = "Location unavailable. Turn on GPS (and grant location) to sort hospitals by distance."
            loading = false
            return
        }
        runCatching { ResqRepository(context).nearbyHospitals(location.latitude, location.longitude, 12) }
            .onSuccess { hospitals = it }
            .onFailure { error = it.message ?: "Could not reach the LIFE-LINK server" }
        loading = false
    }

    LaunchedEffect(Unit) { load() }

    ResqScaffold(
        title = "Hospital availability",
        onBack = onBack,
        actions = {
            IconButton(onClick = { scope.launch { load() } }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
        },
    ) { padding ->
        when {
            loading -> Column(
                Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(color = ResqPalette.red)
                Spacer(Modifier.height(12.dp))
                Text("Finding beds near you…", color = ResqPalette.muted, fontSize = 13.sp)
            }

            error != null -> Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error ?: "", color = ResqPalette.muted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { scope.launch { load() } }) { Text("Retry") }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        "Beds are reported by facilities through the responder console — treat them as indicative, and confirm by phone before transport.",
                        fontSize = 11.sp,
                        color = ResqPalette.muted,
                    )
                }
                items(hospitals) { hospital -> HospitalCard(hospital, context) }
            }
        }
    }
}

@Composable
private fun HospitalCard(hospital: HospitalDto, context: android.content.Context) {
    ResqCard(accent = if (hospital.acceptsEmergency) MaterialTheme.colorScheme.outline else ResqPalette.red) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(hospital.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "${hospital.type} · ${hospital.address}",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
            }
            if (hospital.traumaLevel <= 2) {
                Pill("Trauma L${hospital.traumaLevel}", ResqPalette.amber)
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hospital.distanceKm != null) {
                Pill("%.1f km".format(hospital.distanceKm), ResqPalette.blue)
            }
            if (hospital.etaMinutes != null) {
                Pill("~${hospital.etaMinutes} min", ResqPalette.blue)
            }
            Pill(
                "${hospital.availableBeds}/${hospital.totalBeds} beds",
                if (hospital.availableBeds > 0) ResqPalette.green else ResqPalette.red,
            )
            Pill(
                "${hospital.icuAvailable} ICU",
                if (hospital.icuAvailable > 0) ResqPalette.green else ResqPalette.red,
            )
        }

        if (hospital.specialties.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(hospital.specialties.joinToString(" · "), fontSize = 11.sp, color = ResqPalette.muted)
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${hospital.phone}")))
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Text("Call", fontSize = 13.sp)
            }
            Button(
                onClick = {
                    val uri = Uri.parse("geo:${hospital.lat},${hospital.lng}?q=${Uri.encode(hospital.name)}")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Text("Navigate", fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:108"))) }
            }) {
                Text("108", fontSize = 13.sp)
            }
        }
    }
}

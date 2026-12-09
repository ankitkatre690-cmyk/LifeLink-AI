package com.resq.sos.ui.home

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.data.CasualtyLevel
import com.resq.sos.ui.Pill
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.StatusDot
import com.resq.sos.ui.theme.ResqPalette

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenHospitals: () -> Unit,
    onOpenContacts: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenCitizen: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = LocalHapticFeedback.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.refresh() }

    ResqScaffold(
        title = "LIFE-LINK",
        actions = {
            IconButton(onClick = onOpenCitizen) {
                Icon(Icons.Filled.AccountCircle, contentDescription = "Citizen module")
            }
            IconButton(onClick = { viewModel.refresh() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatusDot(state.backendOnline)
                Text(
                    text = if (state.locationGranted) "GPS ready" else "GPS permission missing",
                    fontSize = 12.sp,
                    color = if (state.locationGranted) ResqPalette.green else ResqPalette.amber,
                )
            }

            if (state.lastError != null) {
                ResqCard(accent = ResqPalette.red) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = ResqPalette.red)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Delivery problem", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(state.lastError ?: "", fontSize = 12.sp, color = ResqPalette.muted)
                        }
                        TextButton(onClick = { viewModel.clearError() }) { Text("Dismiss") }
                    }
                }
            }

            if (state.pendingCount > 0) {
                ResqCard(accent = ResqPalette.amber) {
                    Text("${state.pendingCount} alert(s) waiting to upload", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("They were raised while offline and will upload when the server is reachable.", fontSize = 12.sp, color = ResqPalette.muted)
                    TextButton(onClick = { viewModel.refresh() }) { Text("Retry now") }
                }
            }

            // ── SOS ──────────────────────────────────────────
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(188.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFFFF6B6D), Color(0xFFB01E22)),
                            ),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.sendManualSos()
                                },
                            )
                        }
                        .semantics { contentDescription = "Send SOS. Press and hold." },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(34.dp),
                                color = Color.White,
                                strokeWidth = 3.dp,
                            )
                        } else {
                            Text("SOS", fontSize = 44.sp, fontWeight = FontWeight.Black, color = Color.White)
                            Text("hold to send", fontSize = 11.sp, color = Color(0xFFFFE0E1))
                        }
                    }
                }
            }
            Text(
                "Sends your live location to responders, police and your guardians.",
                fontSize = 12.sp,
                color = ResqPalette.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = onOpenCitizen,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Report medical, fire or assault emergency", fontSize = 13.sp)
            }

            state.message?.let { message ->
                LaunchedEffect(message) { viewModel.consumeMessage() }
                Text(message, fontSize = 12.sp, color = ResqPalette.green, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }

            // ── modules ──────────────────────────────────────
            ResqCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Crash detection", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Accelerometer + gyroscope watch for impact and stillness, then start a 20 s countdown you can cancel.",
                            fontSize = 12.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Switch(
                        checked = state.crashArmed,
                        onCheckedChange = { viewModel.setCrashArmed(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = ResqPalette.red),
                    )
                }
                if (!state.locationGranted) {
                    TextButton(onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                    }) { Text("Grant location access") }
                }
            }

            ResqCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Women safety mode", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Listens for \"help me\" / \"bachao\" / \"बचाओ\", plus a 5× shake SOS. Sends family + police your location.",
                            fontSize = 12.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Switch(
                        checked = state.womenArmed,
                        onCheckedChange = { viewModel.setWomenArmed(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = ResqPalette.purple),
                    )
                }
                if (!state.micGranted) {
                    TextButton(onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    }) { Text("Grant microphone access") }
                }
                if (!state.smsGranted) {
                    TextButton(onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.SEND_SMS))
                    }) { Text("Grant SMS fallback access") }
                }
            }

            // ── last alert ───────────────────────────────────
            val last = state.lastAlert
            if (last != null) {
                ResqCard(accent = ResqPalette.blue) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Your last alert", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(last.id, fontSize = 11.sp, color = ResqPalette.muted)
                        }
                        Pill(last.status.replace('_', ' '), ResqPalette.blue)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onOpenAlerts) { Text("View status") }
                        TextButton(onClick = { uriHandler.openUri(last.trackUrl) }) { Text("Family link") }
                    }
                }
            }

            // ── guardians + quick links ──────────────────────
            ResqCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Guardians", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (state.guardians.isEmpty()) "No guardians yet — they receive the SMS fallback"
                            else state.guardians.joinToString { it.name },
                            fontSize = 12.sp,
                            color = if (state.guardians.isEmpty()) ResqPalette.amber else ResqPalette.muted,
                        )
                    }
                    IconButton(onClick = onOpenContacts) {
                        Icon(Icons.Filled.Person, contentDescription = "Guardians")
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onOpenHospitals,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hospitals", fontSize = 13.sp)
                    }
                    Button(
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:112"))) }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Text("Call 112", fontSize = 13.sp)
                    }
                }
            }

            Text(
                "Casualty level is verified by the responder on scene (P1–P4). " +
                    "Hospital bed counts come from the LIFE-LINK server, not a live hospital feed.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
    }
}

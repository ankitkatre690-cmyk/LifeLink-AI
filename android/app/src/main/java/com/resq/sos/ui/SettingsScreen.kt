package com.resq.sos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.ResqRepository
import com.resq.sos.data.Role
import com.resq.sos.domain.PendingAlerts
import com.resq.sos.domain.crash.CrashMonitorService
import com.resq.sos.domain.voice.WomenSafetyService
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit, onSwitchRole: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()

    var baseUrl by remember { mutableStateOf(prefs.baseUrl) }
    var name by remember { mutableStateOf(prefs.victimName) }
    var phone by remember { mutableStateOf(prefs.victimPhone) }
    var language by remember { mutableStateOf(prefs.voiceLanguage) }
    var countdown by remember { mutableFloatStateOf(prefs.countdownSeconds.toFloat()) }
    var threshold by remember { mutableFloatStateOf(prefs.impactThresholdG) }
    var offlineVoice by remember { mutableStateOf(prefs.voiceOfflineOnly) }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    fun save() {
        prefs.baseUrl = baseUrl
        prefs.victimName = name
        prefs.victimPhone = phone
        prefs.voiceLanguage = language
        prefs.countdownSeconds = countdown.toInt()
        prefs.impactThresholdG = threshold
        prefs.voiceOfflineOnly = offlineVoice
        status = "Saved. Toggle the monitoring modules off and on to apply sensor changes."
    }

    ResqScaffold(title = "Settings", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ResqCard(accent = ResqPalette.blue) {
                Text("Role & access", fontWeight = FontWeight.SemiBold)
                val session = remember { prefs.session }
                Text(
                    if (session != null) {
                        "${session.name} · ${session.badgeId} · ${Role.fromWire(session.role).label}"
                    } else {
                        "Citizen — anonymous, alerts keyed to this device"
                    },
                    fontSize = 12.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = {
                    prefs.clearAccess()
                    onSwitchRole()
                }) { Text("Switch role / sign out") }
            }

            ResqCard {
                Text("Backend", fontWeight = FontWeight.SemiBold)
                Text(
                    "Use 10.0.2.2:8090 for the emulator. For a phone on the same Wi-Fi use your laptop's IP, " +
                        "or `adb reverse tcp:8090 tcp:8090` and keep 10.0.2.2/127.0.0.1.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Server URL") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        save()
                        working = true
                        scope.launch {
                            status = runCatching { ResqRepository(context).health() }.fold(
                                onSuccess = { "Connected to ${it.service} · uptime ${it.uptimeSeconds}s" },
                                onFailure = { "Failed: ${it.message ?: "unreachable"}" },
                            )
                            working = false
                        }
                    }, enabled = !working) { Text("Save & test") }

                    TextButton(onClick = {
                        working = true
                        scope.launch {
                            val uploaded = PendingAlerts.flush(prefs, ResqRepository(context))
                            status = if (uploaded > 0) "Uploaded $uploaded queued alert(s)"
                            else "No queued alerts uploaded (${prefs.pendingAlerts().size} still pending)"
                            working = false
                        }
                    }) { Text("Retry queue") }
                }
            }

            ResqCard {
                Text("Your identity for alerts", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = { Text("Name shown to responders") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.take(16) },
                    label = { Text("Your phone number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ResqCard {
                Text("Crash detection tuning", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Countdown before the SOS is sent: ${countdown.toInt()} s",
                    fontSize = 13.sp,
                )
                Slider(
                    value = countdown,
                    onValueChange = { countdown = it },
                    valueRange = 5f..60f,
                )
                Text(
                    "Impact threshold: %.1f g linear acceleration".format(threshold),
                    fontSize = 13.sp,
                )
                Slider(
                    value = threshold,
                    onValueChange = { threshold = it },
                    valueRange = 1.8f..5.0f,
                )
                Text(
                    "Lower = more sensitive. A pothole should not trigger it: the detector also " +
                        "requires a quiet impact follow-up and a free-fall / rotation signature.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "False alarm? Press the power button 3 times during the countdown, or within " +
                        "10 minutes after the SOS went out, to cancel it — this works even when the " +
                        "screen is cracked and cannot be touched.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
            }

            ResqCard {
                Text("Women safety voice", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it.take(10) },
                    label = { Text("Recognition language (en-IN, hi-IN, mr-IN)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Require on-device recognition", fontSize = 13.sp)
                        Text(
                            "Offline only: private, but needs the language pack downloaded. " +
                                "Leave off for faster, more accurate results.",
                            fontSize = 11.sp,
                            color = ResqPalette.muted,
                        )
                    }
                    Switch(checked = offlineVoice, onCheckedChange = { offlineVoice = it })
                }
            }

            ResqCard {
                Text("Diagnostics", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                LabelValue("Device id", prefs.deviceId)
                Spacer(Modifier.height(6.dp))
                LabelValue("Queued alerts", prefs.pendingAlerts().size.toString())
                LinkRow("Emergency numbers", "112 (all) · 100 police · 108 ambulance · 1091 women helpline")
            }

            ResqCard(accent = ResqPalette.amber) {
                Text("Demo tools", fontWeight = FontWeight.SemiBold)
                Text(
                    "For a viva or rehearsal: these run the real detection -> alert pipeline with a synthetic trigger, " +
                        "so you do not have to crash a bike to show it working.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching { CrashMonitorService.simulate(context) }
                        status = "Countdown started — cancel it or let it send"
                    }) { Text("Simulate crash") }
                    Button(onClick = {
                        runCatching { WomenSafetyService.simulate(context) }
                        status = "Simulated keyword alert being sent"
                    }) { Text("Simulate keyword") }
                }
            }

            if (status != null) {
                Text(status ?: "", fontSize = 12.sp, color = ResqPalette.green)
            }

            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save settings") }

            Text(
                "LIFE-LINK is a student prototype. Sensor detection can miss or misread a real crash — " +
                    "always call 112 yourself in an emergency. Facility data is a seeded demo dataset.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun LinkRow(label: String, value: String) {
    Column {
        Text(label.uppercase(), fontSize = 10.sp, color = ResqPalette.muted)
        Text(value, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

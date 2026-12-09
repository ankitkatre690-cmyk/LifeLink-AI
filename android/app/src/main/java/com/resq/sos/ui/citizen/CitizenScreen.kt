package com.resq.sos.ui.citizen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.resq.sos.data.AlertDto
import com.resq.sos.data.AlertKind
import com.resq.sos.data.CasualtyLevel
import com.resq.sos.data.EmergencyTypes
import com.resq.sos.data.MedicalProfile
import com.resq.sos.ui.Pill
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.StatusDot
import com.resq.sos.ui.theme.ResqPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val BLOOD_GROUPS = listOf("A+", "A-", "B+", "B-", "O+", "O-", "AB+", "AB-")
private val GENDERS = listOf("Female", "Male", "Other", "Prefer not to say")

/**
 * Citizen module: the app as used by an ordinary member of the public who may be the
 * one injured. It answers three questions — "who am I to the responders", "send help
 * now for anything", and "what happened to my reports".
 */
@Composable
fun CitizenScreen(onBack: () -> Unit) {
    val viewModel: CitizenViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var selectedKind by remember { mutableStateOf(AlertKind.ACCIDENT) }
    var note by remember { mutableStateOf("") }

    var name by remember { mutableStateOf(state.name) }
    var phone by remember { mutableStateOf(state.phone) }
    var bloodGroup by remember { mutableStateOf(state.profile.bloodGroup) }
    var ageText by remember { mutableStateOf(state.profile.age?.toString() ?: "") }
    var gender by remember { mutableStateOf(state.profile.gender) }
    var conditions by remember { mutableStateOf(state.profile.conditions) }
    var allergies by remember { mutableStateOf(state.profile.allergies) }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(4_500)
            viewModel.consumeMessage()
        }
    }

    ResqScaffold(
        title = "Citizen",
        onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel.refresh() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (state.name.isBlank()) "Citizen account" else state.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
                StatusDot(state.backendOnline)
            }

            state.message?.let { Text(it, fontSize = 12.sp, color = ResqPalette.green) }
            state.error?.let {
                ResqCard(accent = ResqPalette.red) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Something went wrong", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(it, fontSize = 12.sp, color = ResqPalette.muted)
                        }
                        TextButton(onClick = { viewModel.clearError() }) { Text("Dismiss") }
                    }
                }
            }

            // ── report any emergency ─────────────────────────
            ResqCard(accent = ResqPalette.red) {
                Text("Report an emergency", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "For anything that is not a crash: chest pain, fire, assault, someone collapsing. " +
                        "Responders get your location and medical profile immediately.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EmergencyTypes.reportable.forEach { (kind, label) ->
                        ChoiceChip(
                            label = label,
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text("What is happening? (optional)") },
                    placeholder = { Text("e.g. Chest pain, conscious, ground floor") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.report(selectedKind, note) },
                    enabled = !state.reporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (state.reporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Sending…")
                    } else {
                        Text("Send ${EmergencyTypes.label(selectedKind.name).lowercase()} alert", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { dial(context, "112") }) { Text("Call 112") }
                    TextButton(onClick = { dial(context, "108") }) { Text("Ambulance 108") }
                    TextButton(onClick = { dial(context, "100") }) { Text("Police 100") }
                }
            }

            // ── my emergency history ─────────────────────────
            ResqCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("My emergencies", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (state.loadingAlerts) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("${state.myAlerts.size}", fontSize = 12.sp, color = ResqPalette.muted)
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (state.myAlerts.isEmpty()) {
                    Text(
                        "Nothing raised from this phone yet. Your reports will appear here with the responder's status.",
                        fontSize = 12.sp,
                        color = ResqPalette.muted,
                    )
                } else {
                    state.myAlerts.take(8).forEach { alert ->
                        CitizenAlertRow(
                            alert = alert,
                            onCancel = { viewModel.cancelAlert(alert) },
                            onShare = { shareTrackingLink(context, alert.trackUrl) },
                        )
                    }
                }
            }

            // ── medical profile ──────────────────────────────
            ResqCard {
                Text("Your safety profile", fontWeight = FontWeight.SemiBold)
                Text(
                    "Attached to every alert so a responder knows your blood group and allergies " +
                        "before they reach you. Stored on this phone.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = { Text("Full name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.take(16) },
                        label = { Text("Phone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { value -> ageText = value.filter { it.isDigit() }.take(3) },
                        label = { Text("Age") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        modifier = Modifier.width(96.dp),
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text("Blood group", fontSize = 11.sp, color = ResqPalette.muted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BLOOD_GROUPS.forEach { group ->
                        ChoiceChip(
                            label = group,
                            selected = bloodGroup == group,
                            onClick = { bloodGroup = if (bloodGroup == group) "" else group },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Gender", fontSize = 11.sp, color = ResqPalette.muted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GENDERS.forEach { option ->
                        ChoiceChip(
                            label = option,
                            selected = gender == option,
                            onClick = { gender = if (gender == option) "" else option },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = conditions,
                    onValueChange = { conditions = it.take(120) },
                    label = { Text("Medical conditions") },
                    placeholder = { Text("Asthma, diabetes, heart condition…") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = allergies,
                    onValueChange = { allergies = it.take(120) },
                    label = { Text("Allergies") },
                    placeholder = { Text("Penicillin, sulphonamides…") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.saveProfile(
                            name = name,
                            phone = phone,
                            profile = MedicalProfile(
                                bloodGroup = bloodGroup,
                                age = ageText.toIntOrNull(),
                                gender = gender,
                                conditions = conditions.trim(),
                                allergies = allergies.trim(),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save profile") }
            }

            // ── what to do while waiting ─────────────────────
            ResqCard {
                Text("While you wait for help", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                GuidanceLine("112", "Single emergency number — police, fire, ambulance")
                GuidanceLine("108", "Ambulance / medical transport")
                GuidanceLine("100", "Police control room")
                GuidanceLine("1091", "Women helpline")
                GuidanceLine("1098", "Child helpline")
                Spacer(Modifier.height(10.dp))
                Text(
                    "Keep the person still and warm. Do not move someone with a suspected spine injury. " +
                        "Press firmly on bleeding with a clean cloth. Do not give food or water. " +
                        "Stay on the line with the dispatcher and keep this app open so your location stays live.",
                    fontSize = 11.5.sp,
                    color = ResqPalette.muted,
                )
            }

            Text(
                "The citizen module reports to the same responder console used by crash and women-safety alerts. " +
                    "It is a prototype: in a real emergency call 112 as well.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun GuidanceLine(number: String, description: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(number, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(56.dp))
        Text(description, fontSize = 12.sp, color = ResqPalette.muted)
    }
}

@Composable
private fun CitizenAlertRow(alert: AlertDto, onCancel: () -> Unit, onShare: () -> Unit) {
    val time = remember(alert.createdAt) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(alert.createdAt))
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(EmergencyTypes.label(alert.kind), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Text(
                    listOfNotNull(time, alert.hospital?.name, alert.casualtyLevel?.let { CasualtyLevel.label(it) })
                        .joinToString(" · "),
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
            }
            Pill(alert.status.replace('_', ' '), statusColor(alert.status))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onShare) { Text("Share live link", fontSize = 12.sp) }
            if (alert.isOpen) {
                TextButton(onClick = onCancel) { Text("I am safe", fontSize = 12.sp, color = ResqPalette.green) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) ResqPalette.red else MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier = Modifier.height(36.dp),
    ) {
        Text(label, fontSize = 12.sp)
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

private fun dial(context: android.content.Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
}

private fun shareTrackingLink(context: android.content.Context, url: String) {
    if (url.isBlank()) return
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "Track this LIFE-LINK emergency live: $url")
    }
    runCatching { context.startActivity(Intent.createChooser(share, "Share live link")) }
}

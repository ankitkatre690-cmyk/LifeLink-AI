package com.resq.sos.ui.auth

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.ResqRepository
import com.resq.sos.data.Role
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.launch

/**
 * Sign-in page: staff enter the badge, citizens and family members the id they chose on
 * the registration page — both with their PIN. Someone with no account can still continue
 * as an anonymous citizen on the device id.
 */
@Composable
fun LoginScreen(
    onSignedIn: (Role) -> Unit,
    onCreateAccount: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val repo = remember { ResqRepository(context) }
    val scope = rememberCoroutineScope()

    var signInRole by remember { mutableStateOf(Role.CITIZEN) }
    var badge by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun continueAsCitizen() {
        prefs.session = null
        prefs.role = Role.CITIZEN
        onSignedIn(Role.CITIZEN)
    }

    fun signIn() {
        if (badge.isBlank() || pin.isBlank()) {
            error = "Enter your login id and PIN."
            return
        }
        busy = true
        error = null
        scope.launch {
            runCatching { repo.login(badge.trim().uppercase(), pin.trim()) }
                .onSuccess { res ->
                    val actual = Role.fromWire(res.responder.role)
                    // one account belongs to one dashboard: refuse a mismatched role
                    if (actual != signInRole) {
                        busy = false
                        error = "That is a ${actual.label} account. Choose “${actual.label}” above to open its dashboard."
                        return@onSuccess
                    }
                    val role = acceptSession(prefs, res)
                    busy = false
                    onSignedIn(role)
                }
                .onFailure {
                    error = serverMessage(it)
                    busy = false
                }
        }
    }

    ResqScaffold(title = "LIFE-LINK") { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("Sign in", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pick your role to open its own dashboard, then use the login id and PIN " +
                        "created for that account.",
                    fontSize = 12.sp,
                    color = ResqPalette.muted,
                )
            }

            ResqCard(accent = ResqPalette.blue) {
                Text("I am a", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Role.entries.forEach { option ->
                        FilterChip(
                            selected = signInRole == option,
                            onClick = {
                                signInRole = option
                                error = null
                            },
                            label = { Text(option.label, fontSize = 12.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(signInRole.hint, fontSize = 11.sp, color = ResqPalette.muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = badge,
                    onValueChange = { badge = it.take(20).uppercase() },
                    label = { Text(if (signInRole.isStaff) "Badge number" else "Login id (phone number)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { signIn() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (busy) "Signing in…" else "Open my dashboard")
                }
                TextButton(
                    onClick = onCreateAccount,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("New to LIFE-LINK? Create an account")
                }
            }

            error?.let { AuthError(it) }

            ResqCard(accent = ResqPalette.green) {
                Text("Using this phone as a citizen?", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "No account needed. Alerts stay tied to this phone's device id and your " +
                        "medical profile stays on the device. Create an account instead if you " +
                        "want to press SOS from an account and let your family follow you.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
                Spacer(Modifier.height(10.dp))
                TextButton(
                    onClick = { continueAsCitizen() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Continue without an account")
                }
            }

            Text(
                when (signInRole) {
                    Role.AMBULANCE -> "Demo ambulance — RSP-101, PIN 4321"
                    Role.POLICE -> "Demo police — POL-201, PIN 4321"
                    Role.HOSPITAL_ADMIN -> "Demo hospital desk — ADM-301, PIN 4321"
                    Role.CITIZEN, Role.FAMILY ->
                        "No demo citizen or family login — create an account below, or continue without one."
                },
                fontSize = 11.sp,
                color = ResqPalette.muted,
            )
            Text(
                "Staff sessions last 12 hours. Switching roles signs this device out of the queue.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
    }
}

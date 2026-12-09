package com.resq.sos.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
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
import com.resq.sos.data.RegisterRequest
import com.resq.sos.data.ResqRepository
import com.resq.sos.data.Role
import com.resq.sos.ui.ResqCard
import com.resq.sos.ui.ResqScaffold
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.coroutines.launch

/**
 * Registration page: a person picks how they use LIFE-LINK — citizen, family member, or one of
 * the dispatch roles — and sets the login id and PIN that work everywhere (this app and
 * the web console). Citizen and family accounts receive accident alerts; staff get a queue.
 */
@Composable
fun RegisterScreen(
    onRegistered: (Role) -> Unit,
    onBackToSignIn: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val repo = remember { ResqRepository(context) }
    val scope = rememberCoroutineScope()

    var role by remember { mutableStateOf(registrationRoles.first()) }
    var badge by remember { mutableStateOf("") }
    var watchPhone by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var station by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun createAccount() {
        if (badge.isBlank() || name.isBlank() || pin.isBlank()) {
            error = "Badge number, full name and PIN are all required."
            return
        }
        if (pin.length < 4) {
            error = "Choose a PIN of 4–6 digits."
            return
        }
        if (pin != pinConfirm) {
            error = "The two PINs do not match."
            return
        }
        if (role == Role.FAMILY && watchPhone.filter(Char::isDigit).length < 10) {
            error = "Enter the 10-digit phone number of the person you want alerts about."
            return
        }
        val wanted = role
        busy = true
        error = null
        scope.launch {
            runCatching {
                repo.register(
                    RegisterRequest(
                        badgeId = badge.trim().uppercase(),
                        pin = pin.trim(),
                        name = name.trim(),
                        role = wanted.wire,
                        station = station.trim(),
                        phone = phone.trim(),
                        watches = if (wanted == Role.FAMILY) watchPhone.filter(Char::isDigit) else "",
                    ),
                )
            }
                .onSuccess { res ->
                    val created = acceptSession(prefs, res)
                    busy = false
                    onRegistered(created)
                }
                .onFailure {
                    error = serverMessage(it)
                    busy = false
                }
        }
    }

    ResqScaffold(title = "Create account", onBack = onBackToSignIn) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("Create your account", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pick how you use LIFE-LINK. The id and PIN you set here are what you sign in " +
                        "with from now on — on this phone and in the web console.",
                    fontSize = 12.sp,
                    color = ResqPalette.muted,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                registrationRoles.forEach { option ->
                    RoleOption(
                        role = option,
                        selected = role == option,
                        onClick = {
                            role = option
                            error = null
                        },
                    )
                }
            }

            ResqCard(accent = ResqPalette.blue) {
                OutlinedTextField(
                    value = badge,
                    onValueChange = { badge = it.take(20).uppercase() },
                    label = { Text(if (role.isStaff) "Badge number" else "Phone number or login id") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text(if (role.isStaff) "Full name on the badge" else "Full name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = station,
                    onValueChange = { station = it.take(80) },
                    label = { Text(if (role.isStaff) "Station / unit (optional)" else "Area / locality (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (role == Role.FAMILY) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = watchPhone,
                        onValueChange = { watchPhone = it.filter(Char::isDigit).take(10) },
                        label = { Text("Whose accidents should reach you? (10-digit phone)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.take(20) },
                    label = { Text(if (role.isStaff) "Duty phone (optional)" else "Your phone (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text("Choose a PIN (4–6 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pinConfirm,
                    onValueChange = { pinConfirm = it.filter(Char::isDigit).take(6) },
                    label = { Text("Confirm PIN") },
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
                    onClick = { createAccount() },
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
                    Text(if (busy) "Creating account…" else "Create account")
                }
                TextButton(
                    onClick = onBackToSignIn,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Already have a badge? Sign in")
                }
            }

            error?.let { AuthError(it) }

            Text(
                "An account id can only be registered once. Ambulance, police and hospital " +
                    "desk accounts each open a different queue.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
            )
            Text(
                "Citizen is for the person in the accident: press SOS and dispatch sends help, " +
                    "and the family watching your number is notified too. A family account follows " +
                    "one person's accidents. You can still report an emergency without an account.",
                fontSize = 11.sp,
                color = ResqPalette.muted,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
    }
}

@Composable
private fun RoleOption(role: Role, selected: Boolean, onClick: () -> Unit) {
    val accent = when (role) {
        Role.AMBULANCE -> ResqPalette.red
        Role.POLICE -> ResqPalette.blue
        Role.HOSPITAL_ADMIN -> ResqPalette.purple
        Role.CITIZEN, Role.FAMILY -> ResqPalette.green
    }
    ResqCard(
        modifier = Modifier.clickable(onClick = onClick),
        accent = if (selected) accent else MaterialTheme.colorScheme.outline,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    role.label.take(1),
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(role.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(role.hint, fontSize = 11.sp, color = ResqPalette.muted)
            }
            if (selected) {
                Text("SELECTED", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent)
            }
        }
    }
}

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.Guardian
import com.resq.sos.ui.theme.ResqPalette

@Composable
fun ContactsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    var guardians by remember { mutableStateOf(prefs.guardians) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun addGuardian() {
        val clean = phone.filter { it.isDigit() || it == '+' }
        if (clean.length < 8) {
            error = "Enter a full phone number with country code, e.g. +919800000002"
            return
        }
        if (guardians.any { it.phone == clean }) {
            error = "That number is already a guardian"
            return
        }
        val label = name.trim().ifBlank { "Guardian ${guardians.size + 1}" }
        val updated = guardians + Guardian(label, clean)
        guardians = updated
        prefs.guardians = updated
        name = ""
        phone = ""
        error = null
    }

    ResqScaffold(title = "Guardians", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ResqCard {
                    Text("Add a guardian", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Guardians get the alert SMS (with a map link) even when mobile data is down, and can follow the live tracking page.",
                        fontSize = 11.sp,
                        color = ResqPalette.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.take(16) },
                        label = { Text("Phone (+91…)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error ?: "", fontSize = 12.sp, color = ResqPalette.red)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { addGuardian() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Add guardian")
                    }
                }
            }

            if (guardians.isEmpty()) {
                item {
                    Text(
                        "No guardians yet. The SOS still reaches responders, but nobody gets the SMS fallback.",
                        fontSize = 12.sp,
                        color = ResqPalette.amber,
                    )
                }
            }

            items(guardians, key = { it.phone }) { guardian ->
                ResqCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(guardian.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(guardian.phone, fontSize = 12.sp, color = ResqPalette.muted)
                        }
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${guardian.phone}")))
                            }
                        }) { Text("Call") }
                        IconButton(onClick = {
                            val updated = guardians - guardian
                            guardians = updated
                            prefs.guardians = updated
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove", tint = ResqPalette.red)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(20.dp))
                Text(
                    "Tip: add at least two guardians — a parent and a friend who is usually reachable.",
                    fontSize = 11.sp,
                    color = ResqPalette.muted,
                )
            }
        }
    }
}

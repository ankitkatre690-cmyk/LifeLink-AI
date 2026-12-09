package com.resq.sos.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resq.sos.core.Prefs
import com.resq.sos.data.LoginResponse
import com.resq.sos.data.Role
import com.resq.sos.data.StaffSession
import com.resq.sos.data.Wire
import com.resq.sos.ui.theme.ResqPalette
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

/** Roles a new account may be created for: civilian (citizen, family) and dispatch alike. */
internal val registrationRoles: List<Role> = Role.entries

/** Persists the session both sign-in and registration return, and reports its role. */
internal fun acceptSession(prefs: Prefs, res: LoginResponse): Role {
    val role = Role.fromWire(res.responder.role)
    prefs.session = StaffSession(
        token = res.token,
        badgeId = res.responder.badgeId,
        name = res.responder.name,
        role = res.responder.role,
        station = res.responder.station,
    )
    prefs.role = role
    return role
}

/** The server answers validation, auth and duplicate-badge errors with `{ "error": "…" }`. */
internal fun serverMessage(error: Throwable): String {
    if (error is HttpException) {
        val body = runCatching { error.response()?.errorBody()?.string() }.getOrNull()
        val fromServer = body?.let {
            runCatching { Wire.parseToJsonElement(it).jsonObject["error"]?.jsonPrimitive?.content }
                .getOrNull()
        }
        if (!fromServer.isNullOrBlank()) return fromServer
    }
    return error.message?.take(160) ?: "Could not reach the LIFE-LINK server."
}

@Composable
internal fun AuthError(message: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(ResqPalette.red.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Text(message, fontSize = 12.sp, color = ResqPalette.red)
    }
}

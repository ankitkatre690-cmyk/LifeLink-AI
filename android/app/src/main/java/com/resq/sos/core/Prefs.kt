package com.resq.sos.core

import android.content.Context
import com.resq.sos.BuildConfig
import com.resq.sos.data.AlertRequest
import com.resq.sos.data.Guardian
import com.resq.sos.data.LastAlert
import com.resq.sos.data.MedicalProfile
import com.resq.sos.data.PendingAlert
import com.resq.sos.data.Role
import com.resq.sos.data.StaffSession
import com.resq.sos.data.Wire
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * All app state that must survive process death. Deliberately small: settings,
 * the guardian list, the last raised alert and an offline alert queue.
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("resq.prefs", Context.MODE_PRIVATE)

    var deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString(KEY_DEVICE_ID, it).apply()
        }
        set(value) = sp.edit().putString(KEY_DEVICE_ID, value).apply()

    /** Backend origin, e.g. http://192.168.1.7:8090 */
    var baseUrl: String
        get() = sp.getString(KEY_BASE_URL, BuildConfig.DEFAULT_BASE_URL) ?: BuildConfig.DEFAULT_BASE_URL
        set(value) = sp.edit().putString(KEY_BASE_URL, value.trim()).apply()

    var victimName: String
        get() = sp.getString(KEY_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_NAME, value.trim()).apply()

    var victimPhone: String
        get() = sp.getString(KEY_PHONE, "") ?: ""
        set(value) = sp.edit().putString(KEY_PHONE, value.trim()).apply()

    /** Seconds the user has to cancel a false crash alarm. */
    var countdownSeconds: Int
        get() = sp.getInt(KEY_COUNTDOWN, 20)
        set(value) = sp.edit().putInt(KEY_COUNTDOWN, value.coerceIn(5, 60)).apply()

    /** Linear-acceleration threshold in g that counts as an impact. */
    var impactThresholdG: Float
        get() = sp.getFloat(KEY_IMPACT_G, 2.7f)
        set(value) = sp.edit().putFloat(KEY_IMPACT_G, value.coerceIn(1.8f, 5.0f)).apply()

    var crashArmed: Boolean
        get() = sp.getBoolean(KEY_CRASH_ARMED, false)
        set(value) = sp.edit().putBoolean(KEY_CRASH_ARMED, value).apply()

    var womenArmed: Boolean
        get() = sp.getBoolean(KEY_WOMEN_ARMED, false)
        set(value) = sp.edit().putBoolean(KEY_WOMEN_ARMED, value).apply()

    /** BCP-47 tag for speech recognition, e.g. en-IN or hi-IN. */
    var voiceLanguage: String
        get() = sp.getString(KEY_VOICE_LANG, "en-IN") ?: "en-IN"
        set(value) = sp.edit().putString(KEY_VOICE_LANG, value.trim().ifBlank { "en-IN" }).apply()

    var voiceOfflineOnly: Boolean
        get() = sp.getBoolean(KEY_VOICE_OFFLINE, false)
        set(value) = sp.edit().putBoolean(KEY_VOICE_OFFLINE, value).apply()

    var guardians: List<Guardian>
        get() = sp.getString(KEY_GUARDIANS, null)?.let {
            runCatching { Wire.decodeFromString<List<Guardian>>(it) }.getOrDefault(emptyList())
        } ?: emptyList()
        set(value) = sp.edit().putString(KEY_GUARDIANS, Wire.encodeToString(value)).apply()

    var medicalProfile: MedicalProfile
        get() = sp.getString(KEY_MEDICAL, null)?.let {
            runCatching { Wire.decodeFromString<MedicalProfile>(it) }.getOrNull()
        } ?: MedicalProfile()
        set(value) = sp.edit().putString(KEY_MEDICAL, Wire.encodeToString(value)).apply()

    var lastAlert: LastAlert?
        get() = sp.getString(KEY_LAST_ALERT, null)?.let {
            runCatching { Wire.decodeFromString<LastAlert>(it) }.getOrNull()
        }
        set(value) {
            if (value == null) sp.edit().remove(KEY_LAST_ALERT).apply()
            else sp.edit().putString(KEY_LAST_ALERT, Wire.encodeToString(value)).apply()
        }

    /** Alerts raised while offline; retried by [PendingAlerts]. */
    fun pendingAlerts(): List<PendingAlert> =
        sp.getString(KEY_PENDING, null)?.let {
            runCatching { Wire.decodeFromString<List<PendingAlert>>(it) }.getOrDefault(emptyList())
        } ?: emptyList()

    fun enqueuePending(alert: PendingAlert) {
        val list = pendingAlerts().toMutableList().apply { add(alert) }
        sp.edit().putString(KEY_PENDING, Wire.encodeToString(list.takeLast(10))).apply()
    }

    fun setPending(list: List<PendingAlert>) {
        sp.edit().putString(KEY_PENDING, Wire.encodeToString(list)).apply()
    }

    var lastDispatchError: String?
        get() = sp.getString(KEY_LAST_ERROR, null)
        set(value) = sp.edit().putString(KEY_LAST_ERROR, value).apply()

    /** Which role this phone has chosen. Cleared by "Switch role". */
    var role: Role
        get() = Role.fromWire(sp.getString(KEY_ROLE, null))
        set(value) = sp.edit().putString(KEY_ROLE, value.wire).apply()

    val hasChosenRole: Boolean get() = sp.contains(KEY_ROLE)

    /** Staff sign-in; null for citizens and for signed-out staff. */
    var session: StaffSession?
        get() = sp.getString(KEY_SESSION, null)?.let {
            runCatching { Wire.decodeFromString<StaffSession>(it) }.getOrNull()
        }
        set(value) {
            if (value == null) sp.edit().remove(KEY_SESSION).apply()
            else sp.edit().putString(KEY_SESSION, Wire.encodeToString(value)).apply()
        }

    /** Forget the role choice and any staff token ("Switch role"). */
    fun clearAccess() = sp.edit().remove(KEY_ROLE).remove(KEY_SESSION).apply()

    fun pendingRequest(request: AlertRequest): PendingAlert = PendingAlert(request = request, createdAt = System.currentTimeMillis())

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_BASE_URL = "base_url"
        const val KEY_NAME = "victim_name"
        const val KEY_PHONE = "victim_phone"
        const val KEY_COUNTDOWN = "countdown_seconds"
        const val KEY_IMPACT_G = "impact_threshold_g"
        const val KEY_CRASH_ARMED = "crash_armed"
        const val KEY_WOMEN_ARMED = "women_armed"
        const val KEY_VOICE_LANG = "voice_lang"
        const val KEY_VOICE_OFFLINE = "voice_offline"
        const val KEY_GUARDIANS = "guardians"
        const val KEY_LAST_ALERT = "last_alert"
        const val KEY_MEDICAL = "medical_profile"
        const val KEY_PENDING = "pending_alerts"
        const val KEY_LAST_ERROR = "last_dispatch_error"
        const val KEY_ROLE = "role"
        const val KEY_SESSION = "staff_session"
    }
}

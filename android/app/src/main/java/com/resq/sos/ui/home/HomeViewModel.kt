package com.resq.sos.ui.home

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.resq.sos.container
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertKind
import com.resq.sos.data.AlertSource
import com.resq.sos.data.Guardian
import com.resq.sos.data.LastAlert
import com.resq.sos.domain.crash.CrashMonitorService
import com.resq.sos.domain.voice.WomenSafetyService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeUiState(
    val crashArmed: Boolean = false,
    val womenArmed: Boolean = false,
    val backendOnline: Boolean? = null,
    val guardians: List<Guardian> = emptyList(),
    val lastAlert: LastAlert? = null,
    val pendingCount: Int = 0,
    val lastError: String? = null,
    val sending: Boolean = false,
    val message: String? = null,
    val locationGranted: Boolean = false,
    val smsGranted: Boolean = false,
    val micGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = Prefs(application)
    private val repository = application.container.repository
    private val dispatcher = application.container.dispatcher

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = readState()
        viewModelScope.launch {
            val online = runCatching { repository.health().ok }.getOrDefault(false)
            _state.value = _state.value.copy(backendOnline = online, pendingCount = prefs.pendingAlerts().size)
        }
    }

    fun setCrashArmed(armed: Boolean) {
        prefs.crashArmed = armed
        if (armed) CrashMonitorService.start(getApplication()) else CrashMonitorService.stop(getApplication())
        _state.value = _state.value.copy(
            crashArmed = armed,
            message = if (armed) "Crash detection armed — keep the phone with you" else "Crash detection off",
        )
    }

    fun setWomenArmed(armed: Boolean) {
        val app = getApplication<Application>()
        if (armed && !_state.value.micGranted) {
            _state.value = _state.value.copy(message = "Microphone permission is required for women safety mode")
            return
        }
        prefs.womenArmed = armed
        if (armed) WomenSafetyService.start(app) else WomenSafetyService.stop(app)
        _state.value = _state.value.copy(
            womenArmed = armed,
            message = if (armed) "Women safety armed — say \"help me\" or shake the phone 5 times" else "Women safety off",
        )
    }

    /** Panic button. Long-pressed to avoid pocket triggers, so it sends immediately. */
    fun sendManualSos() {
        if (_state.value.sending) return
        _state.value = _state.value.copy(sending = true)
        viewModelScope.launch {
            val kind = if (_state.value.womenArmed) AlertKind.WOMEN_SAFETY else AlertKind.ACCIDENT
            val outcome = dispatcher.dispatch(
                kind = kind,
                source = AlertSource.MANUAL,
                note = "Manual SOS from the app",
            )
            _state.value = _state.value.copy(
                sending = false,
                lastAlert = prefs.lastAlert,
                pendingCount = prefs.pendingAlerts().size,
                lastError = outcome.error,
                message = when {
                    outcome.delivered && outcome.smsSent > 0 -> "SOS sent · ${outcome.smsSent} guardian SMS delivered"
                    outcome.delivered -> "SOS sent to responders with your live location"
                    outcome.queued -> "No data — guardians got an SMS, alert queued"
                    else -> "Could not send. Call 112."
                },
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun clearError() {
        prefs.lastDispatchError = null
        _state.value = _state.value.copy(lastError = null)
    }

    private fun readState(): HomeUiState {
        val context = getApplication<Application>()
        fun granted(permission: String) =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        return HomeUiState(
            crashArmed = prefs.crashArmed,
            womenArmed = prefs.womenArmed,
            guardians = prefs.guardians,
            lastAlert = prefs.lastAlert,
            pendingCount = prefs.pendingAlerts().size,
            lastError = prefs.lastDispatchError,
            locationGranted = granted(Manifest.permission.ACCESS_FINE_LOCATION),
            smsGranted = granted(Manifest.permission.SEND_SMS),
            micGranted = granted(Manifest.permission.RECORD_AUDIO),
            notificationsGranted = granted(Manifest.permission.POST_NOTIFICATIONS),
        )
    }
}

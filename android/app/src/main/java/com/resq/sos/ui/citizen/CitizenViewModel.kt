package com.resq.sos.ui.citizen

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.resq.sos.container
import com.resq.sos.core.Prefs
import com.resq.sos.data.AlertDto
import com.resq.sos.data.AlertKind
import com.resq.sos.data.AlertSource
import com.resq.sos.data.EmergencyTypes
import com.resq.sos.data.MedicalProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CitizenUiState(
    val name: String = "",
    val phone: String = "",
    val profile: MedicalProfile = MedicalProfile(),
    val myAlerts: List<AlertDto> = emptyList(),
    val loadingAlerts: Boolean = false,
    val reporting: Boolean = false,
    val backendOnline: Boolean? = null,
    val message: String? = null,
    val error: String? = null,
)

/**
 * The citizen module's state: the person using the app as an ordinary member of the
 * public — not a trained responder. Their profile and medical details are attached
 * to every alert they raise.
 */
class CitizenViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = Prefs(application)
    private val repository = application.container.repository
    private val dispatcher = application.container.dispatcher

    private val _state = MutableStateFlow(
        CitizenUiState(
            name = prefs.victimName,
            phone = prefs.victimPhone,
            profile = prefs.medicalProfile,
        ),
    )
    val state: StateFlow<CitizenUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(
            name = prefs.victimName,
            phone = prefs.victimPhone,
            profile = prefs.medicalProfile,
        )
        viewModelScope.launch {
            val online = runCatching { repository.health().ok }.getOrDefault(false)
            _state.value = _state.value.copy(backendOnline = online)
            loadAlerts()
        }
    }

    private suspend fun loadAlerts() {
        _state.value = _state.value.copy(loadingAlerts = true)
        runCatching { repository.citizenAlerts(prefs.deviceId) }
            .onSuccess { _state.value = _state.value.copy(myAlerts = it, error = null) }
            .onFailure { _state.value = _state.value.copy(error = it.message) }
        _state.value = _state.value.copy(loadingAlerts = false)
    }

    fun saveProfile(name: String, phone: String, profile: MedicalProfile) {
        prefs.victimName = name
        prefs.victimPhone = phone
        prefs.medicalProfile = profile
        _state.value = _state.value.copy(
            name = prefs.victimName,
            phone = prefs.victimPhone,
            profile = prefs.medicalProfile,
            message = "Profile saved — it now travels with every alert you raise",
            error = null,
        )
    }

    fun report(kind: AlertKind, note: String) {
        if (_state.value.reporting) return
        _state.value = _state.value.copy(reporting = true, error = null, message = null)

        viewModelScope.launch {
            val outcome = dispatcher.dispatch(
                kind = kind,
                source = AlertSource.MANUAL,
                note = note.ifBlank { "${EmergencyTypes.label(kind.name)} reported from the citizen module" },
            )
            _state.value = _state.value.copy(
                reporting = false,
                message = when {
                    outcome.delivered && outcome.smsSent > 0 ->
                        "Alert sent · ${outcome.smsSent} guardian SMS delivered"
                    outcome.delivered -> "Alert sent to responders with your live location"
                    outcome.queued -> "No data — guardians got an SMS, alert queued for upload"
                    else -> null
                },
                error = outcome.error,
            )
            loadAlerts()
        }
    }

    fun cancelAlert(alert: AlertDto) {
        viewModelScope.launch {
            runCatching { repository.cancelAlert(alert.id, prefs.deviceId, "Reported safe from the citizen module") }
                .onSuccess {
                    _state.value = _state.value.copy(message = "Alert cancelled — responders know you are safe", error = null)
                    loadAlerts()
                }
                .onFailure { _state.value = _state.value.copy(error = it.message) }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}

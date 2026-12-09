package com.resq.sos.data

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class ResqRepository(private val context: Context) {

    private fun api(): ResqApi = ApiClient.api(context)

    suspend fun health(): HealthDto = api().health()

    suspend fun nearbyHospitals(lat: Double, lng: Double, limit: Int = 8): List<HospitalDto> =
        api().nearbyHospitals(lat = lat, lng = lng, limit = limit)

    suspend fun createAlert(request: AlertRequest): AlertDto = api().createAlert(request)

    suspend fun cancelAlert(id: String, deviceId: String, reason: String? = null): AlertDto =
        api().cancelAlert(id, CancelRequest(deviceId = deviceId, reason = reason))

    suspend fun pingLocation(id: String, ping: LocationPing): LocationAck = api().pingLocation(id, ping)

    suspend fun track(token: String): TrackResponse = api().track(token)

    suspend fun citizenAlerts(deviceId: String, limit: Int = 20): List<AlertDto> =
        api().citizenAlerts(deviceId = deviceId, limit = limit)

    suspend fun uploadEvidence(id: String, bytes: ByteArray): AudioAck =
        api().uploadAudio(id, bytes.toRequestBody("audio/mp4".toMediaType()))

    // ── staff roles ────────────────────────────────────────

    suspend fun login(badgeId: String, pin: String): LoginResponse =
        api().responderLogin(LoginRequest(badgeId = badgeId, pin = pin))

    suspend fun register(request: RegisterRequest): LoginResponse = api().responderRegister(request)

    suspend fun staffQueue(token: String): QueueDto = api().responderQueue("Bearer $token")

    suspend fun citizenFeed(token: String): CitizenFeedDto = api().citizenFeed("Bearer $token")

    suspend fun citizenSos(token: String, request: SosRequest): AlertDto =
        api().citizenSos("Bearer $token", request)

    /** Best effort: the local session is cleared even when the server cannot be reached. */
    suspend fun logout(token: String) {
        runCatching { api().responderLogout("Bearer $token") }
    }
}

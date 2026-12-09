package com.resq.sos.data

import kotlinx.serialization.json.JsonElement
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ResqApi {

    @GET("api/health")
    suspend fun health(): HealthDto

    @GET("api/hospitals/nearby")
    suspend fun nearbyHospitals(
        @Query("lat") lat: Double,
        @Query("lng") lng: Double,
        @Query("limit") limit: Int = 8,
        @Query("radius") radiusKm: Double = 30.0,
    ): List<HospitalDto>

    @POST("api/alerts")
    suspend fun createAlert(@Body body: AlertRequest): AlertDto

    @POST("api/alerts/{id}/cancel")
    suspend fun cancelAlert(@Path("id") id: String, @Body body: CancelRequest): AlertDto

    @POST("api/alerts/{id}/location")
    suspend fun pingLocation(@Path("id") id: String, @Body body: LocationPing): LocationAck

    @POST("api/alerts/{id}/audio")
    suspend fun uploadAudio(@Path("id") id: String, @Body audio: RequestBody): AudioAck

    @GET("api/track/{token}")
    suspend fun track(@Path("token") token: String): TrackResponse

    /** A citizen's own emergency history, keyed by the reporting device. */
    @GET("api/citizen/alerts")
    suspend fun citizenAlerts(
        @Query("deviceId") deviceId: String,
        @Query("limit") limit: Int = 20,
    ): List<AlertDto>

    // ── staff roles ────────────────────────────────────────

    @POST("api/responder/login")
    suspend fun responderLogin(@Body body: LoginRequest): LoginResponse

    @POST("api/responder/register")
    suspend fun responderRegister(@Body body: RegisterRequest): LoginResponse

    @GET("api/responder/queue")
    suspend fun responderQueue(@Header("Authorization") authorization: String): QueueDto

    /** Accident alerts for the signed-in citizen (their own) or family account. */
    @GET("api/citizen/feed")
    suspend fun citizenFeed(@Header("Authorization") authorization: String): CitizenFeedDto

    /** The citizen asking for help for themselves: their own accident into the dispatch queue. */
    @POST("api/citizen/sos")
    suspend fun citizenSos(
        @Header("Authorization") authorization: String,
        @Body body: SosRequest,
    ): AlertDto

    @POST("api/responder/logout")
    suspend fun responderLogout(@Header("Authorization") authorization: String): JsonElement
}

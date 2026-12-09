package com.resq.sos.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Single JSON configuration for both the HTTP client and local persistence. */
val Wire: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    coerceInputValues = true
}

enum class AlertKind { ACCIDENT, WOMEN_SAFETY, MEDICAL, FIRE, ASSAULT, OTHER }

enum class AlertSource { SENSOR, VOICE, SHAKE, MANUAL }

@Serializable
data class Guardian(val name: String, val phone: String)

@Serializable
data class AlertRequest(
    val kind: String,
    val source: String,
    val deviceId: String,
    val victimName: String? = null,
    val victimPhone: String? = null,
    val bloodGroup: String? = null,
    val age: Int? = null,
    val medicalNotes: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    val address: String? = null,
    val impactG: Double? = null,
    val rotationRate: Double? = null,
    val speedKmh: Double? = null,
    val confidence: Double? = null,
    val note: String? = null,
    val guardians: List<Guardian> = emptyList(),
)

@Serializable
data class CancelRequest(val deviceId: String, val reason: String? = null)

/** The signed-in citizen asking for help for themselves; the server fills in name and phone. */
@Serializable
data class SosRequest(
    val note: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    val address: String? = null,
    val bloodGroup: String? = null,
    val age: Int? = null,
    val medicalNotes: String? = null,
)

@Serializable
data class LocationPing(
    val lat: Double,
    val lng: Double,
    val accuracy: Double? = null,
    val speedKmh: Double? = null,
)

@Serializable
data class LocationAck(val ok: Boolean = true, val alertId: String = "", val at: Long = 0)

@Serializable
data class AudioAck(val ok: Boolean = true, val audioUrl: String? = null, val bytes: Long = 0)

@Serializable
data class HealthDto(val ok: Boolean = false, val service: String = "", val uptimeSeconds: Long = 0)

@Serializable
data class HospitalDto(
    val id: String,
    val name: String,
    val type: String = "",
    val address: String = "",
    val phone: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val distanceKm: Double? = null,
    val etaMinutes: Int? = null,
    val totalBeds: Int = 0,
    val availableBeds: Int = 0,
    val icuTotal: Int = 0,
    val icuAvailable: Int = 0,
    val traumaLevel: Int = 3,
    val specialties: List<String> = emptyList(),
    val acceptsEmergency: Boolean = true,
    val updatedAt: Long = 0,
)

@Serializable
data class PoliceStationDto(
    val id: String = "",
    val name: String = "",
    val zone: String = "",
    val distanceKm: Double? = null,
    val phone: String = "",
)

@Serializable
data class AlertEventDto(
    val type: String = "",
    val actor: String = "",
    val note: String = "",
    val at: Long = 0,
)

@Serializable
data class TrailPoint(
    val lat: Double,
    val lng: Double,
    val accuracy: Double? = null,
    val speed: Double? = null,
    val at: Long = 0,
)

/** The ambulance crew auto-assigned (or that claimed) this accident. */
@Serializable
data class AssignedUnitDto(
    val id: String = "",
    val badgeId: String = "",
    val name: String = "",
    val station: String = "",
    val phone: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val distanceKm: Double? = null,
    val etaMinutes: Int? = null,
)

@Serializable
data class AlertDto(
    val id: String,
    val kind: String = AlertKind.ACCIDENT.name,
    val source: String = "",
    val status: String = "REPORTED",
    val isOpen: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    val address: String? = null,
    val deviceId: String? = null,
    val victimName: String? = null,
    val victimPhone: String? = null,
    val bloodGroup: String? = null,
    val age: Int? = null,
    val medicalNotes: String? = null,
    val impactG: Double? = null,
    val rotationRate: Double? = null,
    val speedKmh: Double? = null,
    val confidence: Double? = null,
    val note: String? = null,
    val guardians: List<Guardian> = emptyList(),
    val casualtyLevel: String? = null,
    val triageNotes: String? = null,
    val transport: String? = null,
    val hospital: HospitalDto? = null,
    val nearestHospitals: List<HospitalDto> = emptyList(),
    val policeStation: PoliceStationDto? = null,
    val responder: String? = null,
    val assignedUnit: AssignedUnitDto? = null,
    /** The citizen account that raised the SOS, when the injured person asked for help themselves. */
    val citizenId: String? = null,
    val acknowledgedAt: Long? = null,
    val enrouteAt: Long? = null,
    val onSceneAt: Long? = null,
    val resolvedAt: Long? = null,
    val resolvedNote: String? = null,
    val cancelledReason: String? = null,
    val trackToken: String = "",
    val trackUrl: String = "",
    val audioUrl: String? = null,
    val ageSeconds: Long = 0,
    val events: List<AlertEventDto> = emptyList(),
    val trail: List<TrailPoint> = emptyList(),
) {
    val isWomenSafety: Boolean get() = kind == AlertKind.WOMEN_SAFETY.name
}

@Serializable
data class TrackResponse(
    val alert: AlertDto,
    val hospitals: List<HospitalDto> = emptyList(),
    val emergencyNumbers: Map<String, String> = emptyMap(),
    val serverTime: Long = 0,
)

/** What the citizen's phone knows about them; sent with every alert so responders
 *  see blood group, age and conditions without asking an injured person. */
@Serializable
data class MedicalProfile(
    val bloodGroup: String = "",
    val age: Int? = null,
    val gender: String = "",
    val conditions: String = "",
    val allergies: String = "",
)

object EmergencyTypes {

    /** Citizen-facing emergency types (women safety has its own module). */
    val reportable: List<Pair<AlertKind, String>> = listOf(
        AlertKind.ACCIDENT to "Accident",
        AlertKind.MEDICAL to "Medical",
        AlertKind.FIRE to "Fire",
        AlertKind.ASSAULT to "Assault",
        AlertKind.OTHER to "Other",
    )

    fun label(kind: String?): String = when (kind) {
        AlertKind.ACCIDENT.name -> "Accident / crash"
        AlertKind.WOMEN_SAFETY.name -> "Women safety"
        AlertKind.MEDICAL.name -> "Medical emergency"
        AlertKind.FIRE.name -> "Fire"
        AlertKind.ASSAULT.name -> "Assault / violence"
        else -> "Other emergency"
    }
}

@Serializable
data class LastAlert(
    val id: String,
    val kind: String,
    val status: String,
    val trackToken: String,
    val trackUrl: String,
    val createdAt: Long,
)

@Serializable
data class PendingAlert(val request: AlertRequest, val createdAt: Long, val attempts: Int = 0)

/** Casualty levels used by the responder triage panel, mirrored in the app so the
 *  victim can read what responders recorded. */
object CasualtyLevel {
    const val P1 = "P1"
    const val P2 = "P2"
    const val P3 = "P3"
    const val P4 = "P4"

    fun label(code: String?): String = when (code) {
        P1 -> "P1 · Critical"
        P2 -> "P2 · Serious"
        P3 -> "P3 · Minor"
        P4 -> "P4 · Deceased"
        else -> "Not assessed yet"
    }
}

/**
 * How this phone may use LIFE-LINK. Citizens are anonymous (keyed by device id) or signed in,
 * and a citizen is the person in the accident who asks for help; the three staff roles
 * sign in with the badge + PIN issued by the dispatch desk.
 */
enum class Role(val wire: String, val label: String, val hint: String) {
    CITIZEN("CITIZEN", "Citizen", "Account · I had the accident, send me help"),
    FAMILY("FAMILY", "Family member", "Account · watch one person's accidents"),
    AMBULANCE("AMBULANCE", "Ambulance", "Badge + PIN · medical pickups"),
    POLICE("POLICE", "Police", "Badge + PIN · assault and women safety"),
    HOSPITAL_ADMIN("HOSPITAL_ADMIN", "Hospital desk", "Badge + PIN · beds and intake"),
    ;

    /** Dispatch roles: they open a queue, not a watch list. */
    val isStaff: Boolean get() = this == AMBULANCE || this == POLICE || this == HOSPITAL_ADMIN

    /** Citizen and family accounts get accident alerts instead of the dispatch queue. */
    val isCitizen: Boolean get() = this == CITIZEN || this == FAMILY

    companion object {
        fun fromWire(value: String?): Role = entries.firstOrNull { it.wire == value } ?: CITIZEN
    }
}

@Serializable
data class LoginRequest(val badgeId: String, val pin: String)

/** Self-registration for a staff role: the badge + PIN chosen here are the credentials. */
@Serializable
data class RegisterRequest(
    val badgeId: String,
    val pin: String,
    val name: String,
    val role: String,
    val station: String = "",
    val phone: String = "",
    /** Family accounts only: the phone number whose accidents are pushed to this account. */
    val watches: String = "",
)

@Serializable
data class ResponderDto(
    val id: String = "",
    val badgeId: String = "",
    val name: String = "",
    val role: String = "",
    val station: String = "",
    val phone: String = "",
    val watches: String = "",
)

@Serializable
data class LoginResponse(val token: String = "", val responder: ResponderDto = ResponderDto())

/** Subset of GET /api/responder/queue that the staff screens read. */
@Serializable
data class QueueDto(
    val responder: ResponderDto = ResponderDto(),
    val alerts: List<AlertDto> = emptyList(),
    val openAlerts: Int = 0,
    val hospitals: List<HospitalDto> = emptyList(),
    val serverTime: Long = 0,
)

/** Accident alerts for a citizen (their own) or family account (the number it watches). */
@Serializable
data class CitizenFeedDto(
    val responder: ResponderDto = ResponderDto(),
    /** The phone number a family account watches; empty for a citizen account. */
    val watches: String = "",
    /** The citizen's own SOS number; empty for a family account. */
    val phone: String = "",
    val alerts: List<AlertDto> = emptyList(),
)

/** Persisted account sign-in (12 h server session; the token is opaque). */
@Serializable
data class StaffSession(
    val token: String,
    val badgeId: String,
    val name: String,
    val role: String,
    val station: String = "",
)

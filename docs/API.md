# RESQ API

Base URL: `http://<host>:8090`. All bodies are JSON. Errors are `{ "error": "..." }` with a
matching HTTP status (400 validation, 401 auth, 404 missing, 500 server).

Responder endpoints take `Authorization: Bearer <token>` (a `?token=` query parameter also works
so the browser can load the evidence audio link directly).

## Public / device

### `GET /api/health`
```json
{ "ok": true, "service": "resq-server", "uptimeSeconds": 42,
  "counts": { "alerts": 3, "hospitals": 15, "responders": 4 } }
```

### `GET /api/config`
Emergency numbers (112 / 100 / 108 / 1091 / 1098), casualty level labels, and the
`facilitiesAreDemoData` flag.

### `POST /api/alerts`
Creates an alert. `kind` is `ACCIDENT`, `WOMEN_SAFETY`, `MEDICAL`, `FIRE`, `ASSAULT` or `OTHER`;
`source` is `SENSOR`, `VOICE`, `SHAKE` or `MANUAL`. The citizen module sends the non-crash kinds
with `source: "MANUAL"`.

```json
{
  "kind": "ACCIDENT",
  "source": "SENSOR",
  "deviceId": "3f2c...",
  "victimName": "Ankit",
  "victimPhone": "+9198...",
  "lat": 18.515, "lng": 73.84, "accuracy": 8,
  "impactG": 4.6, "rotationRate": 6.2, "speedKmh": 54, "confidence": 0.87,
  "note": "Auto-detected crash",
  "guardians": [{ "name": "Aai", "phone": "+919800000002" }]
}
```
Returns **201** with the alert: `id`, `status: "REPORTED"`, `trackToken`, `trackUrl`,
`nearestHospitals[]`, `policeStation`, `trail[]`, `events[]`.

An `ACCIDENT` that arrives with `lat`/`lng` is dispatched at creation: the closest ambulance base
(units with a base position) comes back as `assignedUnit` (`badgeId`, `name`, `distanceKm`,
`etaMinutes`), and the closest hospital with a free general or ICU bed becomes `hospital`. Both are
written to the audit trail (`UNIT_ASSIGNED`, `HOSPITAL_SELECTED`); staff can still claim the case
or change the destination during triage.

Optional medical snapshot, sent by the citizen module so the responder knows it before touching
the casualty: `bloodGroup` (`A+` … `AB-`, anything else is silently dropped), `age` (0–120),
`medicalNotes` (gender, conditions, allergies; ≤ 240 chars). All three come back on every read.

### `GET /api/citizen/alerts?deviceId=&limit=20`
A citizen's own emergency history — every alert raised from that phone, newest first, with the
live status, hospital, casualty level and `trackUrl`. `deviceId` is required (**400** without it)
and only rows for that device are returned, so a phone cannot read anyone else's emergencies.

### `POST /api/citizen/sos`
The injured person asking for help from their own **CITIZEN** account (bearer token).
```json
{ "note": "Bike crash, conscious", "lat": 18.51, "lng": 73.84, "accuracy": 8 }
```
Nothing else is needed: the server fills `victimName`, `victimPhone` (the number a family account
watches) and `citizenId` from the account, and the usual optional medical snapshot (`bloodGroup`,
`age`, `medicalNotes`) is accepted. Returns **201** with the accident — already in the dispatch
queue and pushed to the family watching that number. A family or staff account gets **403**.

### `GET /api/citizen/feed`
Bearer token, **CITIZEN** or **FAMILY**. A citizen sees only the accidents raised by them (or from
their number), a family account only the accidents of the phone number it registered to watch.
`{ responder, watches, phone, alerts[] }` — `watches` is the family's number, `phone` is the
citizen's SOS number, and each alert carries `citizenId`, live status, responder and hospital.

### `POST /api/alerts/:id/location`
```json
{ "lat": 18.5161, "lng": 73.8412, "accuracy": 6, "speedKmh": 42 }
```
Appends to the GPS trail, updates the alert's current position and pushes `alert:location`.

### `POST /api/alerts/:id/audio`
Raw body (`Content-Type: audio/mp4`), max 6 MB. Stores the evidence clip.

### `POST /api/alerts/:id/cancel`
```json
{ "deviceId": "3f2c...", "reason": "False positive, I am safe" }
```
Requires the same `deviceId` (or the `trackToken`). 401 for anyone else.

### `GET /api/track/:token`
Public family view: `{ alert, hospitals[], emergencyNumbers, serverTime }`.

### `GET /api/hospitals/nearby?lat=&lng=&limit=&radius=&icu=1&trauma=1&beds=1`
```json
[{ "id": "h-sassoon", "name": "Sassoon General Hospital", "type": "GOVT",
   "distanceKm": 1.42, "etaMinutes": 3, "availableBeds": 214, "totalBeds": 1296,
   "icuAvailable": 17, "icuTotal": 96, "traumaLevel": 1,
   "specialties": ["Trauma","Burns"], "phone": "02026128000",
   "lat": 18.5256, "lng": 73.8733 }]
```
Sorted by distance, with capability tie-breaking inside a 2 km band.

### `GET /api/police/nearby?lat=&lng=`
Nearest police station with distance.

## Responder

### `POST /api/responder/login`
```json
{ "badgeId": "RSP-101", "pin": "4321" }
```
→ `{ "token": "…", "responder": { "badgeId": "RSP-101", "name": "Kothrud Ambulance 108", "role": "AMBULANCE" } }`

### `POST /api/responder/register`
Creates a staff account for one role and signs it in — same response shape as login, **201**.
```json
{ "badgeId": "POL-202", "pin": "7788", "name": "Deccan PCR Van 22",
  "role": "POLICE", "station": "Deccan", "phone": "+919800000009" }
```
`role` is `AMBULANCE`, `POLICE` or `HOSPITAL_ADMIN` (**400** otherwise). `badgeId` is
3–20 letters, digits or dashes, stored upper-case, and unique — **409** if it already exists.
`pin` is 4–6 digits and is what the badge signs in with afterwards, here and in the console.
Citizens do not register: their alerts stay keyed to the device id.

### `GET /api/responder/queue`
`{ responder, alerts[], openAlerts, stats, hospitals[], presence, serverTime }` — everything the
console needs for a first paint.

### `GET /api/alerts?status=REPORTED,ACKNOWLEDGED&kind=ACCIDENT&limit=50`
Filtered queue (responder only).

### `GET /api/alerts/:id`
Responder session, matching `deviceId`, or matching `trackToken`.

### Lifecycle actions (responder only)
| Endpoint | Body | Effect |
|---|---|---|
| `POST /api/alerts/:id/ack` | `{}` | `REPORTED → ACKNOWLEDGED`, records responder |
| `POST /api/alerts/:id/enroute` | `{}` | `→ EN_ROUTE` |
| `POST /api/alerts/:id/onscene` | `{lat?, lng?}` | `→ ON_SCENE`, records arrival |
| `POST /api/alerts/:id/triage` | see below | casualty level, hospital, transport |
| `POST /api/alerts/:id/resolve` | `{ "note": "Handed to ER" }` | `→ RESOLVED` |

Triage body:
```json
{
  "casualtyLevel": "P1",
  "triageNotes": "GCS 12, head injury, bleeding controlled",
  "hospitalId": "h-sassoon",
  "transport": "AMBULANCE",
  "reserveBed": true,
  "icuRequired": false
}
```
When a hospital is supplied the alert moves to `TRANSPORTING`; `reserveBed` decrements the
facility's free-bed count in the same request.

### `POST /api/alerts/:id/reserve-bed`
`{ "hospitalId": "h-sassoon", "icuRequired": false }` → `{ alert, hospital }`

### `PUT /api/hospitals/:id/availability`
`{ "availableBeds": 12, "icuAvailable": 3 }` — hospital desk / responder update, broadcast to
all consoles.

### `GET /api/stats`
Counts by status and kind, average acknowledgement time, average on-scene time, facilities with
free beds.

## WebSocket `/ws`

* `?role=responder&token=<session>` — receives every alert update.
* `?role=follow&token=<trackToken>` — bound to one alert.

Unauthorised handshakes are rejected with 401 before the upgrade.

Client → server: `{"type":"ping"}`, `{"type":"whoami"}`.
Server → client: `ready`, `presence`, `alert:new`, `alert:update`, `alert:location`,
`hospital:update`.

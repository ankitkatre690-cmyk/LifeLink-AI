# RESQ — Architecture

Two safety flows, one dispatch back end, one responder console.

```
┌──────────────────────────── Android app (Kotlin · Compose) ────────────────────────────┐
│                                                                                        │
│  CrashMonitorService (FGS: dataSync)          WomenSafetyService (FGS: microphone)      │
│   accelerometer + gyroscope                    SpeechRecognizer loop (partial results)  │
│   CrashDetector state machine                  KeywordMatcher ("help me"/"बचाओ")        │
│   free-fall → impact → stillness               + 5× shake fallback                     │
│            │                                            │                              │
│            └──────────────┬─────────────────────────────┘                              │
│                           ▼                                                            │
│         20 s cancel window (full-screen countdown + siren)                              │
│                           ▼                                                            │
│  SosDispatcher ── GPS fix ──► POST /api/alerts  ────────────────┐                       │
│       │                     ├─ LiveTrackingService (5 s pings)   │                       │
│       ├─ SMS to guardians (offline fallback)                    │                       │
│       └─ offline queue (retried at app start)                    │                       │
└──────────────────────────────────────────────────────────────────┼──────────────────────┘
                                                                   ▼
┌──────────────────────── Bun + SQLite server (zero npm deps) ────────────────────────────┐
│  /api/alerts (lifecycle state machine, audit trail, GPS trail)                          │
│  /api/hospitals/nearby (haversine + ETA + beds + trauma level)                          │
│  /api/responder/* (badge+PIN login, dispatch queue)                                     │
│  /api/track/:token (public family tracking, token = capability)                          │
│  /ws (plain WebSocket push to consoles and family pages)                                │
└──────────────┬──────────────────────────────────────────────┬───────────────────────────┘
               ▼                                              ▼
   Responder console (web)                          Family tracking page /t/<token>
   queue · map · triage P1–P4 · bed reserve          status · map · hospital · calls
```

## 1. Alert lifecycle (server-enforced)

```
REPORTED ──ack──► ACKNOWLEDGED ──enroute──► EN_ROUTE ──onscene──► ON_SCENE
   │                   │                       │                    │
   │                   │                       │                    └─triage──► TRANSPORTING
   │                   │                       │                                    │
   └──cancel           └──resolve──────────────┴────────resolve─────────────────────► RESOLVED
```

Transitions are validated in one place (`server/src/alerts.ts › transition`), written to
`alert_events` (audit trail) and broadcast to responders **and** the family page. Illegal
transitions return HTTP 400, so the console cannot skip "on scene" and cannot reopen a closed case.

Triage records: `casualty_level` (P1 critical, P2 serious, P3 minor, P4 deceased),
`triage_notes`, `hospital_id`, `transport`, and optionally reserves a real bed row.

## 2. Crash detection

Sample rate `SENSOR_DELAY_GAME` (~50 Hz) for accelerometer and gyroscope.
Input is raw acceleration in m/s² (gravity included).

1. **Gravity removal** — low-pass filter per axis, α = 0.9:
   `gravity = 0.9·gravity + 0.1·sample`, `linear = sample − gravity`.
   `|linear| / 9.80665` is the impact magnitude in **g**.
2. **Impact** — `magnitude ≥ impactThresholdG` (default 2.7 g, user adjustable 1.8–5.0).
3. **Free fall** — `|total acceleration| < 0.35 g` within the previous 1.5 s.
4. **Post-impact stillness** — linear magnitude `< 0.32 g` sustained for **1 s**.
   This is the discriminator that stops a dropped phone or a deliberate shake from firing.
5. **Settle window** — 4 s. If the device keeps moving, the candidate is discarded.
6. **Confidence**

```
0.40  base (impact + confirmed stillness)
+ min(0.20, (peakImpactG − threshold) / (threshold·2))
+ 0.15 if free fall
+ min(0.15, peakRotation / (rotationThreshold·2))      rotationThreshold = 2.5 rad/s
+ 0.10 stillness confirmation
+ 0.10 if GPS speed ≥ 25 km/h  (0.05 if ≥ 10 km/h)
```

Dispatch requires **confidence ≥ 0.55**. A 60 s cooldown prevents duplicate alerts.
The detector is pure Kotlin (no Android imports) so it is unit-tested in `CrashDetectorTest`
(synthetic free-fall + spike + stillness, walking noise, impact-then-motion, below-threshold,
cooldown, speed bonus).

**Known limits:** a phone in a bag can dampen the spike below threshold; high-speed shakes and
potholes are rejected by design at the cost of some sensitivity. No detector based on a single
phone IMU is reliable enough to be the only way to call for help — the manual SOS button exists
for that reason.

## 3. Women safety module

`WomenSafetyService` is a microphone foreground service that keeps a `SpeechRecognizer`
session alive:

* `EXTRA_PARTIAL_RESULTS = true` — partial transcripts arrive ~1 s earlier than final results.
* `EXTRA_LANGUAGE = en-IN | hi-IN | mr-IN` (user setting), optional `EXTRA_PREFER_OFFLINE`.
* `onResults` / `onPartialResults` → `KeywordMatcher`.
* Restart policy on `onError`: `NO_MATCH`/`SPEECH_TIMEOUT` → 250 ms, `RECOGNIZER_BUSY` → rebuild
  engine after 1.2 s, `CLIENT` → 500 ms, permission/audio errors → stop with a notification.
* Cooldown 20 s between triggers.

`KeywordMatcher` normalises to lowercase Unicode letters/digits and matches, in order:

1. exact phrase (`"help me"`, `"save me"`, `"bachao"`, `"bachaao"`, `"mujhe bachao"`,
   `"madad karo"`, `"police bulao"`, `"बचाओ"`, `"मुझे बचाओ"`, `"मदद करो"`),
2. exact single word (`"help"`, `"madad"`, `"bachao"`, `"emergency"`),
3. one-edit fuzzy match for multi-word phrases where **both** words are ≥ 5 characters
   (catches "banchao"/"helpp", rejects "helping"/"helped me").

Why transliterated Hindi matters: an en-IN recogniser returns *bachao*, a hi-IN recogniser
returns *बचाओ*. Both are covered.

On a hit the service: stops the recogniser (frees the mic) → dispatches the alert immediately →
records a **12 s AAC clip** → uploads it to `/api/alerts/:id/audio` as evidence. The clip never
delays the alert.

**Shake fallback:** 5 acceleration peaks > 19 m/s² within 3 s triggers the same path silently.

## 4. Delivery guarantees

| Situation | Behaviour |
|---|---|
| Mobile data works | `POST /api/alerts`, live tracking starts, SMS also sent to guardians |
| Server unreachable | Alert stored in a local queue (`PendingAlert`), SMS sent immediately, local notification says so |
| No SMS permission | Notification tells the user to call 112; alert still queued |
| App opened later | `PendingAlerts.flush` uploads queued alerts (max 5 attempts each) |
| Responder resolves | `LiveTrackingService` receives HTTP 400 on the next ping and stops itself |

The SMS body always contains a Google Maps link; when the server accepted the alert it also
contains the private tracking URL, so a guardian can watch the live status without the app.

## 5. Back end

* **Runtime:** Bun ≥ 1.1, TypeScript, `bun:sqlite`. No npm dependencies, so there is nothing to
  install before a demo and no native module to break on Windows.
* **Storage:** `server/data/resq.db` (created and seeded on first run).
* **Auth:** responders log in with badge + PIN. PIN hashes are `sha256(badge:pin:PIN_PEPPER)`.
  Login returns an opaque 24-byte token stored in `sessions` with a 12 h expiry.
  The family tracking token is a separate 9-byte URL-safe capability per alert.
* **Realtime:** plain WebSocket at `/ws`. A responder socket receives every alert; a follower
  socket is bound to exactly one alert id derived from its track token.
* **Security posture:** device-provisioned endpoints (`POST /api/alerts`, `POST /locations`,
  cancel) are authorised by `deviceId` or `trackToken`. All responder actions require a session.
  The MVP does not do per-user device registration — see "Production hardening" below.

### Tables

`alerts`, `alert_events`, `alert_locations`, `hospitals`, `police_stations`, `responders`, `sessions`.

### WebSocket events

| type | audience | payload |
|---|---|---|
| `ready` | the socket | `{presence, serverTime}` |
| `presence` | responders | `{responders, followers, total}` |
| `alert:new` | responders | full alert |
| `alert:update` | responders + followers of that alert | full alert |
| `alert:location` | responders + followers | `{alertId, lat, lng, trail[], status}` |
| `hospital:update` | responders | hospital with new bed counts |

## 6. Data honesty

Hospital and police rows are a **seeded demo dataset** for Pune: real facility names and
approximate coordinates with illustrative bed counts. Nothing scrapes a hospital system.
Bed numbers change only when a responder/hospital desk edits them or reserves a bed, so the
"availability" feature is a working workflow with synthetic capacity data — not a live feed.
`GET /api/config` states this explicitly and the UI repeats it.

## 7. Android permissions and why

| Permission | Used by |
|---|---|
| `ACCESS_FINE_LOCATION` | SOS location, live pings, hospital search |
| `RECORD_AUDIO` | keyword listening + evidence clip |
| `SEND_SMS` | guardian fallback |
| `POST_NOTIFICATIONS` | alert delivery + countdown |
| `FOREGROUND_SERVICE_DATA_SYNC` | sensor monitoring |
| `FOREGROUND_SERVICE_MICROPHONE` | women safety listening |
| `FOREGROUND_SERVICE_LOCATION` | live tracking |
| `USE_FULL_SCREEN_INTENT` | countdown over the lock screen |
| `WAKE_LOCK` | keeping sensors alive with the screen off |

Android 14+ grants full-screen intents to alarm-class apps; on some devices the countdown is
downgraded to a heads-up notification. The countdown still runs inside the service and the
notification has an "I'm OK" action, so cancellation works either way.

## 8. Citizen module (any emergency, any user)

The sensors cover two cases: a crash the phone noticed, and a woman who said the keyword. Every
other emergency a real user suffers — chest pain, a fire, an assault, a friend collapsing — needs
a human to raise it. That is the citizen module, reachable from the home screen (account icon, or
the full-width report button under SOS).

* **Profile** (`Prefs.medicalProfile`) holds name, phone, age, blood group, gender, conditions and
  allergies, stored locally in SharedPreferences. It is attached to *every* alert the app raises,
  so the responder console shows `blood group · age` and a medical-note panel before the unit
  reaches the casualty — an injured person should never have to dictate this.
* **Reporting** goes through the same `SosDispatcher` as the sensors, so it inherits the offline
  queue, the guardian SMS fallback and the live tracking service. Only `kind` differs
  (`MEDICAL` / `FIRE` / `ASSAULT` / `OTHER`) with `source = MANUAL`; the console labels it
  “· citizen report”.
* **History** comes from `GET /api/citizen/alerts?deviceId=…`: the phone's own alerts with live
  responder status, so a citizen sees “ambulance en route” without needing the family link.
  “I am safe” reuses the victim cancel endpoint.
* The screen also lists the emergency numbers (112 / 108 / 100 / 1091 / 1098) and first-aid
  guidance for the minutes before help arrives.

## 9. Production hardening (not in this build)

1. Device registration + rotating device keys (today `deviceId` is a client-supplied string).
2. HTTPS + certificate pinning (the demo uses cleartext to a laptop on the LAN).
3. Push (FCM) for responders instead of a foreground console tab.
4. Per-responder rate limiting and an append-only audit export.
5. Real hospital integration (HL7/FHIR bed feeds or a hospital desk app) instead of seeded rows.
6. On-device wake-word model (e.g. Vosk/Porcupine) so keyword detection works with no network.

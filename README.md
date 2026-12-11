Life-Link AI: An Intelligent AI Powered Platform for Personal Safety, Women Safety, Emergency Detection, Real-Time Alerting, and Coordinated Response.

An end-to-end accident and personal-safety system:

* **Android app (Kotlin · Jetpack Compose)** — reads the phone's accelerometer and gyroscope to
  recognise a crash, listens for a distress keyword through the microphone for women safety,
  then sends an alert with live GPS to responders, police and family — with an SMS fallback when
  mobile data is gone.
* **Citizen module (in the app)** — the app as an ordinary member of the public uses it: a medical
  profile (blood group, age, conditions, allergies) that travels with every alert, one-tap
  reporting for medical / fire / assault / other emergencies, the person's own request history
  with live responder status, and first-aid guidance while help is on the way.
* **Responder console (web)** — live incident queue on a map, casualty verification (P1–P4) on
  scene, hospital bed availability, bed reservation and a full audit trail.
* **Family tracking page** — a private link that follows the same incident live, with the
  hospital, the responding unit and one-tap calls.
* **Backend (Bun + TypeScript + SQLite, zero npm dependencies)** — alert lifecycle state machine,
  GPS trail, hospital/police data, responder auth and WebSocket push.

```
crash sensors / "help me"  →  cancel window  →  alert + live GPS  →  console + family link
                                                     ↘ SMS fallback to guardians
```

## Quick start

Requirements: **Bun ≥ 1.1** (server), **JDK 17+** and the **Android SDK** (app), a phone or emulator
running **Android 8.0 (API 26)** or newer.

### 1. Server

```bash
cd server
bun run src/server.ts
```

It prints the URL and creates/seeds `server/data/resq.db` on first run. If port 8090 is busy, Bun
prints the port it actually used — use that everywhere below.

```bash
curl http://127.0.0.1:8090/api/health
```

### 2. Responder console

Open `http://127.0.0.1:8090/console` (or `/` for the landing page).

| Badge | PIN | Role |
|---|---|---|
| `RSP-101` | `4321` | Ambulance unit |
| `RSP-102` | `4321` | Ambulance unit |
| `POL-201` | `4321` | Police PCR van |
| `ADM-301` | `4321` | Hospital bed desk |

Anyone without an account uses **New here? Create an account** on the sign-in page: pick the
role — ambulance, police, hospital desk, **citizen** (the person in the accident) or **family
member** (watches one person's accidents) — a login id (a badge for staff, a phone number for
citizens), a name, an optional station and duty phone, and a PIN. A family account also names the
phone number whose accidents should reach it. The account is created and signed in straight away;
the same id + PIN works here and in the app, and an id can only be registered once. Staff land on
the dispatch console; a citizen lands on a page whose **Send accident SOS** button puts their own
accident into the dispatch queue, and a family member on a watch list of that person's accidents.

### 3. Android app

```bash
cd android
./gradlew :app:assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug         # to a connected device
```

`android/local.properties` points at the project-local SDK (`.tooling/android-sdk`). If you use
Android Studio, set your own `sdk.dir` there.

On first launch the app opens its **sign-in page**. **Continue as citizen** needs no account —
alerts stay keyed to the device id and the medical profile stays on the phone. **Ambulance**,
**Police** and **Hospital desk** sign in with the same badge + PIN as the console and land on a
view scoped to that role: ambulance sees medical pickups, police sees assault and women-safety
incidents, the hospital desk sees intake plus live bed counts. **Citizen** and **Family member**
accounts sign in with the id + PIN they created and land on **My emergency** (family: **Family
watch**). A citizen is the injured person: **Send accident SOS** raises an accident for them with
their name, number and live location, and the screen then follows the responders; a family account
only sees the accidents of the phone number it watches. Everything arrives while the screen is
open. **Settings → Switch role /
sign out** clears the session and returns to the picker.

Anyone without an account opens the separate **registration page** — **New to RESQ? Create an
account** on the sign-in page — and picks how they use RESQ (citizen, family member, ambulance,
police or hospital desk), a login id, a name, an optional station and duty phone, and a PIN they
choose; a family member also enters the phone number they watch. That id + PIN is the credential
from then on, for both the app and the web console, and can only be registered once.

Point the app at the server in **Settings → Server URL**:

| How the phone reaches the laptop | Server URL |
|---|---|
| Emulator | `http://10.0.2.2:8090` |
| Real phone over USB (`adb reverse tcp:8090 tcp:8090`) | `http://127.0.0.1:8090` |
| Real phone on the same Wi-Fi (`HOST=0.0.0.0 bun run src/server.ts`) | `http://<laptop-ip>:8090` |

Then, on the phone:

1. Grant Location, SMS, Microphone and Notifications.
2. **Guardians** → add at least one number (the SMS fallback goes there).
3. Toggle **Crash detection** and/or **Women safety mode**.
4. Hold the **SOS** button for a manual alert; say **“help me”** / **“bachao”** when women safety is
   armed; or use **Settings → Demo tools** to drive either pipeline without a real crash.

## Repository layout

```
emergency-response-system/
├─ server/                 Bun HTTP + WebSocket + SQLite API (no npm dependencies)
│  ├─ src/                 server, router, alerts, hospitals, responders, auth, realtime, db
│  ├─ public/              responder console, family tracking page, landing page
│  ├─ smoke-test.ts        38-check end-to-end API test
│  └─ data/resq.db         created + seeded on first run
├─ android/
│  └─ app/src/main/java/com/resq/sos/
│     ├─ core/             preferences, notification channels
│     ├─ data/             wire models, Retrofit client, repository
│     ├─ domain/           crash detector, keyword matcher, dispatcher, services, SMS, location
│     └─ ui/               Compose screens (home, countdown, hospitals, guardians, settings, alert)
├─ docs/
│  ├─ ARCHITECTURE.md      algorithms, state machines, realtime protocol, limits
│  ├─ API.md               endpoint reference
│  ├─ DEMO-SCRIPT.md       8-minute demo + viva Q&A + failure drills
│  └─ PROJECT-PLAN-10-DAYS.md
└─ .tooling/               project-local Android SDK + Gradle (git-ignored)
```

## Tests

```bash
# API integration: both flows, triage, bed reservation, auth and static pages
cd server && bun run smoke-test.ts

# JVM unit tests: crash detector state machine + keyword matcher
cd android && ./gradlew :app:testDebugUnitTest
```

## How the two detectors work (short version)

**Crash** — the signature is a sequence, not a threshold: *free-fall or violent jolt → high-g
impact (≥ 2.7 g linear) → ≥ 1 s of post-impact stillness*, inside a 4 s window, scored into a
confidence value (≥ 0.55 dispatches), with a 60 s cooldown. A 20-second siren countdown with a
full-screen **I'M OK — CANCEL** button catches the rest. Details and thresholds:
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

**Women safety** — a microphone foreground service keeps a `SpeechRecognizer` session alive and
checks partial *and* final transcripts against a keyword list (`help me`, `save me`, `bachao`,
`bachao`/`बचाओ`, `madad karo`, …). Fuzzy matching is restricted to long words so “helping” or
“helped me” cannot trigger it. On a hit: alert first, then a 12-second evidence clip is recorded
and uploaded. Shaking the phone five times does the same thing silently.

## Data honesty

Hospital and police rows are a **seeded demo dataset** for Pune: real facility names and
approximate coordinates with illustrative bed counts. Availability is maintained by responders in
the console — it is not a live feed from any hospital. The app and `/api/config` both say so.

## Limits (read before demoing)

* A single phone IMU cannot be reliable on its own: phone-in-bag crashes can be missed, and
  deliberate shaking is rejected but not impossible to fake. The manual SOS exists for that.
* The speech recogniser needs a recogniser service on the device (Google app or an offline
  language pack); some OEM ROMs block continuous recognition.
* Cleartext HTTP is enabled for the laptop demo. Put HTTPS in front of the server before using it
  outside a demo network.
* Devices self-register with a client-generated `deviceId`; production needs device registration,
  push notifications and rate limiting (see `docs/ARCHITECTURE.md §8`).

## Docs

* [Architecture, algorithms and limits](docs/ARCHITECTURE.md)
* [API reference](docs/API.md)
* [Demo script + viva questions](docs/DEMO-SCRIPT.md)
* [10-day plan](docs/PROJECT-PLAN-10-DAYS.md)

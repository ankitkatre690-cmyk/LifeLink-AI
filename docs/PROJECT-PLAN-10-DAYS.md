# 10-day plan

## Already built (day 0)

| Area | State |
|---|---|
| Backend (Bun + SQLite, zero deps) | Alerts, lifecycle state machine, audit trail, GPS trail, hospitals with beds/ICU/trauma, police stations, responder auth, public family tracking, WebSocket push |
| Responder console | Login, live queue, map with trail, P1–P4 triage, bed reserve, availability editing, audit trail, evidence audio |
| Family page | Live status, map, hospital, calls, timeline |
| Android app | Crash detection service, countdown screen + siren, women-safety keyword service (EN/HI), shake fallback, evidence clip, SOS, live tracking, SMS fallback, offline queue, hospitals, guardians, settings, my-alert status |
| Tests | 38/38 API integration checks, 14 JVM unit tests (crash detector + keyword matcher) |
| Verified | Backend smoke test, unit tests, Kotlin compile + APK build |

## What is deliberately NOT built

On-device wake word (needs a Vosk/Porcupine model), FCM push for responders, device attestation,
HTTPS, multi-tenant hospital accounts, and real hospital data feeds. Each is listed with its
production approach in `ARCHITECTURE.md §8`.

---

## Day 1 — run it end to end

* Fresh clone → `bun run src/server.ts` → console login → `./gradlew :app:installDebug`.
* Add `docs/DEMO-SCRIPT.md` steps to a checklist and tick them yourself, on a **real phone**.
* Fix anything environmental (server URL, `adb reverse`, OEM battery restrictions).

## Day 2 — sensor reality check

* Arm crash detection, walk, run, cycle over potholes, drop the phone on a cushion from 20–30 cm.
* Log every trigger: did it fire? was it cancellable? Iterate `impactThresholdG` and the
  stillness duration **with numbers**, not vibes. Put the table in your report.
* Target: zero triggers from walking/running, ≥ 3/3 from a deliberate hard drop.

## Day 3 — voice accuracy

* Test “help me”, “bachao”, “बचाओ”, plus confusables (“helping hand”, “she helped me”).
* Record accuracy in a quiet room, a fan-on room and a street. Try `en-IN` vs `hi-IN`.
* Tune the keyword list and the cooldown; keep the conservative fuzzy rule.

## Day 4 — the failure paths

* Data off → SOS → confirm SMS + queued alert + retry.
* Airplane mode, phone locked, screen off: crash still detected? (foreground service + wake lock)
* Battery/screen-off behaviour per OEM (MIUI/Realme need “no restrictions” for background).
* Kill the app from recents while armed: does the service survive? Document the answer honestly.

## Day 5 — responder console polish

* Walk the whole lifecycle on a 1280×720 projector resolution.
* Add anything your examiner will ask for: filter by casualty level, a “who is on scene” column,
  exportable incident log (CSV is ~20 lines).
* Confirm the audit trail shows every hop with times.

## Day 6 — numbers for the report

* Measure: detection latency (impact → countdown), alert delivery (countdown end → console),
  ack time, on-scene time, GPS accuracy indoors vs outdoors.
* `/api/stats` already gives averages; screenshot it.

## Day 7 — security and honesty pass

* Re-read `ARCHITECTURE.md §8`; write the “limitations” section of your report from it.
* Verify: anonymous queue access → 401, foreign device cancel → 401, invalid casualty level → 400,
  expired session → 401.
* Decide whether to demo on `HOST=0.0.0.0` (LAN) or USB (`adb reverse`). USB is more reliable in a
  college Wi-Fi.

## Day 8 — deployment (optional but impressive)

* Any small VPS: install Bun, `bun run src/server.ts` behind Caddy/Nginx for HTTPS, set
  `PIN_PEPPER`, keep the DB on a persistent disk.
* If you deploy, put HTTPS in front — Android cleartext is only enabled for the laptop demo.
* Do **not** put real guardians' phone numbers in a public demo server.

## Day 9 — report, slides, video

* Record a 3-minute screen capture of the demo script. Keep the phone visible in frame.
* Slides: problem → sensor signature diagram → architecture → live demo → results table
  (Day 2/3/6 numbers) → limitations → future work.
* Include the false-positive control explanation — that is the strongest technical point.

## Day 10 — rehearsal

* Run the demo twice, start to finish, on the exact hardware and Wi-Fi you will present on.
* Charged phone, notifications allowed, battery optimisation off, guardians' numbers verified.
* Have the *Simulate crash* / *Simulate keyword* buttons ready: they use the real pipeline, so a
  failed sensor demo never leaves you with nothing to show.

## If you have spare time (ranked by marks per hour)

1. CSV incident export from the console.
2. A small “incident heat map” page (Leaflet + `/api/alerts`) for the report.
3. Multi-language keyword list for Marathi (`मदत करा`).
4. Replace the recogniser with a local Vosk model so keyword detection works offline.
5. FCM push to a responder phone app instead of a browser tab.

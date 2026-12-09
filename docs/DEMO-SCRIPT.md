# Demo script (8–10 minutes)

## Before the room fills

1. `cd server && bun run src/server.ts` → note the port in the banner (8090 by default; if it is
   taken Bun picks a free one and prints it).
2. Open `http://127.0.0.1:<port>/console` on the laptop, sign in as **RSP-101 / 4321**, and leave
   the tab visible on a projector.
3. On the phone: Settings → Server URL. Either
   * emulator: `http://10.0.2.2:8090`, or
   * USB phone: `adb reverse tcp:8090 tcp:8090` then `http://127.0.0.1:8090`, or
   * same Wi-Fi: `HOST=0.0.0.0 bun run src/server.ts` and `http://<laptop-ip>:8090`.
   Tap **Save & test** — it must say “Connected to resq-server”.
4. Grant Location, SMS, Microphone, Notifications. Add two guardians (Contacts) — use your own
   second phone so the SMS visibly arrives.
5. Keep the console and the phone visible side by side.

## Scene 1 — crash detection (3 min)

1. Home → toggle **Crash detection** on. Point out the persistent notification (foreground
   service, works with the screen off).
2. Settings → **Demo tools → Simulate crash** (or genuinely drop the phone onto a cushion).
3. The countdown activity takes over: siren, big counter, “I’M OK — CANCEL”.
   * Let it run: “this is the 20-second window that removes false alarms.”
4. When it hits zero, switch to the console **while it is still arriving**: the incident appears
   at the top of the queue with the alarm beep and a **REPORTED** pill.
5. Narrate the payload: impact g, rotation, confidence, GPS accuracy, nearest police station,
   four nearest hospitals with free beds.
6. Click **Acknowledge** → **Start responding** → **Mark on scene**. The phone’s *My alert* screen
   updates live.
7. In the triage panel pick **P1**, destination *Sassoon General*, tick **Reserve a bed**, add a
   clinical note, **Confirm casualty level & dispatch**. Watch the hospital’s bed count drop in
   the right-hand panel.
8. Open the **family tracking link** (alert detail → Family link) on a second screen: same status,
   same live trail, hospital and one-tap call buttons.
9. **Resolve incident** and show that the family page flips to “Incident closed”.

## Scene 2 — women safety keyword (2 min)

1. Home → toggle **Women safety mode** on (purple switch). Notification says *Women safety armed*.
2. Say clearly: **“help me”** (or “bachao”). If the room is loud, use
   Settings → **Demo tools → Simulate keyword**.
3. Console: a purple **Women safety (keyword)** alert arrives with the nearest police station and
   the alert note showing the transcript that triggered it.
4. On the phone, open *My alert* → the evidence audio link appears once the 12 s clip uploads
   (console → **▶ Evidence audio**).

## Scene 3 — citizen report (2 min)

1. Home → account icon (top right) or **Report medical, fire or assault emergency**.
2. Fill the safety profile once — blood group **B+**, age, condition “Asthma”, allergy
   “Penicillin” → **Save profile**.
3. Pick **Medical**, type “Chest pain, conscious, second floor” → **Send medical emergency alert**.
4. Console: the alert arrives as *Medical emergency · citizen report*; the detail panel shows
   `blood group B+ · age …` with the medical note, next to the nearest hospitals.
5. Phone → **My emergencies** now lists it with the responder's status; tap **I am safe** and the
   console flips it to cancelled.

## Scene 4 — offline fallback (1 min)

1. Turn mobile data **off**.
2. Press and hold the SOS button.
3. The app shows “No data — guardians got an SMS, alert queued” and the second phone receives the
   SMS with a map link. Show **Pending alerts: 1** on the home card.
4. Turn data back on → Settings → **Retry queue** → “Uploaded 1 queued alert”.

## Questions you should be ready for

| Question | Answer |
|---|---|
| How do you avoid false positives? | Impact alone is not enough: free-fall/rotation plus 1 s of post-impact stillness inside a 4 s window, a confidence score ≥ 0.55, a 60 s cooldown, and a user-cancellable countdown. |
| Why not only use a threshold? | A dropped phone and a pothole both spike; only the stillness-after-impact signature is crash-like. |
| Is the mic always recording? | No — no audio is stored unless a keyword fires; then a 12 s clip is uploaded as evidence. The recogniser runs only while the user arms the module. |
| Where does hospital data come from? | Seeded demo dataset for Pune; availability is maintained by the hospital desk/responders inside the console. Stated in `/api/config` and the UI. |
| What if the network is down? | Alert is queued locally, an SMS with a map link goes to guardians immediately, and the notification says exactly that. |
| How is the family link secured? | A random 9-byte URL-safe token per alert, required by both `GET /api/track/:token` and the follow-only WebSocket. |
| Can two people hoax-alert? | Not solved in the MVP: devices are self-registered. The audit trail records every action; production needs device registration and HTTPS. |

## Failure drills

* **Console says “offline”** → wrong URL. Check `bun run` output and `adb reverse --list`.
* **No alert on the console** → the phone could not reach the server; look at the phone
  notification (it explicitly says “queued” or “alert failed”).
* **Recogniser returns nothing** → some OEM ROMs need the Google app / offline language pack.
  Switch language to `en-IN`, disable “require on-device”, or use the simulate button.
* **Countdown appears as a heads-up notification instead of full screen** → Android 14+ full-screen
  intent policy. Open the notification; the countdown and cancel action still work.
* **Port 8090 already used** → Bun prints the actual port in the banner; use that in the console URL
  and the app's Server URL.

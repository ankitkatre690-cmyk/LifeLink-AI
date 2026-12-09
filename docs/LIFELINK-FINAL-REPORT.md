# LIFE-LINK AI

## An Intelligent Multimodal System for Automatic Crash Detection, Distress Recognition and Emergency Dispatch

**Submitted by**

Mr./Ms. ______________________

M.Sc. Semester – IV (CS 4P2)

2026

**Under the Guidance of**

Dr./Prof. ______________________

**Department of Electronics and Computer Science**

**Rashtrasant Tukadoji Maharaj Nagpur University**

Campus, Amravati Road, Nagpur – 440033

---

## Declaration

I, the undersigned, hereby declare that the project work entitled **“LIFE-LINK AI — An Intelligent
Multimodal System for Automatic Crash Detection, Distress Recognition and Emergency Dispatch”**
submitted to the Rashtrasant Tukadoji Maharaj Nagpur University, Nagpur, is my independent work.
This is my original work and has not been submitted anywhere for award of any degree/diploma. The
system presented herein has not been duplicated from any other source. I understand that any such
copying is liable to be punished in any way the University authority may deem fit.

Mr./Ms. ______________________

Place: Nagpur

Date: ____ / ____ / 2026

---

## Acknowledgement

I take this opportunity to express my gratitude towards my project supervisor,
Dr./Prof. ______________________, for the support extended throughout the completion of this
project, without which I would have missed the experience and knowledge that I have gained under
their guidance. I am thankful for the constant inspiration and the freedom to design, break and
rebuild the system described in this report.

My foremost thanks to the Head of the Department for showing me the right direction of work and for
the encouragement throughout the session. I am also thankful to the faculty members of the
Department of Electronics and Computer Science for their valuable co-operation and guidance during
the project.

I am highly obliged to my parents for their consistent moral support and to my classmates and
colleagues for the utmost support and inspiration during the project work. Finally, I would like to
thank all those who directly or indirectly helped me during my project work.

Date: ____ / ____ / 2026

Mr./Ms. ______________________

---

## Index

| Section | Page |
|---|---|
| Abstract | 1 |
| **Chapter 1: Introduction** | 2–10 |
| 1.1 Background | 2 |
| 1.1.1 The emergency response problem and the golden hour | 2 |
| 1.1.2 The smartphone as a sensing platform | 3 |
| 1.1.3 The physical signature of a crash | 4 |
| 1.1.4 Speech as a distress channel | 5 |
| 1.1.5 Intelligent dispatch and pre-hospital triage | 6 |
| 1.1.6 Scope of artificial intelligence in this work | 7 |
| 1.2 Review of Literature | 8 |
| 1.3 Problem Statement and Definition | 9 |
| 1.4 Significance of present project work | 9 |
| 1.5 Objectives of the present work | 10 |
| 1.6 Orientation of present work | 10 |
| **Chapter 2: Requirements and Analysis** | 11–19 |
| 2.1 Requirements Specification | 11 |
| 2.2 Planning and Scheduling | 14 |
| 2.3 Methodologies | 15 |
| 2.4 Alternative Techniques | 19 |
| **Chapter 3: System Design** | 20–26 |
| 3.1 Block Diagram | 20 |
| 3.2 Data Flow Diagram | 22 |
| **Chapter 4: Experimental Work** | 27–44 |
| 4.1 Coding Details | 27 |
| 4.2 Screenshots with Description | 36 |
| 4.3 Results and Discussion | 39 |
| 4.4 Conclusions | 42 |
| 4.5 Limitations of Present Work | 43 |
| 4.6 Scope for Future Work | 44 |
| References | 45–46 |
| Annexure | 47–50 |

---

## Abstract

A road accident kills or injures a person in India every few seconds, and the outcome of an
accident is decided almost entirely in the first sixty minutes — the *golden hour*. In that hour the
chain that actually saves a life has four links: somebody must **notice** that a person needs help,
somebody must **communicate** the exact location, somebody must **decide** which hospital and which
ambulance are the right ones, and somebody must **record** what happened so that the response can be
audited. A person lying unconscious on a highway can perform none of these steps, and a bystander
usually performs only the first.

**LIFE-LINK AI** is an end-to-end, low-cost implementation of that chain. It is a multimodal
emergency-response system made of two cooperating halves: an Android application written in Kotlin
with Jetpack Compose, and a dispatch back end written in TypeScript on the Bun runtime with SQLite
storage. The application carries three independent *sensing* channels — the inertial measurement unit
(accelerometer and gyroscope) for crash recognition, the microphone and the platform speech
recogniser for distress-keyword recognition, and the screen for a manual or citizen-initiated report.
The back end carries the *decision* layer: a validated alert life-cycle, nearest-unit assignment,
nearest-hospital selection with live bed counts, casualty triage from P1 to P4, a WebSocket push
channel to a responder console, and a private live-tracking page for the family.

The intelligence in the system is deliberately **explainable**. Instead of a black-box classifier,
the crash channel implements a knowledge-based detector: the inertial signal is split into gravity
and linear acceleration by a low-pass filter, and a crash is recognised as a *sequence* — free fall
or violent jolt, then a high-g impact above 2.7 g, then at least one second of post-impact stillness
inside a four-second settle window. The evidence is fused into a confidence score between 0.40 and
0.99, and an alert is raised only above 0.55. The voice channel recognises a distress phrase by
normalising the transcript to Unicode letters and matching it against English, transliterated Hindi
and Devanagari keywords, with a conservative one-edit Levenshtein tolerance restricted to words of
five characters or more so that “helping hand” or “she helped me” can never raise a police alert.
Because both channels can be wrong, the system adds two safety valves that no comparable student
project implements: a twenty-second siren countdown with a full-screen cancel, and a **power-button
gesture** that cancels a false SOS even when the display is cracked or dead — three presses in four
seconds, counted through the display on/off broadcasts, which need no touch layer and no special
permission.

Every alert is delivered through an offline-first pipeline: a GPS-stamped POST to the server, an SMS
to the registered guardians containing a private tracking link, a queued retry when the network is
gone, and live location pings every five seconds until the incident is closed. On the server the
alert moves through a state machine from REPORTED to RESOLVED or CANCELLED; every transition is
validated, written to an audit table and pushed to the console and the family page in real time.

The system was verified by an automated 38-check API integration test, by 14 JVM unit tests of the
detector and the keyword matcher, and by a signed release build of the application; the back end was
also containerised and smoke-tested with a persistent data volume for hosting. The report closes with
an honest account of what a single phone cannot do, and with the roadmap — a learned model trained on
public crash datasets, an on-device wake-word engine, push notifications and a hospital data feed —
that would take the prototype to production.

**Keywords:** Crash detection, smartphone IMU sensor fusion, distress speech recognition, fuzzy
string matching, Levenshtein distance, emergency dispatch, pre-hospital triage, alert life cycle,
Kotlin, Jetpack Compose, Bun, SQLite, WebSocket.

---

# Chapter 1: Introduction

## 1.1 Background

### 1.1.1 The emergency response problem and the golden hour

Emergency medicine calls the first hour after a severe injury the *golden hour*. Survival after
trauma depends less on the sophistication of the hospital than on how quickly the casualty reaches
it and how much blood loss is prevented on the way. Yet the reporting of an accident is still, in
most of India, a human chain: a passer-by dials 108 or 112, describes a landmark instead of a
coordinate, and the control room guesses which ambulance is free and which hospital has a bed.
Every link in that chain adds delay, and every link can break — the bystander may not stop, may not
know the local language, may not know the name of the road, or may simply be in shock.

Three specific failures repeat in this chain.

1. **Nobody knows.** A two-wheeler rider who leaves the road at night may not be found for hours.
   There is no device on the person that notices the event and speaks for them.
2. **The location is approximate.** “Near the flyover after the toll booth” is not a coordinate.
   Dispatch has to search, and the ambulance hunts.
3. **The destination is chosen by habit.** The nearest hospital is not always the right hospital:
   a primary health centre may have no trauma surgeon and no free ICU bed, so the casualty is
   stabilised, redirected and driven further.

The system described in this report attacks all three. A phone in the rider's pocket notices the
impact and sends a GPS coordinate, a time-stamped event log and a medical profile; the server
assigns the nearest ambulance base and the nearest hospital that actually has a free bed; and the
family receives a private link that shows the same live picture as the control room.

### 1.1.2 The smartphone as a sensing platform

A mid-range Android phone already contains the sensors of a dedicated crash beacon: a
three-axis accelerometer sampled at tens of hertz, a three-axis gyroscope, a GPS receiver with
speed and heading, a microphone, a speaker, an always-on cellular radio and a battery large enough
for a day. What it does not contain is software that interprets those sensors in the context of an
emergency, and a back end that treats a phone as a legitimate reporting device.

Two properties make the phone attractive. First, **penetration**: no new hardware has to be
purchased, so the marginal cost of saving a life is zero. Second, **context**: the phone already
knows the user's identity, their blood group if they entered it, their guardians' numbers, and
whether they are moving at 60 km/h. A dedicated eCall unit knows none of this.

The same properties create the central engineering difficulty of this project. A phone is carried
in a pocket, a bag, a dashboard holder or a hand; it is dropped, thrown, shaken deliberately and
placed on vibrating surfaces. A crash detector therefore has to work with a sensor that is
simultaneously the best sensor available and a sensor that lies constantly.

### 1.1.3 The physical signature of a crash

A vehicle collision is a rapid exchange of momentum. In the reference frame of the phone, three
measurable things happen, in order:

1. **A high-g impact.** Deceleration of a car from 50 km/h to rest in 100 ms corresponds to roughly
   14 g; even a moderate collision crosses 3–6 g at the phone. The accelerometer's *linear*
   acceleration — the part left after gravity is removed — spikes far above the 1 g the device feels
   at rest.
2. **Rotation.** A vehicle that is hit rarely continues on its original axis. Yaw and roll appear in
   the gyroscope as angular rates of several radians per second.
3. **A sudden stop of the device.** This third element is the one most student projects miss. After
   the impact the phone lands, wedges itself in a footwell, or is thrown onto the road: whatever
   happens, it stops moving. A phone that was *dropped on a table* also produces a spike, but it
   produces a short, ringing spike and then taps; a phone that was *deliberately shaken* produces
   repeated peaks without a still period. Requiring a quiet period after the impact is what
   separates a collision from ordinary mishandling.

A crash therefore has a *temporal signature*, not a threshold:

```
free fall / violent jolt  →  high-g impact (≥ 2.7 g linear)  →  ≥ 1 s of stillness
```

LIFE-LINK AI's detector is built directly on this signature, and the confidence score is a weighted
count of how many parts of the signature were actually observed. This is discussed in §2.3.3 and
§2.3.4.

### 1.1.4 Speech as a distress channel

The second channel covers a threat that has no accelerometer signature at all: a woman being
followed, harassed or assaulted, a person trapped after a collapse, a person who is ill rather than
injured. In these situations the victim often *can* speak but cannot operate a phone — the hand may
be held, the screen may be in a bag, or reaching for the phone may itself be dangerous.

Speech is the natural interface, but building it into a safety system imposes two requirements that
a normal voice assistant does not have. It must **run continuously in the background** with the
screen off, and it must **almost never fire falsely**, because a false women-safety alert sends a
police van to an innocent household. LIFE-LINK AI therefore keeps a `SpeechRecognizer` session alive
inside a microphone foreground service, reads partial as well as final transcripts, and matches them
against a small, curated keyword list in English, transliterated Hindi and Devanagari — with a
fuzzy tolerance that is deliberately restricted to long words, so that “helping” or “he helped me”
cannot trigger an alert.

### 1.1.5 Intelligent dispatch and pre-hospital triage

Detection is only half of the chain. Once an alert exists, three decisions must be made quickly and
defensibly:

1. **Which unit?** The ambulance whose base is nearest to the casualty, not the one that happens to
   be logged in. LIFE-LINK AI restricts candidacy to units that have a recorded base position, so a
   newly created crew account without coordinates can never win the assignment at “0 km”.
2. **Which hospital?** The nearest facility *with a free bed*, considering ICU availability, trauma
   capability and specialities, and with a preference band so that a level-1 trauma centre 1.9 km
   away outranks a nursing home 1.4 km away.
3. **How urgent?** On scene the responder records a casualty level from P1 (critical) to P4
   (deceased), notes, transport mode and destination. The choice decrements the hospital's bed count
   in the same request, so two crews cannot promise the same bed.

Every one of these decisions is written to an audit table with an actor and a timestamp. That table
is what makes the system defensible: after an incident it is possible to say exactly who knew what,
and when.

### 1.1.6 Scope of artificial intelligence in this work

The title of this project uses the word *AI* in its engineering sense: a system that perceives an
unstructured signal, infers a state of the world, and acts on that inference without a human in the
loop. LIFE-LINK AI contains five such components.

| Component | AI technique used |
|---|---|
| Crash recognition | Knowledge-based (expert-system) inference over a temporal signature, with weighted evidence fusion into a confidence value |
| Speed-dependent evidence weighting | Context-sensitive rule base using GPS speed as a prior |
| Distress phrase recognition | Platform speech recognition plus Unicode normalisation and approximate string matching (one-edit Levenshtein) |
| Unit and hospital selection | Constraint-filtered nearest-neighbour search over geo-coordinates with capability tie-breaking |
| False-alarm suppression | Multi-modal confirmation: siren countdown, on-screen cancel, and an out-of-band power-button gesture |

It is important to state clearly what this project does **not** do: it does not train a neural
network. A convolutional or recurrent model for crash recognition needs a labelled corpus of real
collisions, which is not publicly available for Indian two-wheeler and car traffic at the scale a
final-year project can obtain; a model trained on a foreign dataset would perform worse, and — more
importantly — could not be explained to an examiner, a hospital or a court. The rule-based detector
used here has thresholds and weights that can each be justified physically, it runs in
microseconds on the phone, and its decisions can be printed in an incident log. A learned model is
listed as the first item of future work in §4.6, where a public crash dataset and an LSTM or 1-D CNN
over the same feature vector would replace the hand-tuned score.

---

## 1.2 Review of Literature

An exhaustive review of research on smartphone-based accident detection, distress speech analysis and
emergency dispatch was carried out. The major conclusions derived from it are discussed below.

J. White, C. Thompson, H. Turner, B. Dougherty and D. C. Schmidt [1] presented *WreckWatch*, one of
the earliest complete smartphone accident-detection systems. The phone samples the accelerometer,
detects a candidate event, and uploads the trace to a server that classifies it and notifies
responders; the paper's central argument is that a phone-based system must combine local detection
with server-side context, because the phone alone cannot know whether an ambulance is available.
The work validated the two-tier architecture adopted in the present project, but its detector is
threshold-based without a stillness criterion, and it assumes a data connection — it has no SMS
fallback and no cancellation path for a false alarm.

C. Thompson, J. White, B. Dougherty, A. Albright and D. C. Schmidt [2] extended the same line of work
with situational awareness for responders: the phone streams accelerometer traces and location, and
the server presents the incident to a dispatcher. The paper reports that acceleration traces alone
are noisy enough that responder trust depends on seeing the raw evidence, not only a verdict. This
observation directly shaped the design decision in LIFE-LINK AI to record `impactG`,
`rotationRate`, `speedKmh` and `confidence` on every alert and to display them on the console.

J. Eriksson, L. Girod and B. Hull [3] studied the detection of potholes and traffic incidents from
opportunistic sensor data collected by ordinary vehicles. Their contribution is methodological: they
show that a *sequence* of acceleration features, rather than a single peak, separates road anomalies
from genuine events, and that a classifier trained on one vehicle type transfers poorly to another.
The second point is the reason the present project keeps its thresholds user-adjustable
(1.8–5.0 g) instead of hard-coding one value for all vehicles.

A. Mednis, G. Strazdins, R. Zviedris, G. Kanonirs and L. Selavo [4] compared real-time road-bump
detection algorithms on accelerometer data and concluded that simple thresholding on the
gravity-removed vertical axis achieves a good balance of accuracy and cost, provided the threshold is
normalised and the gravity component is estimated with a low-pass filter. LIFE-LINK AI follows
exactly this recommendation: the gravity estimate uses α = 0.9, and every threshold is expressed in
units of *g* rather than raw m/s², so the detector behaves identically on devices with different
accelerometer ranges.

P. Mohan, V. N. Padmanabhan and R. Ramjee [5] built *Nericell*, a system that uses phone sensors and
microphones to detect road and traffic conditions. Their most transferable lesson is about
*coincidence*: a single sensor's event must be corroborated by a second, independent signal before
it is trusted. LIFE-LINK AI applies this principle three times — gyroscope corroborates the impact,
GPS speed corroborates road context, and post-impact stillness corroborates the crash as a whole.

A. Radford, J. W. Kim, T. Xu, G. Brockman, C. McLeavey and I. Sutskever [6] demonstrated with
*Whisper* that large-scale weakly supervised speech models can transcribe accented, code-mixed and
noisy speech with high accuracy. The relevance here is the *language* problem: Indian users switch
between English, Hindi and Marathi inside one sentence, and a distress phrase may reach the
recogniser as *bachao*, *बचाओ* or *bachao!* depending on the recogniser's language model. LIFE-LINK
AI solves this without a large model, by normalising to Unicode letters and covering all three
surface forms, but Whisper-class models are the natural future replacement for the ageing
`SpeechRecognizer` (§4.6).

V. I. Levenshtein [7] introduced the edit distance that bears his name: the minimum number of
insertions, deletions and substitutions that turn one string into another. LIFE-LINK AI uses a
two-row dynamic-programming implementation of this distance as its fuzzy matcher, with the tolerance
restricted to a distance of one and to tokens of at least five characters. The restriction is the
interesting part: unrestricted fuzzy matching turns “helping” into “help”, which is precisely how a
safety product loses its users' trust.

R. W. Sinnott [8] showed that the haversine formula is numerically well conditioned for the
short-distance case, unlike the spherical law of cosines, and recommended it for geographical
distance computations on small separations. All distance calculations in this project — unit
assignment, hospital ranking, police station lookup — use haversine on the WGS-84 radius, expressed
in kilometres and rounded to two decimals.

S. Bird, E. Klein and E. Loper [9] describe the standard pipeline of text normalisation, tokenisation
and approximate matching used in practical natural-language systems, and stress that normalisation
decisions (case folding, punctuation, whitespace collapsing) dominate the behaviour of a keyword
matcher far more than the matching algorithm itself. The keyword matcher in §2.3.5 is a direct
application of that advice.

Finally, the World Health Organization's *Global Status Report on Road Safety* [10] and the Ministry
of Road Transport and Highways' annual accident statistics [11] establish the scale of the problem
and, crucially, the *time distribution* of deaths: a large share of fatalities occur before the
casualty reaches a hospital, which is the empirical justification for investing in the notification
and dispatch chain rather than only in hospital capacity.

**Research gap.** The reviewed work establishes sensor signatures, the need for corroboration, and
the value of server-side context, but no reviewed system combines all of the following in one
deployable artefact: (i) a crash detector and a distress-speech detector sharing one dispatch
pipeline; (ii) delivery that degrades gracefully to SMS when data is unavailable; (iii) an explicit,
multi-stage false-alarm cancellation path, including one that works when the phone's display is
destroyed — the exact situation in which a false alarm is most likely to be raised and least likely
to be cancellable; (iv) pre-hospital triage with bed reservation and an audit trail; and (v) a
private live view for the family. LIFE-LINK AI was built to fill that gap.

---

## 1.3 Problem Statement and Definition

**Problem statement.** Design and implement a low-cost, explainable, multimodal emergency-response
system that (a) detects a vehicle crash from the inertial sensors of an ordinary Android phone and a
distress call from its microphone, (b) delivers the alert with a live location to responders, police
and family over whatever network is available, (c) allows a false alarm to be cancelled by a person
who cannot use the touch screen, and (d) supports the responder's decisions — assignment, triage,
destination, bed — with a complete audit trail.

**Formal definition.** Let *S* = {(aₓ, a_y, a_z, gₓ, g_y, g_z, t)} be a stream of inertial samples.
Define the crash predicate

```
crash(S) ⇔ ∃ i < j < k  such that
             impact(|linear(Sᵢ)|) ≥ 2.7 g
          ∧  |linear(S)| ≤ 0.32 g  for all samples in [tⱼ, tⱼ + 1 s]
          ∧  tₖ − tᵢ ≤ 4 s
          ∧  confidence(S) ≥ 0.55
```

and the alert object

```
A = ⟨id, kind, source, status, (lat, lng), accuracy, deviceId, victim,
     medical snapshot, guardians[], unit, hospital, trackToken, events[]⟩
```

The system must satisfy: *A* is created within one countdown period of `crash(S)` becoming true;
*A* reaches at least one responder or guardian through at least one channel (HTTP or SMS) even if the
other channel is unavailable; and every change to `status` is validated against a fixed transition
relation and recorded with actor and timestamp.

---

## 1.4 Significance of present project work

* **It closes the notification gap for the unconscious casualty.** The person who most needs help is
  the person least able to ask for it. An automatic channel is the only channel available to them.
* **It costs nothing to adopt.** No hardware beyond a phone, no subscription, no proprietary
  network. The back end is a single Bun process with an embedded database, which can run on a
  laptop, a ₹300-per-month virtual machine or a free container host.
* **It is honest about uncertainty.** The detector reports a confidence value and a physical
  explanation instead of a verdict, exposes the raw evidence to the responder, and gives the user two
  independent ways to say “I am safe”. In a safety product, the ability to *retract* is as important
  as the ability to *alert*.
* **It produces operational data.** Acknowledgement time, on-scene time, casualty mix and bed
  pressure are recorded per incident, so a campus, a city ward or a highway patrol can measure its
  own response instead of guessing.
* **It is a reusable platform for research.** The audit trail, GPS trail and life-cycle state
  machine are exactly the substrate a learned detector, a routing optimiser or a hospital feed would
  need.

---

## 1.5 Objectives of the present work

1. To design a crash-recognition algorithm that operates on the inertial sensors of a commodity
   Android phone and distinguishes a collision from dropping, shaking or carrying the device.
2. To fuse the observed evidence into an interpretable confidence score and to make every threshold
   physically justified and user-adjustable.
3. To recognise distress speech in English, Hindi and Marathi contexts, without a network round trip
   and without firing on ordinary conversation.
4. To build an offline-first delivery pipeline that reaches responders over HTTP and guardians over
   SMS, queues the alert when neither is possible, and retries later.
5. To implement a false-alarm cancellation path that works when the phone's touch screen is broken,
   using the power button as an out-of-band input.
6. To design a validated alert life cycle with an immutable audit trail shared by the app, the
   responder console and the family page.
7. To implement geometric dispatch: nearest available unit, nearest facility with a free bed,
   casualty triage and bed reservation.
8. To verify the whole system with automated tests, a signed release build and a containerised
   deployment, and to document its limits honestly.

---

## 1.6 Orientation of present work

**Chapter 1** states the problem, reviews the literature and sets the objectives. **Chapter 2**
derives the requirements, presents the schedule and explains every algorithm in the system, together
with the alternatives that were considered and rejected. **Chapter 3** presents the block diagram,
the data-flow diagrams, the database schema and the deployment view. **Chapter 4** walks through the
actual code, the screens, the measured results, the conclusions, the limitations and the future
work. References and an annexure of configuration values, endpoints and commands close the report.

---

# Chapter 2: Requirements and Analysis

## 2.1 Requirements Specification

### 2.1.1 Stakeholders and roles

| Role | Who | What they need from the system |
|---|---|---|
| Casualty / citizen | The injured or threatened person carrying the phone | Automatic detection, one-tap SOS, ability to cancel, medical profile travelling with the alert |
| Guardian / family | A relative watching one phone number | Immediate SMS, a private live link with location, hospital and one-tap calls |
| Ambulance crew | `RSP-101`, `RSP-102` in the demo fleet | Queue of accidents, nearest-unit assignment, medical snapshot, triage, bed reservation |
| Police | `POL-201` | Assault and women-safety incidents, nearest station, evidence clip access |
| Hospital desk | `ADM-301` | Incoming casualties, live bed and ICU counts, availability editing |
| Administrator / examiner | Runs the demo | Health endpoint, seeded data, demo tools, audit trail |

### 2.1.2 Functional requirements

| ID | Requirement |
|---|---|
| FR1 | The app shall monitor accelerometer and gyroscope continuously in a foreground service, with the screen off, and survive ordinary backgrounding. |
| FR2 | The app shall estimate gravity with a low-pass filter and evaluate linear acceleration in units of *g*. |
| FR3 | The app shall recognise a crash only when an impact, a post-impact still period and a bounded settle window are all observed. |
| FR4 | The app shall compute a confidence value and raise an alert only above a configurable minimum (default 0.55). |
| FR5 | The app shall suppress duplicate alerts for a cooldown period (default 60 s). |
| FR6 | On a candidate crash the app shall sound an alarm, show a full-screen countdown (default 20 s) and offer a one-tap cancel. |
| FR7 | The app shall allow cancellation of the countdown and of an already-sent alert using three power-button presses within four seconds, without requiring the touch screen. |
| FR8 | The app shall recognise a distress keyword from partial and final speech transcripts in English, transliterated Hindi and Devanagari, and shall tolerate one edit only in words of five or more characters. |
| FR9 | The app shall attach a short audio clip as evidence after a voice-triggered alert, without delaying the alert itself. |
| FR10 | The app shall dispatch an alert with kind, source, GPS fix, accuracy, speed, impact and rotation evidence, confidence, victim identity, medical snapshot and guardians. |
| FR11 | The app shall send an SMS to every guardian containing a map link and, when the server accepted the alert, the private tracking link. |
| FR12 | The app shall queue an alert locally when the server is unreachable and retry it at app start, up to five attempts. |
| FR13 | The app shall stream live location to the server every five seconds while the incident is open, and stop when the incident closes. |
| FR14 | The app shall let a citizen report a medical, fire, assault or other emergency manually, through the same pipeline. |
| FR15 | The server shall validate every life-cycle transition and reject illegal ones with HTTP 400. |
| FR16 | The server shall assign the nearest unit with a base position and the nearest hospital with a free bed at alert creation, and record both in the audit trail. |
| FR17 | The server shall support triage (P1–P4), destination change, transport mode and bed reservation by an authenticated responder. |
| FR18 | The server shall push every alert event to authorised WebSocket clients and expose a public read-only family page bound to a per-alert token. |
| FR19 | The server shall authorise cancellation by the reporting device, the track token, or the citizen account that raised the alert. |
| FR20 | The app and console shall display the medical profile (blood group, age, conditions, allergies) before the casualty is reached. |

### 2.1.3 Non-functional requirements

| ID | Requirement | How it is met |
|---|---|---|
| NFR1 | Crash decision within about 5 s of impact | 1 s stillness + 4 s settle window, evaluated on the sensor thread |
| NFR2 | Alert visible to responders within 1 s of dispatch | WebSocket broadcast on the same request |
| NFR3 | Battery-aware monitoring | `SENSOR_DELAY_GAME` (~50 Hz), partial wake lock with a 12 h cap, no polling |
| NFR4 | Works without mobile data | Local queue + guardian SMS |
| NFR5 | No third-party runtime dependency on the server | Bun standard library only; `bun:sqlite` for storage |
| NFR6 | Explainable decisions | Confidence formula, audit trail, evidence fields on every alert |
| NFR7 | Privacy of the family link | 9-byte URL-safe capability token per alert |
| NFR8 | Portability of the back end | Single container image, data on a mounted volume |
| NFR9 | Accessibility of the cancel gesture | Power button works with a dead or cracked display |
| NFR10 | Honest data labelling | `facilitiesAreDemoData` flag in `/api/config`, stated in the UI |

### 2.1.4 Hardware and software requirements

**Development**

| Item | Specification |
|---|---|
| Operating system | Windows 11 (developed), any OS for the server |
| JDK | 21 (`JAVA_HOME` set), Android Gradle Plugin 8.x |
| Android SDK | Build tools 35.0.0, minimum SDK 26 (Android 8.0), target SDK 35 |
| Runtime for the back end | Bun ≥ 1.1 |
| Device | Any Android 8.0+ phone with accelerometer, gyroscope, GPS and a speech recogniser service |

**Deployment**

| Item | Specification |
|---|---|
| Container | `oven/bun:1-alpine`, application port 8090 (the host maps its own internal port, 8080 in `fly.toml`) |
| Volume | 1 GB mounted at `/data`; `PIN_PEPPER` supplied as a secret |
| Hosting | Any container host; the free single-machine tier is sufficient (see `server/DEPLOY.md`) |
| Network | HTTPS in front of the container for any use outside a demo network |

### 2.1.5 Data requirements

Seven tables are created and seeded on first run: `hospitals`, `police_stations`, `responders`,
`sessions`, `alerts`, `alert_locations`, `alert_events`. The facility data is an explicitly labelled
**demo dataset** for Pune — real facility names with approximate coordinates and illustrative bed
counts — because no hospital in the region exposes a public bed feed. The flag
`facilitiesAreDemoData` is returned by `/api/config` and repeated in the console, so no examiner,
user or reader can mistake it for live data.

### 2.1.6 Interface requirements

| Interface | Protocol | Purpose |
|---|---|---|
| App ↔ server | JSON over HTTP, bearer token for staff | Alerts, locations, evidence, triage |
| Server ↔ console / family page | WebSocket at `/ws` | Real-time push, presence |
| App ↔ guardians | `SmsManager` | Offline fallback with map and tracking link |
| App ↔ user | Full-screen intent, alarm ringtone, vibration, notification actions | Countdown and result |
| Server ↔ operator | Static HTML console and landing page | Dispatch, triage, beds, audit |
| Server ↔ container host | HTTP health endpoint `/api/health` | Liveness |

---

## 2.2 Planning and Scheduling

The work was executed incrementally, in the order that keeps a demonstrable system at every step.
The schedule below is the one actually followed, reconstructed from the build history.

| Phase | Days | Work | Verification gate |
|---|---|---|---|
| P0 — Foundation | 1–2 | Server skeleton, SQLite schema, seeded facilities, life-cycle state machine, static console | `/api/health` returns counts; illegal transition returns 400 |
| P1 — Sensors | 3–5 | Gravity filter, crash state machine, confidence scoring, unit tests | `CrashDetectorTest` green on synthetic free-fall + spike + stillness |
| P2 — Delivery | 6–7 | Dispatcher, GPS fix, live tracking, SMS fallback, offline queue | Alert reaches console with data off → queue + SMS |
| P3 — Voice | 8–9 | Microphone foreground service, keyword matcher, evidence clip, shake fallback | `KeywordMatcherTest` rejects “helping hand”, accepts “bachao” |
| P4 — Console & family | 10–11 | Queue, map, triage, bed reservation, audit trail, family page, WebSocket | Two browsers update without refresh |
| P5 — Citizen module | 12 | Medical profile, manual report, history, first-aid guidance | Citizen alert appears in console with blood group |
| P6 — False-alarm control | 13 | Countdown screen, siren, power-button cancel, server-side cancellation | Three presses cancel countdown and cancel sent alert |
| P7 — Packaging | 14–15 | Docker image, Fly configuration, signed release APK, VS Code tasks | Image answers `/api/health`; `apksigner verify` passes |

**Milestones.** M1: alert end-to-end with sensors. M2: responder can close an incident with an audit
trail. M3: family can follow an incident live. M4: false alarm can be retracted from a broken phone.
M5: shippable artefacts (image + signed APK).

---

## 2.3 Methodologies

### 2.3.1 Overall methodology

Two methodologies were combined.

* **Incremental, vertical-slice development.** Each phase produced a working path from sensor to
  screen, so the system was demonstrable at every milestone instead of only at the end.
* **Test-first for the pure logic.** The two components whose behaviour is hardest to eyeball — the
  crash state machine and the keyword matcher — were written as pure Kotlin with no Android imports
  and covered by JVM unit tests before they were wired into services. This is why the detector could
  be verified on a machine with no phone attached, and why thresholds could be changed without fear.

Server-side logic was verified by an integration script (`smoke-test.ts`) that exercises both flows,
triage, bed reservation, authentication and static pages: 38 checks, all passing.

### 2.3.2 Sensor fusion and gravity removal

Raw accelerometer output includes gravity. A crash spike must be measured against gravity-free
acceleration, otherwise a phone lying on its side “feels” a constant 1 g and a threshold in *g* is
meaningless. Gravity is estimated per axis with an exponential low-pass filter:

```
gᵢ ← α · gᵢ + (1 − α) · aᵢ ,      α = 0.9
linearᵢ = aᵢ − gᵢ
magnitudeG = ‖linear‖ / 9.80665
totalG     = ‖a‖ / 9.80665
rotation   = ‖ω‖            (rad/s, from the gyroscope)
```

α = 0.9 gives a time constant of roughly ten samples (~200 ms at 50 Hz): slow enough that a 100 ms
impact does not contaminate the gravity estimate, fast enough that a change of phone orientation is
tracked. The gyroscope's most recent sample is reused for up to 150 ms, because the two sensors do not
fire in lockstep and an impact spike arriving 20 ms after a gyro sample must still be attributed to
the same rotation.

### 2.3.3 Crash signature as a state machine

The detector is a small explicit state machine with six fields of memory (`pending`, `impactAt`,
`peakImpactG`, `peakRotation`, `freeFallAt`, `stillSince`, `lastTriggerAt`).

```
IDLE ──|linear| ≥ 2.7 g────► IMPACT (record peak, remember time)
IMPACT ──|linear| ≤ 0.32 g──► STILL (start stillSince)
STILL ──accumulated ≥ 1 s───► EVALUATE ──confidence ≥ 0.55 & no cooldown──► SUGGEST
STILL ──|linear| > 0.32 g──► IMPACT (stillSince reset — motion continues)
IMPACT/STILL ──t − impactAt > 4 s──► IDLE (evidence discarded)
```

Two details make this robust in practice.

* **Stillness is measured on the device, not the person.** Bystanders pick a phone up within a second
  or two; what matters is that the *device* stopped. A dropped phone bounces and taps, which keeps
  `stillSince` reset and discards the candidate.
* **The settle window is a hard bound.** If the device is still moving four seconds after the impact,
  the event is traffic, a pothole or a handshake, not a crash.

The free-fall flag is set whenever `totalG < 0.35` and is only credited to the score if it occurred
within 1.5 s before the impact — the signature of a two-wheeler leaving the road, or a phone leaving a
hand.

### 2.3.4 Confidence scoring

The observed evidence is fused linearly:

```
confidence = 0.40                                    base: impact + confirmed stillness
           + min(0.20, (peakImpactG − threshold) / (2·threshold))
           + 0.15 if free fall observed within 1.5 s
           + min(0.15, peakRotation / (2·2.5))
           + 0.10                                    stillness bonus
           + 0.10 if GPS speed ≥ 25 km/h,  0.05 if ≥ 10 km/h
```

clamped to [0, 0.99]. The base 0.40 encodes “we saw a real impact and it went quiet”, which alone is
not enough; the score crosses the 0.55 dispatch threshold when either the impact was clearly above
threshold, or a free fall preceded it, or the phone was rotating, or the vehicle was at road speed.
Each term has a physical meaning and a maximum contribution, so no single noisy signal can dispatch an
alarm. A 60-second cooldown prevents a second alert from the same event, and the threshold is
adjustable from Settings between 1.8 g and 5.0 g for different vehicles and mounting positions.

### 2.3.5 Distress speech recognition and fuzzy matching

`WomenSafetyService` is a microphone foreground service that keeps a `SpeechRecognizer` alive with
partial results enabled, `en-IN`, `hi-IN` or `mr-IN` selected by the user, and an offline-pack
preference. Restart policy on error: `NO_MATCH`/`SPEECH_TIMEOUT` after 250 ms,
`RECOGNIZER_BUSY` by rebuilding the engine after 1.2 s, `CLIENT` after 500 ms, permission and audio
errors by stopping with an explanatory notification. A 20-second cooldown prevents repeat alerts.

Matching proceeds in three ordered stages over normalised tokens:

1. **Exact phrase** anywhere in the transcript: *help me*, *save me*, *bachao*, *bachaao*,
   *mujhe bachao*, *madad karo*, *police bulao*, *बचाओ*, *मुझे बचाओ*, *मदद करो*.
2. **Exact single word**: *help*, *madad*, *bachao*, *emergency*.
3. **Fuzzy phrase**, one edit, applied only where **both** the expected and the heard token have at
   least five characters.

Normalisation lowercases, replaces everything that is not a Unicode letter, digit or whitespace with
a space, and collapses whitespace. Keeping Unicode letters is what makes Devanagari work at all;
matching on ASCII would lose every Hindi keyword. The Levenshtein distance uses the standard two-row
dynamic-programming recurrence, O(m·n) time and O(min(m, n)) space:

```
D[i][0] = i ,  D[0][j] = j
D[i][j] = min( D[i−1][j] + 1, D[i][j−1] + 1, D[i−1][j−1] + (aᵢ ≠ bⱼ) )
```

Stage 3 is what catches *banchao* for *bachao* and *helpp me* for *help me*; the length restriction is
what rejects *helping hand* (both words long, but two edits away from *help me*) and *she helped me*
(two edits). On a hit the service stops the recogniser to free the microphone, dispatches the alert
immediately, then records a 12-second AAC clip and uploads it as evidence — the clip never delays the
alert. Shaking the phone five times, with peaks above 19 m/s² inside three seconds, triggers the same
path silently when speaking is impossible.

### 2.3.6 The power-button gesture

A false alarm raised by a phone that fell out of a bag has a cruel property: the siren is loud, the
countdown is running, and the phone is on the floor with a cracked screen whose touch layer no longer
works. The on-screen “I'M OK” button is unreachable.

Android never delivers `KEYCODE_POWER` to applications, for obvious reasons. It does, however,
broadcast `ACTION_SCREEN_OFF` and `ACTION_SCREEN_ON` on every press, because a press toggles the
display. Counting those toggles is therefore a permission-free power-button counter:

```
press 1  → SCREEN_OFF  → queue = [t1]
press 2  → SCREEN_ON   → queue = [t1, t2]
press 3  → SCREEN_OFF  → queue = [t1, t2, t3]   → |queue| ≥ 3 within 4000 ms → cancel
```

The queue is pruned by a sliding window of four seconds and capped at three entries, so a slow
sequence never accumulates, and clearing the queue after firing means a fourth press cannot cancel a
second time. The receiver is registered as `RECEIVER_NOT_EXPORTED` and unregistered in `onDestroy`,
so nothing outside the system can spoof it.

The gesture is deliberately wired to **two different actions**. During the countdown it stops the SOS
before it leaves the phone. After the SOS has gone out it calls `POST /api/alerts/:id/cancel` with the
device id, so responders, the console and the family link all see the incident move to CANCELLED with
the reason “False alarm — cancelled with the power button”. The post-dispatch window is ten minutes,
because a phone that falls in a bus is usually noticed a few minutes later, not instantly.

### 2.3.7 Geometric dispatch

Distances use haversine on the WGS-84 mean radius:

```
a = sin²(Δφ/2) + cos φ₁ · cos φ₂ · sin²(Δλ/2)
d = 2R · atan2(√a, √(1−a)) ,   R = 6371 km
```

**Unit selection** filters responders to active ambulance crews that have a base position, computes
distance to the casualty, sorts ascending and takes the first; an ETA is derived from the distance at
an urban average speed. **Hospital selection** is a two-stage ranking: candidates within the radius
whose bed counts satisfy the request (`bedsOnly` for automatic assignment), sorted by distance, with
capability tie-breaking inside a 2 km band — trauma level, then ICU availability, then specialities.
The chosen hospital's bed count is decremented by `reserveBed` inside the same request that records
the choice, so the console can never hand the same bed to two crews.

### 2.3.8 Alert life cycle as a finite state machine

```
REPORTED ──ack──► ACKNOWLEDGED ──enroute──► EN_ROUTE ──onscene──► ON_SCENE
   │                   │                       │                    │
   └──cancel           └──resolve              └──resolve           └──triage──► TRANSPORTING
                                                                                     │
                                                                                resolve
                                                                                     ▼
                                                                                  RESOLVED
```

`FLOW` is a literal map from each status to its legal successors, and `transition()` refuses anything
not in it with HTTP 400. This single function is the only place that writes a status, so the console
cannot skip “on scene”, cannot reopen a closed case, and cannot resolve a cancelled one. Each write is
accompanied by a row in `alert_events` (type, actor, note, timestamp) and a broadcast.

### 2.3.9 Offline-first delivery

| Situation | Behaviour |
|---|---|
| Data available | POST the alert, start live tracking, SMS guardians |
| Server unreachable | Store in a local pending queue, SMS immediately, notify that the alert is queued |
| No SMS permission | Notify the user to call 112; the alert is still queued |
| App opened later | Flush the queue, up to five attempts per alert |
| Incident closed | The next location ping receives 400 and live tracking stops itself |

This design encodes a principle: **never let a failed network request be the reason nobody is told.**
The SMS carries a Google Maps link when the server never saw the alert, and the private tracking link
when it did — so a guardian can follow the incident in a browser without installing anything.

---

## 2.4 Alternative Techniques

| Alternative | Why it was considered | Why it was not used |
|---|---|---|
| Single-threshold impact detector | Simplest possible; many student projects use it | Fires on every drop and pothole; no still-period evidence; unusable in a real pocket |
| CNN/LSTM classifier on inertial windows | Highest reported accuracy in literature; learns features automatically | Needs a labelled crash corpus; no public Indian dataset at usable scale; unexplainable decisions; heavier on the phone |
| Android Activity Recognition API | Free motion classification from Google | Classifies walking/driving, not collisions; no confidence per event; requires Play Services |
| Hardware eCall / dedicated crash beacon | Regulatory-grade reliability | Not available on Indian phones; new hardware cost; no medical profile or family link |
| Cloud-only detection (stream sensors to server) | Cheap phone, central model | Battery and data cost; useless exactly when the network is gone |
| Wake-word engine (Vosk, Porcupine) | Fully offline keyword spotting, better privacy | Requires bundling a model (tens of MB) and tuning; the platform recogniser is already present and supports three languages. Listed as future work |
| Accessibility service to intercept the power key | Would observe keys directly | Requires the user to grant an accessibility service — a large permission for a small feature, and a security smell reviewers reject |
| Settings toggle for the cancel gesture | Explicit, discoverable | The screen may be broken — the whole premise is that no UI interaction is possible. The gesture is therefore always armed and documented in Settings instead |
| Separate app per role (citizen, responder) | Cleaner permissions per app | Multiplies the build and the demo surface; one app with role-scoped screens is enough for the prototype |
| Push notifications (FCM) for responders | Better than an open browser tab | Requires a Google project, server keys and device tokens; the console is a demo artefact. Listed as future work |

---

# Chapter 3: System Design

## 3.1 Block Diagram

```
┌──────────────────────────── Android application (Kotlin · Compose) ──────────────────────────┐
│                                                                                              │
│  ┌── Sensing ──────────────────┐   ┌── Sensing ──────────────────┐   ┌── Human input ─────┐   │
│  │ CrashMonitorService (FGS)   │   │ WomenSafetyService (FGS)    │   │ SOS button         │   │
│  │  accelerometer + gyroscope  │   │  SpeechRecognizer loop      │   │ Citizen report     │   │
│  │  CrashDetector state machine│   │  KeywordMatcher (3 scripts) │   │  (medical/fire/…)  │   │
│  │  confidence ≥ 0.55          │   │  5× shake fallback          │   │                    │   │
│  └──────────┬──────────────────┘   └──────────────┬──────────────┘   └─────────┬──────────┘   │
│             │                                     │                            │              │
│             ▼                                     ▼                            ▼              │
│  ┌──────────────────────────┐   ┌────────────────────────────┐   ┌────────────────────────┐   │
│  │ 20 s countdown + siren   │   │ 12 s evidence clip         │   │  Prefs: profile,       │   │
│  │ full-screen cancel       │   │ (uploaded after dispatch)  │   │  guardians, deviceId   │   │
│  │ power-button cancel ×3   │   └────────────┬───────────────┘   └────────────────────────┘   │
│  └──────────┬───────────────┘                │                                               │
│             ▼                                ▼                                               │
│  ┌──────────────────────────── SosDispatcher ────────────────────────────────────────────┐    │
│  │ GPS fix → POST /api/alerts → LiveTrackingService (5 s) → SMS guardians → queue       │    │
│  └───────────────────────────────────────┬──────────────────────────────────────────────┘    │
└──────────────────────────────────────────┼───────────────────────────────────────────────────┘
                                           │ HTTPS / WSS            ┌──────────────┐
                                           ▼                        │  SMS to      │
┌──────────────────── Bun + TypeScript + SQLite (one process) ────┐  │  guardians   │
│  Router → alerts · hospitals · responders · citizens · public     │  └──────────────┘
│  Life-cycle FSM + audit trail + GPS trail                         │
│  Geo: haversine, nearest unit, nearest bed, ETA                   │
│  Auth: badge + PIN → sha256(badge:pin:pepper) → 12 h session       │
│  Realtime: /ws (responder | follow | citizen)                     │
└────────────┬──────────────────────────────────┬───────────────────┘
             ▼                                  ▼
   Responder console (web)              Family page /t/<token>
   queue · map · triage P1–P4            status · map · hospital
   beds · audit · evidence               timeline · one-tap calls
```

**Flow of a crash, numbered.** (1) Sensor sample enters `CrashDetector`. (2) Signature confirmed,
confidence computed. (3) Countdown starts; siren, full-screen activity, notification. (4) Cancel by
tap or by three power presses, or timeout. (5) `SosDispatcher` takes a GPS fix and posts the alert.
(6) Server validates, assigns unit and hospital, writes audit, broadcasts. (7) Console and family page
update over WebSocket. (8) App streams location every five seconds. (9) Responder acknowledges, goes
en route, arrives, triages, reserves a bed, resolves; every step is audited and pushed. (10) If the
phone could not reach the server, SMS is the fallback channel and the alert waits in the queue.

## 3.2 Data Flow Diagram

### 3.2.1 Context diagram (level 0)

```
        ┌──────────────┐   sensor + speech    ┌──────────────────────┐   SMS + map link   ┌──────────┐
        │   Casualty   │─────────────────────►│                      │───────────────────►│ Guardian │
        │  (phone)     │◄─────────────────────│      LIFE-LINK AI    │◄───────────────────│  (phone) │
        └──────────────┘  countdown, status   │   app + dispatch     │  private live link └──────────┘
                                              │       server         │
        ┌──────────────┐   triage, beds       │                      │  queue, map, audit ┌──────────┐
        │  Responder   │◄────────────────────►│                      │◄──────────────────►│ Console  │
        └──────────────┘                      └──────────┬───────────┘                    └──────────┘
                                                         │ SQLite (alerts, events, locations,
                                                         │ hospitals, police, responders, sessions)
```

### 3.2.2 Level-1 data flow

```
D1 CrashDetector ──Suggestion(confidence, peakG, rotation)──► P2 Countdown/cancel
P2 ──approved──► P3 SosDispatcher ──AlertRequest──► D2 Server /api/alerts
D2 ──alert + trackToken──► D3 Alert store (SQLite)
D3 ──UNIT_ASSIGNED / HOSPITAL_SELECTED──► D4 Audit store
D2 ──alert:new──► P4 Realtime hub ──► Responder console
                                  └─► Family page
P3 ──lat,lng every 5 s──► D2 ──► D3 alert_locations ──► P4 alert:location
P5 Responder actions (ack/enroute/onscene/triage/resolve) ──► D2 ──► D3 status + D4 audit
P3 ──SMS──► Guardian
P3 ──queue on failure──► D5 Pending queue ──retry at app start──► D2
```

### 3.2.3 Data dictionary — principal tables

| Table | Key columns | Purpose |
|---|---|---|
| `alerts` | `id`, `kind`, `source`, `status`, `lat`, `lng`, `device_id`, `victim_*`, `blood_group`, `age`, `medical_notes`, `impact_g`, `rotation_rate`, `speed_kmh`, `confidence`, `guardians`, `hospital_id`, `responder_id`, `citizen_id`, timestamps, `cancelled_reason`, `track_token`, `audio_path` | One row per incident; the *state*, the *evidence* and the *identity* |
| `alert_events` | `alert_id`, `type`, `actor`, `note`, `at` | Append-only audit trail |
| `alert_locations` | `alert_id`, `lat`, `lng`, `accuracy`, `speed`, `at` | GPS trail, bounded to the newest 500 points per alert |
| `hospitals` | `id`, `name`, `type`, `lat`, `lng`, `total_beds`, `available_beds`, `icu_*`, `trauma_level`, `specialties` | Facility registry and capacity |
| `police_stations` | `id`, `name`, `zone`, `lat`, `lng`, `phone` | Nearest-station lookup for accidents and assaults |
| `responders` | `badge_id`, `role`, `station`, `lat`, `lng`, `watches`, `pin_hash` | Staff, citizen and family accounts; ambulance base positions |
| `sessions` | `token`, `responder_id`, `expires_at` | Opaque 24-byte sessions with a 12 h expiry |

### 3.2.4 Sequence of a crash alert

```
Phone                    Server                  Console               Family
  │  impact, stillness      │                       │                     │
  │  countdown 20 s         │                       │                     │
  │  (cancel ×3 power)      │                       │                     │
  │  POST /api/alerts ─────►│ validate, FSM        │                     │
  │                         │ nearest unit         │                     │
  │                         │ nearest free bed     │                     │
  │                         │ audit + store        │                     │
  │◄── 201 alert+token ─────│                       │                     │
  │                         │── alert:new (WS) ────►│                     │
  │  SMS guardians ───────────────────────────────────────────────────────►│
  │  POST location every 5s─│── alert:location ────►│ ───────────────────►│
  │                         │◄─ ack / onscene ──────│                     │
  │                         │── alert:update ──────►│ ───────────────────►│
  │                         │◄─ triage P1, bed ─────│                     │
  │                         │── alert:update ──────►│ ───────────────────►│
```

### 3.2.5 Deployment view

```
[ Android APK ] ──HTTPS──► [ Container: bun server.ts, port 8090 ]
                                    │
                                    └── volume /data/resq.db  (+ /data/evidence/*.m4a)
[ Browser: console / family page ] ──/console, /t/<token>, /ws
```

The image is built from `oven/bun:1-alpine` with no install step, because the server has no npm
dependencies. `/app/data` is a symbolic link to `/data`, so the database **and** the uploaded evidence
clips land on the mounted volume; without that link the evidence directory would be written inside the
container's ephemeral layer and lost on redeploy. A health check hits `/api/health`, the process binds
`0.0.0.0` so the platform's proxy can reach it, and `PIN_PEPPER` is supplied as a secret so seeded PIN
hashes are not reproducible from the source alone.

---

# Chapter 4: Experimental Work

## 4.1 Coding Details

The system is roughly 9,000 lines across three code bases: Kotlin/Compose for the app, TypeScript for
the server, and HTML/CSS/JS for the console and family page. The listings below are the parts that
carry the engineering ideas of the report.

### 4.1.1 Crash detector — gravity removal and impact detection

```kotlin
// CrashDetector.kt
gravity[0] = alpha * gravity[0] + (1 - alpha) * ax      // α = 0.9
gravity[1] = alpha * gravity[1] + (1 - alpha) * ay
gravity[2] = alpha * gravity[2] + (1 - alpha) * az

val lx = ax - gravity[0]
val ly = ay - gravity[1]
val lz = az - gravity[2]
val magnitudeG = sqrt(lx * lx + ly * ly + lz * lz) / GRAVITY
val totalG     = sqrt(ax * ax + ay * ay + az * az) / GRAVITY
val rotation   = sqrt(gx * gx + gy * gy + gz * gz)

if (totalG < freeFallThresholdG) freeFallAt = atMs          // 0.35 g

if (magnitudeG >= impactThresholdG) {                       // 2.7 g
    if (!pending) { pending = true; impactAt = atMs; peakImpactG = magnitudeG; stillSince = 0L }
    else { peakImpactG = max(peakImpactG, magnitudeG); peakRotation = max(peakRotation, rotation) }
    return null
}
```

The class is pure Kotlin with no Android import, which is what allowed it to be exercised on the JVM
with synthetic sample streams.

### 4.1.2 Crash detector — stillness, settle window and confidence

```kotlin
// 2. post-impact stillness
if (magnitudeG <= stillnessThresholdG) {                    // 0.32 g
    if (stillSince == 0L) stillSince = atMs
    if (atMs - stillSince >= stillDurationMs) {             // 1 s
        pending = false
        val suggestion = evaluate(atMs)
        if (suggestion != null) { lastTriggerAt = atMs; return suggestion }
    }
} else stillSince = 0L

// 3. device kept moving -> not a crash
if (atMs - impactAt > settleWindowMs) { pending = false; peakImpactG = 0.0; peakRotation = 0.0 }

private fun evaluate(atMs: Long): Suggestion? {
    if (atMs - lastTriggerAt < cooldownMs) return null          // 60 s
    val freeFall = freeFallAt > 0 && impactAt - freeFallAt in 0..freeFallLookBackMs
    var confidence = 0.40
    confidence += ((peakImpactG - impactThresholdG) / (impactThresholdG * 2)).coerceIn(0.0, 0.20)
    if (freeFall) confidence += 0.15
    confidence += (peakRotation / (rotationThreshold * 2)).coerceIn(0.0, 1.0) * 0.15
    confidence += 0.10
    speedKmh?.let { if (it >= 25) confidence += 0.10 else if (it >= 10) confidence += 0.05 }
    return Suggestion(confidence.coerceIn(0.0, 0.99), peakImpactG, peakRotation, freeFall, speedKmh, atMs)
}
```

### 4.1.3 False-alarm cancellation by power button

```kotlin
// PowerButtonCancel.kt — a permission-free power-button counter
override fun onReceive(context: Context?, intent: Intent?) {
    val now = SystemClock.elapsedRealtime()
    synchronized(toggles) {
        toggles.addLast(now)
        while (toggles.isNotEmpty() && now - toggles.first() > windowMs) toggles.removeFirst()
        while (toggles.size > presses) toggles.removeFirst()
        if (toggles.size >= presses) { toggles.clear(); onTriggered() }
    }
}

// registration: system-only broadcast, removed in onDestroy
ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
```

`presses` is 3 and `windowMs` is 4000. The receiver is deliberately *not* exported, so no other app
can synthesise a cancel.

### 4.1.4 Wiring the gesture to the two cancel paths

```kotlin
// CrashMonitorService.kt
private fun onPowerButtonCancel() {
    if (countdownJob?.isActive == true || remainingSeconds.value > 0) {
        cancelCountdown()
        notifyPlain("False alarm — countdown cancelled with the power button")
        return
    }
    val id = lastAlertId ?: return
    if (SystemClock.elapsedRealtime() - lastAlertAtMs > POWER_CANCEL_WINDOW_MS) { lastAlertId = null; return }
    lastAlertId = null

    scope.launch {
        val cancelled = runCatching {
            container.repository.cancelAlert(id, prefs.deviceId, "False alarm — cancelled with the power button")
        }.isSuccess
        if (cancelled) {
            prefs.lastAlert?.takeIf { it.id == id }?.let { prefs.lastAlert = it.copy(status = "CANCELLED") }
            LiveTrackingService.stop(this@CrashMonitorService)
            notifyPlain("False alarm cancelled — responders and family see you are safe")
        } else notifyPlain("Could not cancel the alert (no data?) — call 112 if you need help")
    }
}
```

The ten-minute window is intentional: a phone that falls in a bus is discovered minutes later, and an
alert that can no longer be retracted is worse than one that can be cancelled once too often.
Failures are reported plainly rather than silently — if the cancellation cannot reach the server, the
user is told to call 112 instead of believing they are safe.

### 4.1.5 Distress keyword matcher

```kotlin
// KeywordMatcher.kt
fun match(transcript: String): Hit? {
    val tokens = tokenize(transcript)
    for ((phrase, words) in compiled) if (containsPhrase(tokens, words))
        return Hit(phrase, if (words.size == 1) Strength.SINGLE_WORD else Strength.EXACT, transcript)
    for ((phrase, words) in compiled) { if (words.size < 2) continue
        if (containsFuzzyPhrase(tokens, words)) return Hit(phrase, Strength.FUZZY, transcript) }
    return null
}

private fun containsFuzzyPhrase(tokens: List<String>, words: List<String>): Boolean {
    for (start in 0..tokens.size - words.size) {
        var all = true
        for (offset in words.indices) {
            val expected = words[offset]; val heard = tokens[start + offset]
            val tolerant = expected.length >= 5 && heard.length >= 5 && levenshtein(expected, heard) <= 1
            if (heard != expected && !tolerant) { all = false; break }
        }
        if (all) return true
    }
    return false
}
```

### 4.1.6 Dispatch with fallback

```kotlin
// SosDispatcher.kt
return try {
    val alert = repository.createAlert(request)
    prefs.lastAlert = LastAlert(alert.id, alert.kind, alert.status, alert.trackToken, alert.trackUrl, alert.createdAt)
    LiveTrackingService.start(context, alert.id)
    val sms = sendGuardianSms(kind, alert, request)
    notify("Crash alert sent", "Responders notified · $sms guardian(s) texted", alert.trackUrl)
    Outcome(alert = alert, smsSent = sms)
} catch (error: Exception) {
    prefs.enqueuePending(prefs.pendingRequest(request))
    val sms = sendGuardianSms(kind, null, request)
    notify("Server unreachable — alert queued",
           if (sms > 0) "SMS sent to $sms guardian(s). Uploading when data returns." else "Call 112 yourself.",
           null)
    Outcome(queued = true, smsSent = sms, error = error.message)
}
```

### 4.1.7 Server-side life cycle

```typescript
// alerts.ts
const FLOW: Record<AlertStatus, AlertStatus[]> = {
  REPORTED:      ["ACKNOWLEDGED", "CANCELLED"],
  ACKNOWLEDGED:  ["EN_ROUTE", "RESOLVED", "CANCELLED"],
  EN_ROUTE:      ["ON_SCENE", "RESOLVED", "CANCELLED"],
  ON_SCENE:      ["TRANSPORTING", "RESOLVED"],
  TRANSPORTING:  ["RESOLVED"],
  RESOLVED:      [], CANCELLED: [],
}

function transition(row, to, patch, actor, note, origin) {
  if (!FLOW[row.status].includes(to)) throw badRequest(`Cannot move an alert from ${row.status} to ${to}`)
  // single UPDATE + audit row + broadcast to responders and family
}
```

### 4.1.8 Cancellation with owner authorisation

```typescript
export function cancelAlert(id, url, body, origin, responderId?) {
  const row = getRow(id)
  authorizeOwner(row, url, body, responderId)          // track token | deviceId | citizen account
  if (row.status === "CANCELLED" || row.status === "RESOLVED")
    throw badRequest(`Alert is already ${row.status}`)
  const reason = String(body.reason ?? "Cancelled by the person who raised the alert").slice(0, 200)
  const updated = transition(row, "CANCELLED", { cancelled_reason: reason, resolved_at: Date.now() },
                             "victim", reason, origin)
  return presentAlert(updated, { origin })
}
```

Authorisation happens *before* the state check on purpose: an unauthorised caller must not be able to
learn whether an alert is open by observing the difference between 400 and 401.

### 4.1.9 Nearest-unit assignment

```typescript
export function nearestUnit(lat: number, lng: number) {
  const rows = db.query(
    `SELECT id, badge_id, name, role, station, phone, lat, lng FROM responders
      WHERE active = 1 AND role = 'AMBULANCE' AND lat IS NOT NULL AND lng IS NOT NULL`).all()
  if (!rows.length) return null
  return rows.map(r => ({ ...r, distanceKm: round(haversineKm(lat, lng, r.lat, r.lng), 2),
                          etaMinutes: etaMinutes(distanceKm) }))
             .sort((a, b) => a.distanceKm - b.distanceKm)[0]
}
```

### 4.1.10 Schema excerpt

```sql
CREATE TABLE IF NOT EXISTS alerts (
  id TEXT PRIMARY KEY,
  kind TEXT NOT NULL,            -- ACCIDENT | WOMEN_SAFETY | MEDICAL | FIRE | ASSAULT | OTHER
  source TEXT NOT NULL,          -- SENSOR | VOICE | SHAKE | MANUAL
  status TEXT NOT NULL,          -- REPORTED … RESOLVED | CANCELLED
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
  lat REAL, lng REAL, accuracy REAL, address TEXT,
  device_id TEXT, victim_name TEXT, victim_phone TEXT,
  blood_group TEXT, age INTEGER, medical_notes TEXT,
  impact_g REAL, rotation_rate REAL, speed_kmh REAL, confidence REAL,
  guardians TEXT NOT NULL DEFAULT '[]',
  hospital_id TEXT REFERENCES hospitals(id),
  responder_id TEXT REFERENCES responders(id),
  casualty_level TEXT, triage_notes TEXT, transport TEXT,
  cancelled_reason TEXT, track_token TEXT NOT NULL UNIQUE, audio_path TEXT
);
CREATE INDEX IF NOT EXISTS idx_alerts_status ON alerts(status, created_at DESC);
```

### 4.1.11 Real-time push

```typescript
// realtime.ts usage inside transition()
const payload = presentAlert(row, { origin })
toAudience(row.id, "alert:update", payload)     // responders + followers of that alert
if (updated.kind === "ACCIDENT") toCitizens("alert:update", payload)  // citizen & family feeds
```

### 4.1.12 Build and deployment configuration

The release build takes the server URL as a Gradle property so one source tree can produce a demo APK
and a hosted APK:

```kotlin
// app/build.gradle.kts
val lifelinkServerUrl = (project.findProperty("lifelinkServerUrl") as String?) ?: "http://10.0.2.2:8090"
buildConfigField("String", "SERVER_URL", "\"$lifelinkServerUrl\"")
```

```bash
./gradlew.bat :app:assembleRelease -PlifelinkServerUrl=https://<app>.fly.dev \
  --no-parallel --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1024m
```

The container image and the free-tier host configuration keep the data volume and the bind address
explicit:

```dockerfile
FROM oven/bun:1-alpine
WORKDIR /app
COPY package.json tsconfig.json ./
COPY src ./src
COPY public ./public
RUN mkdir -p /data && ln -s /data /app/data    # SQLite and evidence/ both land on the volume
ENV HOST=0.0.0.0 \
    PORT=8090 \
    DATA_DIR=/data
EXPOSE 8090
VOLUME ["/data"]
HEALTHCHECK CMD wget -qO- http://127.0.0.1:8090/api/health > /dev/null || exit 1
CMD ["bun", "run", "src/server.ts"]
```

The host configuration keeps the container's own port internal and terminates HTTPS in front of it:

```toml
# fly.toml (excerpt)
primary_region = "bom"

[http_service]
  internal_port = 8080
  force_https  = true

[[http_service.checks]]
  path = "/api/health"

[mounts]
  source      = "lifelink_data"
  destination = "/data"

[env]
  HOST = "0.0.0.0"
  PORT = "8080"
```

with `PIN_PEPPER` supplied as a platform secret rather than an environment variable in the image.

## 4.2 Screenshots with Description

The figures below are the screens of the working system. Where a figure is captured from the running
system, the file is referenced; phone screens are captured from the debug build on a device or
emulator.

**Fig. 4.1 — Home screen, armed.** A single circular SOS control with the two protection switches
below it (crash detection, women safety), the guardians entry, the citizen report button and the last
alert status card. The status card is the user's proof that the system is actually armed, not merely
installed.

**Fig. 4.2 — Settings, crash detection.** Threshold slider from 1.8 g to 5.0 g, countdown length,
guardians list, server URL field and the note that explains the power-button gesture. Keeping the
threshold visible is a deliberate design decision: the user is told what the detector is thinking.

**Fig. 4.3 — Countdown screen.** Full-screen red alarm over the lock screen with the remaining seconds,
the impact and confidence values that produced it, an “I'M OK — CANCEL” button and the line “press
power 3× if the screen is broken”. This is the only screen in the system that is designed to be read
in one second by a frightened person.

**Fig. 4.4 — Crash alert delivered.** Notification and in-app status showing the alert id, the assigned
unit with distance and ETA, the selected hospital with bed counts, and the private tracking link.

**Fig. 4.5 — Power-button cancellation.** The notification that appears after three power presses:
“False alarm cancelled — responders and family see you are safe”, with the incident now CANCELLED in
the console and on the family page.

**Fig. 4.6 — Responder console, live queue.** Left: incident list ordered by open-first then newest,
each row carrying kind, source, casualty level, victim, blood group, assigned unit and age of the
incident. Centre: map with the GPS trail. Right: details, medical notes and the action buttons
(acknowledge, en route, on scene, triage, resolve).

**Fig. 4.7 — Triage and bed reservation.** Casualty level P1–P4, notes field, hospital picker with live
bed and ICU counts, transport mode, and the “reserve bed” action that decrements the facility's count
in the same request.

**Fig. 4.8 — Family tracking page (`/t/<token>`).** Read-only live view for a guardian: status
timeline, map, hospital name and phone, responding unit, and one-tap call buttons. No login, no app
install — the 9-byte token in the SMS is the capability.

**Fig. 4.9 — Cancelled incident in the console.** A closed accident with the cancellation reason
recorded in the audit trail, showing the complete event log from ALERT_CREATED to CANCELLED with actor
and time.

![Fig. 4.9 — Cancelled incident in the responder console](../shots/console-cancelled.png)

**Fig. 4.10 — Evidence clip playback.** The 12-second audio clip attached by a women-safety alert,
available only to a responder session or the holder of the track token.

## 4.3 Results and Discussion

### 4.3.1 What was verified, and how

| Check | Command / method | Result |
|---|---|---|
| Server API integration | `bun run smoke-test.ts` | 38 / 38 checks passed |
| Crash detector + keyword matcher | `./gradlew :app:testDebugUnitTest` | 14 unit tests passed |
| Android build | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| Signed release build | `assembleRelease` with release keystore, then `apksigner verify --print-certs` | Verified; SHA-256 of signer certificate recorded |
| APK contents | `aapt2 dump badging` | `com.resq.sos`, versionCode 1, label LIFE-LINK, minSdk 26; DEX contains the hosted URL, not the emulator address |
| Container | `docker build`, then run with a volume | `/api/health` → 200 `{"ok":true,…}`; `/app/data` resolves to `/data`; `resq.db` and evidence persisted on the volume |
| Health endpoint | `GET /api/health` | 200 with live counts (7 alerts, 15 hospitals, 4 responders) |
| Console and landing page | `GET /console`, `GET /` | 200 `text/html` |
| Hosting configuration | `fly.toml` parsed with `tomllib` | Valid; region, 512 MB machine, `/data` mount, `HOST=0.0.0.0`, port 8080 |

### 4.3.2 Timing behaviour

| Property | Value | Source |
|---|---|---|
| Sensor sample rate | ~50 Hz (`SENSOR_DELAY_GAME`) | sensor registration |
| Impact detection latency | one sample (≈20 ms) | detector loop |
| Decision latency after impact | 1 s stillness + evaluation (~1.0–1.1 s) | `stillDurationMs` |
| Maximum settle window | 4 s | `settleWindowMs` |
| Dispatch threshold | confidence ≥ 0.55 | `MIN_CONFIDENCE` |
| Countdown | 20 s default (user adjustable) | `prefs.countdownSeconds` |
| Cooldown between alerts | 60 s | `cooldownMs` |
| Location ping interval | 5 s | `LiveTrackingService` |
| Realtime push latency | one WebSocket frame, same request | `transition()` → `toAudience` |
| Session lifetime | 12 h | `sessions.expires_at` |
| Power-button cancel window | 3 presses / 4 s; 10 min after dispatch | `PowerButtonCancel`, `POWER_CANCEL_WINDOW_MS` |

### 4.3.3 Discussion

**The still-period criterion is the single most valuable design decision.** A threshold-only detector
cannot distinguish a road impact from a dropped phone, because both produce a spike. The still period
turns the decision from “was there a spike?” into “was there a spike after which the device stopped?”,
which is almost exactly the physical definition of a collision. The cost is sensitivity: a phone in a
bag, or a rider thrown clear with the phone in a loose pocket, can be damped below threshold. That
trade-off is accepted explicitly, and mitigated by the manual SOS and the voice channel.

**The confidence score makes the detector tunable without retraining.** Raising the impact threshold
lowers sensitivity and raises specificity; the score's components move predictably because each has a
physical meaning. During development this meant threshold changes could be reasoned about instead of
guessed.

**Two independent cancel paths are what make automatic detection acceptable.** Automatic emergency
calling has a social cost: false alarms consume scarce ambulances. The siren plus twenty-second
countdown removes most false alarms while the user is present and can tap; the power-button gesture
removes the rest — including the case in which the phone has fallen and its display is dead, which is
the *most likely* moment for a false alarm and the *least* likely moment for a working touch screen.
Because the gesture uses display broadcasts, it needs no accessibility service, no root and no
special permission, and it cannot be spoofed by another app.

**Explainability mattered for verification.** Every alert stores `impact_g`, `rotation_rate`,
`speed_kmh` and `confidence`. When a detection looks wrong, the numbers say why, and the same numbers
are shown to the responder as corroboration. A black-box verdict would have made this project
untestable on the hardware available.

**The back end's zero-dependency choice paid for itself.** With no npm install, the server starts
from a clean checkout in one command on any machine, the Docker image builds in seconds without a
network fetch of dependencies, and there is no native module to break on Windows — which is exactly
the failure mode that consumes a demo day.

**Honest finding about device testing.** The application compiles, builds a signed release and passes
its unit and API tests, but the sensor and gesture paths were **not** exercised on a physical phone in
this work: no device or emulator was attached to the build machine, and a computer cannot produce an
accelerometer stream or a power-key event. The detector and the matcher are covered by unit tests with
synthetic input; the end-to-end paths (countdown → dispatch → console, three presses → cancellation)
remain to be confirmed on hardware. This is stated as a limitation in §4.5 rather than presented as a
verified result.

## 4.4 Conclusions

The project set out to close the notification gap that decides the outcome of a road accident, and it
does so with software that runs on hardware people already own. The following conclusions are
supported by the work.

1. A crash can be recognised reliably enough to act on from a single phone's inertial sensors **if**
   the decision is based on a temporal signature — impact, then stillness, inside a bounded window —
   rather than on an amplitude threshold.
2. A weighted, physically motivated confidence score makes such a detector tunable, testable and
   explainable, and lets a product expose its reasoning to the responder instead of hiding it.
3. Distress speech can be recognised across English, transliterated Hindi and Devanagari with a
   curated keyword list and a conservative edit distance, without training a model and without
   network dependence.
4. False alarms are the real barrier to automatic emergency calling, and they can be controlled by
   two mechanisms at different levels: a human-in-the-loop countdown for the present user, and a
   hardware-level gesture for the absent or injured user.
5. A validated life-cycle state machine with an append-only audit trail turns a notification app into
   an accountable dispatch system; the same state is seen by the casualty, the responder and the
   family at the same moment.
6. Offline-first delivery — queue plus SMS — is achievable in a few hundred lines and removes the
   single most common cause of a safety app failing silently.
7. A dependency-free back end is a practical engineering choice, not a stunt: it makes the system
   deployable by one person, in one container, on a free tier.

## 4.5 Limitations of Present Work

* **One IMU is not a reliability guarantee.** A phone in a bag, in a coat pocket or mounted loosely can
  damp the impact below threshold. A detector that never misses would have to fire on ordinary
  handling, so sensitivity was deliberately traded for specificity.
* **Display broadcasts are not a contract.** Some OEM firmware restricts background broadcasts, and
  aggressive battery optimisation can delay them. The gesture works on stock Android; on MIUI, Realme
  and similar ROMs the user must exclude the app from battery restrictions.
* **No learned model.** As explained in §1.1.6, the detector is rule-based. It has not been trained or
  benchmarked against a public crash corpus, so no accuracy, precision or recall figures can honestly
  be claimed for real traffic; only the unit-test behaviour on synthetic signatures is known.
* **The gesture is not discoverable on a dead screen.** A user who has never read the Settings note
  will not know to press the power button three times. The mitigation is documentation and the
  countdown notification text, not a technical one.
* **The speech recogniser belongs to the platform.** It requires a recogniser service (Google app or an
  offline language pack), its accuracy varies with accent and noise, and continuous recognition is
  blocked on some ROMs.
* **End-to-end sensor and gesture paths are unverified on hardware.** No device was attached during
  development; see §4.3.3.
* **Facility data is synthetic.** Bed counts and coordinates are a labelled demo dataset, not a live
  hospital feed; capacity changes only when a responder edits or reserves a bed.
* **Trust model is provisional.** Devices self-register with a client-supplied `deviceId`, so the
  “only the reporting device may cancel” rule is only as strong as the honesty of the client. Sessions
  are opaque but not bound to a device attestation.
* **Cleartext HTTP in the demo.** HTTPS is required before any use outside a controlled network; the
  app's network security configuration allows cleartext only for the demo build.
* **No push notifications.** Responders must have the console open; a browser tab is not a pager.

## 4.6 Scope for Future Work

1. **Learned crash detection.** Assemble a labelled corpus (public crash datasets plus instrumented
   vehicles and a controlled test track), extract the same feature vector — peak linear acceleration,
   rotation rate, free-fall duration, still duration, speed — and train a 1-D CNN or LSTM. Ship it
   alongside the rule base and compare precision and recall on the same test set.
2. **On-device wake-word engine.** Replace the platform recogniser with a small keyword-spotting model
   (Vosk or Porcupine) so distress detection works offline, in a noisy street, without sending audio
   to a cloud recogniser.
3. **Push notifications.** Firebase Cloud Messaging to a responder handset with an audible alarm,
   so dispatch does not depend on an open browser tab.
4. **Device attestation.** Play Integrity or a hardware-backed key per installation, so `deviceId` can
   no longer be forged and cancellation is cryptographically bound to the reporting device.
5. **Hospital integration.** An HL7/FHIR bed feed, or a minimal hospital-desk app, replacing the seeded
   capacity data — the console's workflow already matches what such a feed would drive.
6. **Emergency-number integration.** A structured payload to 112/108 (or a country-specific eCall
   gateway) instead of only an SMS to guardians.
7. **Wearable and vehicle channels.** A BLE crash beacon from a helmet or a vehicle OBD dongle would
   remove the “phone in a bag” blind spot, and the confidence model would accept it as one more
   independent evidence term.
8. **Multi-language keyword expansion.** Marathi, Tamil, Telugu and Bengali keyword sets with the same
   conservative fuzzy rule.
9. **Incident analytics.** A heat-map and response-time dashboard over `alerts` and `alert_events`, so a
   city or campus can measure the effect of the system instead of assuming it.
10. **Formal evaluation.** A controlled study with volunteers and a crash-test sled to publish real
    precision/recall and time-to-notification figures.

---

## References

[1] J. White, C. Thompson, H. Turner, B. Dougherty, D. C. Schmidt, “WreckWatch: Automatic Traffic
Accident Detection and Notification with Smartphones,” *Mobile Networks and Applications*, vol. 16,
no. 3, Springer, pp. 285–303, 2011.

[2] C. Thompson, J. White, B. Dougherty, A. Albright, D. C. Schmidt, “Using Smartphones to Detect Car
Accidents and Provide Situational Awareness to Emergency Responders,” *Mobile Wireless Middleware,
Operating Systems and Applications (MOBILWARE)*, Springer, pp. 29–42, 2010.

[3] J. Eriksson, L. Girod, B. Hull, “The Pothole Patrol: Using a Mobile Sensor Network for Road
Surface Monitoring,” *Proceedings of the 6th International Conference on Mobile Systems, Applications
and Services (MobiSys)*, ACM, pp. 29–39, 2008.

[4] A. Mednis, G. Strazdins, R. Zviedris, G. Kanonirs, L. Selavo, “Real Time Pothole Detection Using
Android Smartphones with Accelerometers,” *International Conference on Distributed Computing in
Sensor Systems and Workshops (DCOSS)*, IEEE, 2011.

[5] P. Mohan, V. N. Padmanabhan, R. Ramjee, “Nericell: Rich Monitoring of Road and Traffic Conditions
using Mobile Smartphones,” *Proceedings of the 6th ACM Conference on Embedded Network Sensor
Systems (SenSys)*, pp. 323–336, 2008.

[6] A. Radford, J. W. Kim, T. Xu, G. Brockman, C. McLeavey, I. Sutskever, “Robust Speech Recognition
via Large-Scale Weak Supervision,” *arXiv:2212.04356*, 2022.

[7] V. I. Levenshtein, “Binary Codes Capable of Correcting Deletions, Insertions and Reversals,”
*Soviet Physics Doklady*, vol. 10, no. 8, pp. 707–710, 1966.

[8] R. W. Sinnott, “Virtues of the Haversine,” *Sky and Telescope*, vol. 68, no. 2, p. 159, 1984.

[9] S. Bird, E. Klein, E. Loper, *Natural Language Processing with Python*, O'Reilly Media, 2009.

[10] World Health Organization, *Global Status Report on Road Safety 2023*, Geneva, 2023.

[11] Ministry of Road Transport and Highways, Government of India, *Road Accidents in India — Annual
Report*, New Delhi.

[12] Android Developers, “Sensors Overview,” “SpeechRecognizer,” “Foreground services,” and “Notifications
with full-screen intents,” Android Platform Documentation, Google.

[13] Bun Documentation, “Bun.serve, WebSockets and bun:sqlite,” Oven, 2024.

[14] Android Developers, “Jetpack Compose — Android's recommended modern toolkit for building native
UI,” Google.

---

## Annexure

### Annexure A — System configuration values

| Parameter | Default | Where |
|---|---|---|
| Impact threshold | 2.7 g (user 1.8–5.0 g) | `CrashDetector.impactThresholdG`, Settings |
| Rotation threshold | 2.5 rad/s | `CrashDetector.rotationThreshold` |
| Stillness threshold / duration | 0.32 g / 1000 ms | `CrashDetector` |
| Settle window | 4000 ms | `CrashDetector.settleWindowMs` |
| Free-fall threshold / look-back | 0.35 g / 1500 ms | `CrashDetector` |
| Cooldown | 60 000 ms | `CrashDetector.cooldownMs` |
| Minimum confidence to dispatch | 0.55 | `CrashMonitorService.MIN_CONFIDENCE` |
| Countdown | 20 s (adjustable) | `Prefs.countdownSeconds` |
| Power-button presses / window | 3 / 4000 ms | `PowerButtonCancel` |
| Post-dispatch cancel window | 10 min | `POWER_CANCEL_WINDOW_MS` |
| Keyword cooldown | 20 s | `WomenSafetyService` |
| Shake trigger | 5 peaks > 19 m/s² in 3 s | `WomenSafetyService` |
| Evidence clip | 12 s AAC, ≤ 6 MB upload | `WomenSafetyService`, `/audio` |
| Location ping | 5 s | `LiveTrackingService` |
| Session lifetime | 12 h | `sessions.expires_at` |
| GPS trail retention | newest 500 points per alert | `pushLocation` |

### Annexure B — API surface

| Method | Path | Auth | Purpose |
|---|---|---|---|
| GET | `/api/health` | — | Liveness, counts |
| GET | `/api/config` | — | Emergency numbers, demo-data flag |
| POST | `/api/alerts` | device | Create alert; auto-dispatch for accidents with coordinates |
| GET | `/api/alerts` | responder | Filtered queue |
| GET | `/api/alerts/:id` | responder / token / device | One incident with trail |
| POST | `/api/alerts/:id/cancel` | device / track token / citizen | Retract an alert |
| POST | `/api/alerts/:id/location` | device | GPS ping |
| POST | `/api/alerts/:id/audio` | device | Evidence clip (≤ 6 MB) |
| POST | `/api/alerts/:id/ack` · `/enroute` · `/onscene` · `/triage` · `/resolve` | responder | Life cycle |
| POST | `/api/alerts/:id/reserve-bed` | responder | Reserve a real bed row |
| GET | `/api/hospitals/nearby` | — | Distance, ETA, beds, ICU, trauma |
| GET | `/api/police/nearby` | — | Nearest station |
| POST | `/api/responder/login` · `/register` | — | Badge + PIN |
| GET | `/api/responder/queue` | responder | First paint for the console |
| GET | `/api/citizen/alerts` | device | Own history |
| POST | `/api/citizen/sos` | citizen | Self-report |
| GET | `/api/citizen/feed` | citizen / family | Scoped feed |
| GET | `/api/track/:token` | track token | Public family view |
| GET | `/api/stats` | responder | Averages and counts |
| WS | `/ws?role=responder\|follow\|citizen&token=` | token | Real-time events |

### Annexure C — Commands used to build and verify

```bash
# back end
cd server
bun run src/server.ts                     # http://127.0.0.1:8090
HOST=0.0.0.0 bun run src/server.ts        # reachable from a phone on the LAN
bun run smoke-test.ts                     # 38 API checks

# android
cd android
./gradlew.bat :app:assembleDebug
./gradlew.bat :app:testDebugUnitTest
./gradlew.bat :app:installDebug
./gradlew.bat :app:assembleRelease -PlifelinkServerUrl=https://<app>.fly.dev \
  --no-parallel --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1024m

# container
docker build -t lifelink-server ./server
docker run -p 8090:8090 -v lifelink-data:/data -e PIN_PEPPER=<secret> lifelink-server
curl http://127.0.0.1:8090/api/health
```

### Annexure D — Abbreviations

| Abbreviation | Expansion |
|---|---|
| AI | Artificial Intelligence |
| APK | Android Package Kit |
| AUC | Area Under the Curve |
| DFD | Data Flow Diagram |
| ETA | Estimated Time of Arrival |
| FGS | Foreground Service |
| FSM | Finite State Machine |
| GPS | Global Positioning System |
| ICU | Intensive Care Unit |
| IMU | Inertial Measurement Unit |
| REST | Representational State Transfer |
| SMS | Short Message Service |
| SOS | Save Our Souls — distress call |
| SQL | Structured Query Language |
| WebSocket | Full-duplex TCP protocol used for push |

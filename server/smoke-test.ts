/**
 * End-to-end smoke test for the RESQ API.
 *   bun run src/server.ts        # in one terminal
 *   bun run smoke-test.ts        # in another (BASE_URL overrides http://127.0.0.1:8090)
 *
 * Exercises the real safety path: sensor alert -> responder ack -> triage with
 * bed reservation -> family tracking -> resolve, plus the women-safety flow.
 */
const BASE = process.env.BASE_URL ?? "http://127.0.0.1:8090";

let passed = 0;
let failed = 0;
const failures: string[] = [];

function check(name: string, condition: boolean, detail = ""): void {
  if (condition) {
    passed++;
    console.log(`  ✓ ${name}`);
  } else {
    failed++;
    failures.push(`${name}${detail ? ` — ${detail}` : ""}`);
    console.log(`  ✗ ${name}${detail ? ` — ${detail}` : ""}`);
  }
}

async function call(path: string, options: { method?: string; body?: unknown; token?: string } = {}) {
  const headers: Record<string, string> = {};
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  if (options.token) headers.Authorization = `Bearer ${options.token}`;
  const res = await fetch(`${BASE}${path}`, {
    method: options.method ?? "GET",
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  });
  const text = await res.text();
  let data: any = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = { raw: text };
  }
  return { status: res.status, data };
}

const DECCAN = { lat: 18.515, lng: 73.84 };
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

console.log(`\nRESQ smoke test → ${BASE}\n`);

// 1. health & dataset
const health = await call("/api/health");
check("health responds", health.status === 200 && health.data?.ok === true);
check("hospitals are seeded", (health.data?.counts?.hospitals ?? 0) >= 10, `got ${health.data?.counts?.hospitals}`);

const nearby = await call(`/api/hospitals/nearby?lat=${DECCAN.lat}&lng=${DECCAN.lng}&limit=5`);
check("nearby hospitals return distance + ETA", nearby.status === 200 && Array.isArray(nearby.data) && nearby.data.length > 0 && nearby.data[0].etaMinutes > 0);
check(
  "nearby hospitals sorted by distance",
  Array.isArray(nearby.data) && nearby.data.every((h: any, i: number) => i === 0 || h.distanceKm >= nearby.data[i - 1].distanceKm - 2),
  JSON.stringify(nearby.data).slice(0, 200),
);

// 2. device raises an accident alert (what the Android sensor service posts)
const accident = await call("/api/alerts", {
  method: "POST",
  body: {
    kind: "ACCIDENT",
    source: "SENSOR",
    deviceId: "smoke-device-1",
    victimName: "Smoke Tester",
    victimPhone: "+919800000001",
    lat: DECCAN.lat,
    lng: DECCAN.lng,
    accuracy: 8,
    impactG: 4.6,
    rotationRate: 6.2,
    speedKmh: 54,
    confidence: 0.87,
    address: "Deccan Gymkhana, Pune",
    guardians: [
      { name: "Aai", phone: "+919800000002" },
      { name: "Bhai", phone: "+919800000003" },
    ],
  },
});
const alertId: string = accident.data?.id;
check("accident alert created", accident.status === 201 && Boolean(alertId));
check("alert starts as REPORTED", accident.data?.status === "REPORTED");
check("track token issued", typeof accident.data?.trackToken === "string" && accident.data.trackToken.length > 8);
check("guardians persisted", accident.data?.guardians?.length === 2);
check("nearest hospital suggested", (accident.data?.nearestHospitals?.length ?? 0) > 0);
check("nearest police attached", Boolean(accident.data?.policeStation?.name));
check("sensor signature stored", accident.data?.impactG === 4.6);

// 3. anonymous callers cannot read the queue
const unauthQueue = await call("/api/alerts");
check("queue rejects anonymous callers", unauthQueue.status === 401);

// 4. responder login
const badLogin = await call("/api/responder/login", { method: "POST", body: { badgeId: "RSP-101", pin: "0000" } });
check("wrong PIN is rejected", badLogin.status === 401);
const login = await call("/api/responder/login", { method: "POST", body: { badgeId: "RSP-101", pin: "4321" } });
const token: string = login.data?.token;
check("responder signs in", login.status === 200 && typeof token === "string" && login.data?.responder?.role === "AMBULANCE");

// 4b. role-based registration issues credentials that then log in
const newBadge = `TEST-${Date.now().toString(36).toUpperCase().slice(-6)}`;
const register = await call("/api/responder/register", {
  method: "POST",
  body: {
    badgeId: newBadge, pin: "7788", name: "Smoke Recruit", role: "POLICE",
    station: "Deccan", phone: "+919800000009",
  },
});
check(
  "staff account registers with a role",
  register.status === 201 && register.data?.responder?.role === "POLICE" &&
    typeof register.data?.token === "string" && register.data?.responder?.badgeId === newBadge,
);
const duplicate = await call("/api/responder/register", {
  method: "POST",
  body: { badgeId: newBadge, pin: "1111", name: "Copycat", role: "POLICE" },
});
check("duplicate badge is rejected", duplicate.status === 409);
const freshLogin = await call("/api/responder/login", {
  method: "POST",
  body: { badgeId: newBadge.toLowerCase(), pin: "7788" },
});
check("new credentials sign in", freshLogin.status === 200 && freshLogin.data?.responder?.badgeId === newBadge);
const freshWrongPin = await call("/api/responder/login", {
  method: "POST",
  body: { badgeId: newBadge, pin: "0000" },
});
check("new account rejects a wrong PIN", freshWrongPin.status === 401);
const citizenRole = await call("/api/responder/register", {
  method: "POST",
  body: { badgeId: `X-${Date.now().toString(36)}`, pin: "1234", name: "No Role", role: "CITIZEN" },
});
check("registration requires a staff role", citizenRole.status === 400);

// 5. queue contains the alert
const queue = await call("/api/responder/queue", { token });
check("queue lists the new alert", queue.status === 200 && queue.data.alerts.some((a: any) => a.id === alertId));
check("queue includes hospital availability", (queue.data?.hospitals?.length ?? 0) >= 10);

// 6. live location pings while the phone moves
const ping1 = await call(`/api/alerts/${alertId}/location`, {
  method: "POST",
  body: { lat: 18.5161, lng: 73.8412, accuracy: 6, speedKmh: 42 },
});
const ping2 = await call(`/api/alerts/${alertId}/location`, {
  method: "POST",
  body: { lat: 18.5173, lng: 73.8427, accuracy: 5, speedKmh: 38 },
});
check("live location accepted", ping1.status === 200 && ping2.status === 200);
const tracked = await call(`/api/track/${accident.data.trackToken}`);
check("family link resolves the incident", tracked.status === 200 && tracked.data.alert.id === alertId);
check("GPS trail is recorded", (tracked.data?.alert?.trail?.length ?? 0) >= 3);

// 7. responder lifecycle
const ack = await call(`/api/alerts/${alertId}/ack`, { method: "POST", body: {}, token });
check("acknowledge", ack.status === 200 && ack.data.status === "ACKNOWLEDGED" && Boolean(ack.data.responder));
const enroute = await call(`/api/alerts/${alertId}/enroute`, { method: "POST", body: {}, token });
check("en route", enroute.status === 200 && enroute.data.status === "EN_ROUTE");

const hospitalId = accident.data.nearestHospitals[0].id;
const bedsBefore = accident.data.nearestHospitals[0].availableBeds;
const onscene = await call(`/api/alerts/${alertId}/onscene`, {
  method: "POST",
  body: { lat: DECCAN.lat, lng: DECCAN.lng },
  token,
});
check("on scene", onscene.status === 200 && onscene.data.status === "ON_SCENE" && onscene.data.onSceneAt > 0);

const triage = await call(`/api/alerts/${alertId}/triage`, {
  method: "POST",
  body: {
    casualtyLevel: "P1",
    triageNotes: "GCS 12, head injury, bleeding controlled",
    hospitalId,
    transport: "AMBULANCE",
    reserveBed: true,
    icuRequired: false,
  },
  token,
});
check("triage accepted", triage.status === 200 && triage.data.casualtyLevel === "P1");
check("triage moves casualty to TRANSPORTING", triage.data.status === "TRANSPORTING");
check("destination hospital attached", triage.data.hospital?.id === hospitalId);

const hospitalAfter = await call(`/api/hospitals/${hospitalId}`);
check(
  "bed reserved at hospital",
  hospitalAfter.data.availableBeds === bedsBefore - 1,
  `${bedsBefore} -> ${hospitalAfter.data.availableBeds}`,
);

const badLevel = await call(`/api/alerts/${alertId}/triage`, {
  method: "POST",
  body: { casualtyLevel: "P9" },
  token,
});
check("invalid casualty level rejected", badLevel.status === 400);

const resolved = await call(`/api/alerts/${alertId}/resolve`, {
  method: "POST",
  body: { note: "Handed to ER" },
  token,
});
check("resolve", resolved.status === 200 && resolved.data.status === "RESOLVED");
const illegal = await call(`/api/alerts/${alertId}/ack`, { method: "POST", body: {}, token });
check("resolved alert cannot be re-opened", illegal.status === 200 && illegal.data.status === "RESOLVED");

// 8. women safety keyword alert + police context + victim cancel
const women = await call("/api/alerts", {
  method: "POST",
  body: {
    kind: "WOMEN_SAFETY",
    source: "VOICE",
    deviceId: "smoke-device-1",
    victimName: "Smoke Tester",
    lat: 18.5204,
    lng: 73.8567,
    accuracy: 12,
    note: "Keyword: 'help me'",
    guardians: [{ name: "Aai", phone: "+919800000002" }],
  },
});
check("women safety alert created", women.status === 201 && women.data.kind === "WOMEN_SAFETY");
check("police station resolved for women safety", Boolean(women.data?.policeStation?.phone));
const cancel = await call(`/api/alerts/${women.data.id}/cancel`, {
  method: "POST",
  body: { deviceId: "smoke-device-1", reason: "False positive, I am safe" },
});
check("victim can cancel their own alert", cancel.status === 200 && cancel.data.status === "CANCELLED");
const foreignCancel = await call(`/api/alerts/${women.data.id}/cancel`, {
  method: "POST",
  body: { deviceId: "someone-else" },
});
check("foreign device cannot cancel", foreignCancel.status === 401);

// 8b. citizen module: any emergency type + medical snapshot + own history
const medical = await call("/api/alerts", {
  method: "POST",
  body: {
    kind: "MEDICAL",
    source: "MANUAL",
    deviceId: "citizen-1",
    victimName: "Citizen One",
    victimPhone: "+919800000010",
    lat: 18.5089,
    lng: 73.926,
    accuracy: 15,
    bloodGroup: "B+",
    age: 34,
    medicalNotes: "Asthma, allergic to penicillin",
    note: "Chest pain, conscious",
    guardians: [],
  },
});
check("citizen reports a medical emergency", medical.status === 201 && medical.data.kind === "MEDICAL");
check(
  "medical profile travels with the alert",
  medical.data.bloodGroup === "B+" && medical.data.age === 34 && String(medical.data.medicalNotes).includes("penicillin"),
  JSON.stringify({ bg: medical.data.bloodGroup, age: medical.data.age }),
);

const history = await call("/api/citizen/alerts?deviceId=citizen-1");
check(
  "citizen sees their own emergency history",
  history.status === 200 && Array.isArray(history.data) && history.data.some((a: any) => a.id === medical.data.id),
);
check(
  "history does not leak other devices",
  Array.isArray(history.data) && history.data.every((a: any) => a.deviceId === "citizen-1"),
);
check("history requires a deviceId", (await call("/api/citizen/alerts")).status === 400);
check(
  "unknown emergency type rejected",
  (await call("/api/alerts", { method: "POST", body: { kind: "ALIEN", source: "MANUAL" } })).status === 400,
);

// 9. availability updates + stats
const availability = await call(`/api/hospitals/${hospitalId}/availability`, {
  method: "PUT",
  body: { availableBeds: 12, icuAvailable: 3 },
  token,
});
check("hospital availability update", availability.status === 200 && availability.data.availableBeds === 12);
const stats = await call("/api/stats", { token });
check("stats endpoint", stats.status === 200 && stats.data.alertsTotal >= 2);
check("stats tracks average ack time", typeof stats.data.avgAckSeconds === "number");

// 10. static console assets
const consolePage = await fetch(`${BASE}/console`);
const consoleHtml = await consolePage.text();
check("console page served", consolePage.status === 200 && consoleHtml.includes("RESQ Dispatch"));
const trackPage = await fetch(`${BASE}/t/${accident.data.trackToken}`);
check("tracking page served", trackPage.status === 200 && (await trackPage.text()).includes("RESQ Live"));

await sleep(50);

console.log(`\n${passed} passed, ${failed} failed`);
if (failures.length) {
  console.log("Failures:");
  failures.forEach((f) => console.log(`  - ${f}`));
}
process.exit(failed === 0 ? 0 : 1);

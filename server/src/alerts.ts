/**
 * Emergency alert lifecycle.
 *
 * REPORTED ──ack──> ACKNOWLEDGED ──enroute──> EN_ROUTE ──onscene──> ON_SCENE
 *    │                   │                       │                    │
 *    └── cancel          └── resolve            └── resolve          └── triage ──> TRANSPORTING ──> RESOLVED
 *
 * Every transition is validated, written to `alert_events` (audit trail) and
 * pushed to responders + the family tracking page in realtime.
 */
import { randomBytes } from "node:crypto";
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { db, audit } from "./db.ts";
import { resolveToken, requireResponder, requireStaff, type Responder } from "./auth.ts";
import { etaMinutes, haversineKm, round } from "./geo.ts";
import { getHospital, nearbyHospitals, reserveBed, presentHospital, type HospitalRow } from "./hospitals.ts";
import { toAudience, toCitizens, toCitizensFor, toResponders } from "./realtime.ts";
import type { Router } from "./router.ts";
import { badRequest, forbidden, json, notFound, unauthorized } from "./util/http.ts";

export type AlertKind = "ACCIDENT" | "WOMEN_SAFETY" | "MEDICAL" | "FIRE" | "ASSAULT" | "OTHER";
export type AlertSource = "SENSOR" | "VOICE" | "SHAKE" | "MANUAL";
export type AlertStatus =
  | "REPORTED" | "ACKNOWLEDGED" | "EN_ROUTE" | "ON_SCENE" | "TRANSPORTING" | "RESOLVED" | "CANCELLED";
export type CasualtyLevel = "P1" | "P2" | "P3" | "P4";

const KINDS: AlertKind[] = ["ACCIDENT", "WOMEN_SAFETY", "MEDICAL", "FIRE", "ASSAULT", "OTHER"];
const SOURCES: AlertSource[] = ["SENSOR", "VOICE", "SHAKE", "MANUAL"];
const CASUALTY_LEVELS: CasualtyLevel[] = ["P1", "P2", "P3", "P4"];

const FLOW: Record<AlertStatus, AlertStatus[]> = {
  REPORTED: ["ACKNOWLEDGED", "CANCELLED"],
  ACKNOWLEDGED: ["EN_ROUTE", "RESOLVED", "CANCELLED"],
  EN_ROUTE: ["ON_SCENE", "RESOLVED", "CANCELLED"],
  ON_SCENE: ["TRANSPORTING", "RESOLVED"],
  TRANSPORTING: ["RESOLVED"],
  RESOLVED: [],
  CANCELLED: [],
};

const OPEN_STATUSES: AlertStatus[] = ["REPORTED", "ACKNOWLEDGED", "EN_ROUTE", "ON_SCENE", "TRANSPORTING"];

export type AlertRow = {
  id: string; kind: AlertKind; source: AlertSource; status: AlertStatus;
  created_at: number; updated_at: number;
  lat: number | null; lng: number | null; accuracy: number | null; address: string | null;
  device_id: string | null; victim_name: string | null; victim_phone: string | null;
  blood_group: string | null; age: number | null; medical_notes: string | null;
  impact_g: number | null; rotation_rate: number | null; speed_kmh: number | null;
  confidence: number | null; note: string | null; guardians: string;
  police_station_id: string | null; hospital_id: string | null;
  casualty_level: CasualtyLevel | null; triage_notes: string | null; transport: string | null;
  responder_id: string | null; citizen_id: string | null;
  acknowledged_at: number | null; enroute_at: number | null;
  on_scene_at: number | null; resolved_at: number | null; resolved_note: string | null;
  cancelled_reason: string | null; track_token: string; audio_path: string | null;
};

export type Guardian = { name: string; phone: string };
type Point = { lat: number; lng: number; accuracy?: number | null; speed?: number | null; at: number };

export type AlertDto = ReturnType<typeof presentAlert>;

function num(value: unknown): number | null {
  const n = typeof value === "string" ? Number(value) : value;
  return typeof n === "number" && Number.isFinite(n) ? n : null;
}

function parseGuardians(raw: unknown): Guardian[] {
  if (!Array.isArray(raw)) return [];
  return raw
    .slice(0, 6)
    .map((g: any) => ({
      name: String(g?.name ?? "Guardian").slice(0, 60),
      phone: String(g?.phone ?? "").replace(/[^\d+]/g, "").slice(0, 16),
    }))
    .filter((g) => g.phone.length >= 3);
}

type UnitRow = {
  id: string; badge_id: string; name: string; role: string; station: string; phone: string;
  lat: number | null; lng: number | null;
};

/**
 * Closest staffed ambulance base to the casualty. Only units that have a base
 * position take part, so a newly registered crew without one never wins at "0 km".
 */
export function nearestUnit(lat: number, lng: number) {
  const rows = db
    .query(
      `SELECT id, badge_id, name, role, station, phone, lat, lng FROM responders
       WHERE active = 1 AND role = 'AMBULANCE' AND lat IS NOT NULL AND lng IS NOT NULL`,
    )
    .all() as UnitRow[];
  if (!rows.length) return null;
  return rows
    .map((r) => {
      const distanceKm = round(haversineKm(lat, lng, r.lat!, r.lng!), 2);
      return {
        id: r.id,
        badgeId: r.badge_id,
        name: r.name,
        station: r.station,
        phone: r.phone,
        distanceKm,
        etaMinutes: etaMinutes(distanceKm),
      };
    })
    .sort((a, b) => a.distanceKm - b.distanceKm)[0];
}

/** Assigned unit with how far it is from the incident right now. */
function unitDetail(id: string | null, lat: number | null, lng: number | null) {
  if (!id) return null;
  const row = db
    .query(
      `SELECT id, badge_id, name, role, station, phone, lat, lng FROM responders WHERE id = ?`,
    )
    .get(id) as UnitRow | null;
  if (!row) return null;
  const distanceKm =
    lat != null && lng != null && row.lat != null && row.lng != null
      ? round(haversineKm(lat, lng, row.lat, row.lng), 2)
      : null;
  return {
    id: row.id,
    badgeId: row.badge_id,
    name: row.name,
    station: row.station,
    phone: row.phone,
    lat: row.lat,
    lng: row.lng,
    distanceKm,
    etaMinutes: distanceKm == null ? null : etaMinutes(distanceKm),
  };
}

export function nearestPolice(lat: number, lng: number) {
  const rows = db.query(`SELECT * FROM police_stations`).all() as {
    id: string; name: string; zone: string; lat: number; lng: number; phone: string;
  }[];
  if (!rows.length) return null;
  return rows
    .map((p) => ({ ...p, distanceKm: round(haversineKm(lat, lng, p.lat, p.lng), 2) }))
    .sort((a, b) => a.distanceKm - b.distanceKm)[0];
}

function trail(alertId: string, limit = 200): Point[] {
  return db
    .query(
      `SELECT lat, lng, accuracy, speed, at FROM alert_locations
       WHERE alert_id = ? ORDER BY at DESC LIMIT ?`,
    )
    .all(alertId, limit)
    .reverse() as Point[];
}

function events(alertId: string) {
  return db
    .query(`SELECT type, actor, note, at FROM alert_events WHERE alert_id = ? ORDER BY at ASC`)
    .all(alertId) as { type: string; actor: string; note: string; at: number }[];
}

function responderName(id: string | null): string | null {
  if (!id) return null;
  const row = db.query(`SELECT name, badge_id FROM responders WHERE id = ?`).get(id) as
    | { name: string; badge_id: string }
    | null;
  return row ? `${row.name} (${row.badge_id})` : null;
}

export function presentAlert(row: AlertRow, opts: { origin?: string; withTrail?: boolean } = {}) {
  const origin = opts.origin ?? "";
  const police = row.police_station_id
    ? (db.query(`SELECT * FROM police_stations WHERE id = ?`).get(row.police_station_id) as any)
    : null;
  const hospital = row.hospital_id
    ? getHospital(row.hospital_id, row.lat ?? undefined, row.lng ?? undefined)
    : null;

  return {
    id: row.id,
    kind: row.kind,
    source: row.source,
    status: row.status,
    isOpen: OPEN_STATUSES.includes(row.status),
    createdAt: row.created_at,
    updatedAt: row.updated_at,
    lat: row.lat,
    lng: row.lng,
    accuracy: row.accuracy,
    address: row.address,
    deviceId: row.device_id,
    victimName: row.victim_name,
    victimPhone: row.victim_phone,
    bloodGroup: row.blood_group,
    age: row.age,
    medicalNotes: row.medical_notes,
    impactG: row.impact_g,
    rotationRate: row.rotation_rate,
    speedKmh: row.speed_kmh,
    confidence: row.confidence,
    note: row.note,
    guardians: JSON.parse(row.guardians || "[]") as Guardian[],
    casualtyLevel: row.casualty_level,
    triageNotes: row.triage_notes,
    transport: row.transport,
    hospital,
    nearestHospitals:
      row.lat != null && row.lng != null
        ? nearbyHospitals(row.lat, row.lng, { radiusKm: 30, limit: 4 })
        : [],
    policeStation: police
      ? { id: police.id, name: police.name, zone: police.zone, distanceKm: row.lat != null && row.lng != null ? round(haversineKm(row.lat, row.lng, police.lat, police.lng), 2) : null, phone: police.phone }
      : null,
    responder: responderName(row.responder_id),
    /** Nearest unit auto-assigned when the accident came in (or the unit that claimed it). */
    assignedUnit: unitDetail(row.responder_id, row.lat, row.lng),
    /** Set when the alert was raised by the injured person themselves from their citizen account. */
    citizenId: row.citizen_id ?? null,
    acknowledgedAt: row.acknowledged_at,
    enrouteAt: row.enroute_at,
    onSceneAt: row.on_scene_at,
    resolvedAt: row.resolved_at,
    resolvedNote: row.resolved_note,
    cancelledReason: row.cancelled_reason,
    trackToken: row.track_token,
    trackUrl: `${origin}/t/${row.track_token}`,
    audioUrl: row.audio_path ? `/api/alerts/${row.id}/audio` : null,
    ageSeconds: Math.max(0, Math.round((Date.now() - row.created_at) / 1000)),
    events: events(row.id),
    trail: opts.withTrail ? trail(row.id) : undefined,
  };
}

function getRow(id: string): AlertRow {
  const row = db.query(`SELECT * FROM alerts WHERE id = ?`).get(id) as AlertRow | null;
  if (!row) throw notFound("Alert not found");
  return row;
}

function broadcastAlert(row: AlertRow, origin: string, event: string): void {
  const payload = presentAlert(row, { origin });
  toAudience(row.id, event, payload);
}

function transition(
  row: AlertRow,
  to: AlertStatus,
  patch: Record<string, unknown>,
  actor: string,
  note: string,
  origin: string,
): AlertRow {
  if (!FLOW[row.status].includes(to)) {
    throw badRequest(`Cannot move an alert from ${row.status} to ${to}`);
  }
  const fields = { ...patch, status: to, updated_at: Date.now() };
  const keys = Object.keys(fields);
  db.query(`UPDATE alerts SET ${keys.map((k) => `${k} = ?`).join(", ")} WHERE id = ?`)
    .run(...keys.map((k) => (fields as any)[k]), row.id);
  audit(row.id, to, actor, note);
  const updated = getRow(row.id);
  broadcastAlert(updated, origin, "alert:update");
  // citizens and the family watching this person follow the accident to its end
  if (updated.kind === "ACCIDENT") {
    toCitizens("alert:update", presentAlert(updated, { origin }));
  }
  console.log(`[alert] ${row.id} ${row.status} -> ${to} by ${actor}`);
  return updated;
}

function authorizeOwner(row: AlertRow, url: URL, body: any, responderId?: string | null): void {
  const token = url.searchParams.get("trackToken") ?? body?.trackToken;
  const deviceId = url.searchParams.get("deviceId") ?? body?.deviceId;
  if (token && token === row.track_token) return;
  if (deviceId && row.device_id && deviceId === row.device_id) return;
  // the citizen who raised the SOS from their own account may close it
  if (responderId && row.citizen_id === responderId) return;
  throw unauthorized("Only the reporting device can do that");
}

export function createAlert(payload: any, origin: string, ip: string) {
  const kind = String(payload.kind ?? "").toUpperCase() as AlertKind;
  if (!KINDS.includes(kind)) throw badRequest(`kind must be one of ${KINDS.join(", ")}`);

  const source = String(payload.source ?? "MANUAL").toUpperCase() as AlertSource;
  if (!SOURCES.includes(source)) throw badRequest(`source must be one of ${SOURCES.join(", ")}`);

  const lat = num(payload.lat);
  const lng = num(payload.lng);
  if ((lat === null) !== (lng === null)) throw badRequest("Provide both lat and lng, or neither");
  if (lat !== null && (Math.abs(lat) > 90 || Math.abs(lng!) > 180)) throw badRequest("lat/lng out of range");

  const ageRaw = num(payload.age);
  if (ageRaw !== null && (ageRaw < 0 || ageRaw > 120)) throw badRequest("age must be between 0 and 120");
  const bloodGroup = payload.bloodGroup
    ? String(payload.bloodGroup).toUpperCase().replace(/[^A-Z+-]/g, "").slice(0, 8)
    : null;
  const medicalNotes = payload.medicalNotes ? String(payload.medicalNotes).slice(0, 300) : null;

  const now = Date.now();
  const id = `AL-${now.toString(36).toUpperCase()}-${randomBytes(2).toString("hex").toUpperCase()}`;
  const trackToken = randomBytes(9).toString("base64url");
  const guardians = parseGuardians(payload.guardians);
  const police = lat !== null && lng !== null ? nearestPolice(lat, lng) : null;

  // An accident with coordinates is dispatched immediately: the closest ambulance
  // base and the closest hospital that actually has a free bed. A responder can
  // still claim the case or change the destination later.
  const unit = kind === "ACCIDENT" && lat !== null && lng !== null ? nearestUnit(lat, lng) : null;
  const facility =
    kind === "ACCIDENT" && lat !== null && lng !== null
      ? nearbyHospitals(lat, lng, { radiusKm: 40, limit: 1, bedsOnly: true })[0] ?? null
      : null;

  // Columns and values travel as one object, so a new field can never drift
  // out of sync with the placeholder list.
  const fields: Record<string, any> = {
    id,
    kind,
    source,
    status: "REPORTED",
    created_at: now,
    updated_at: now,
    lat,
    lng,
    accuracy: num(payload.accuracy),
    address: payload.address ? String(payload.address).slice(0, 220) : null,
    device_id: payload.deviceId ? String(payload.deviceId).slice(0, 80) : null,
    victim_name: payload.victimName ? String(payload.victimName).slice(0, 80) : null,
    victim_phone: payload.victimPhone ? String(payload.victimPhone).replace(/[^\d+]/g, "").slice(0, 16) : null,
    blood_group: bloodGroup,
    age: ageRaw === null ? null : Math.trunc(ageRaw),
    medical_notes: medicalNotes,
    impact_g: num(payload.impactG),
    rotation_rate: num(payload.rotationRate),
    speed_kmh: num(payload.speedKmh),
    confidence: num(payload.confidence),
    note: payload.note ? String(payload.note).slice(0, 400) : null,
    guardians: JSON.stringify(guardians),
    citizen_id: payload.citizenId ? String(payload.citizenId).slice(0, 40) : null,
    police_station_id: police?.id ?? null,
    responder_id: unit?.id ?? null,
    hospital_id: facility?.id ?? null,
    track_token: trackToken,
  };
  const columns = Object.keys(fields);
  db.query(
    `INSERT INTO alerts (${columns.join(", ")}) VALUES (${columns.map(() => "?").join(", ")})`,
  ).run(...columns.map((column) => fields[column]));

  audit(id, "ALERT_CREATED", source, payload.note ? String(payload.note).slice(0, 200) : `from ${ip}`);
  if (unit) {
    audit(id, "UNIT_ASSIGNED", "dispatch", `${unit.name} (${unit.badgeId}) · ${unit.distanceKm} km · ~${unit.etaMinutes} min`);
  }
  if (facility) {
    audit(
      id,
      "HOSPITAL_SELECTED",
      "dispatch",
      `${facility.name} · ${facility.availableBeds} beds / ${facility.icuAvailable} ICU · ${facility.distanceKm} km`,
    );
  }
  if (lat !== null && lng !== null) {
    db.query(`INSERT INTO alert_locations (alert_id, lat, lng, accuracy, speed, at) VALUES (?,?,?,?,?,?)`)
      .run(id, lat, lng, num(payload.accuracy), num(payload.speedKmh), now);
  }

  const row = getRow(id);
  broadcastAlert(row, origin, "alert:new");
  // accidents also go to citizen and family accounts, not just responders
  if (row.kind === "ACCIDENT") {
    toCitizens("alert:new", presentAlert(row, { origin }));
  }
  console.log(
    `[alert] NEW ${id} ${kind}/${source} at ${lat ?? "-"},${lng ?? "-"} ` +
      `guardians=${guardians.length} police=${police?.name ?? "n/a"} ` +
      `unit=${unit ? `${unit.badgeId} ${unit.distanceKm}km` : "n/a"} ` +
      `hospital=${facility ? `${facility.id} ${facility.availableBeds}b/${facility.icuAvailable}icu` : "n/a"}`,
  );
  return presentAlert(row, { origin, withTrail: true });
}

export function getAlertById(id: string, origin: string) {
  return presentAlert(getRow(id), { origin, withTrail: true });
}

export function listAlerts(url: URL, origin: string) {
  const statusParam = url.searchParams.get("status");
  const kind = url.searchParams.get("kind");
  const limit = Math.min(Number(url.searchParams.get("limit") ?? 50) || 50, 200);

  const where: string[] = [];
  const args: any[] = [];
  if (statusParam) {
    const statuses = statusParam.split(",").map((s) => s.trim().toUpperCase()).filter(Boolean);
    where.push(`status IN (${statuses.map(() => "?").join(",")})`);
    args.push(...statuses);
  }
  if (kind) {
    where.push(`kind = ?`);
    args.push(kind.toUpperCase());
  }

  const rows = db
    .query(
      `SELECT * FROM alerts ${where.length ? "WHERE " + where.join(" AND ") : ""}
       ORDER BY CASE WHEN status IN ('REPORTED','ACKNOWLEDGED','EN_ROUTE','ON_SCENE','TRANSPORTING') THEN 0 ELSE 1 END,
                created_at DESC
       LIMIT ?`,
    )
    .all(...args, limit) as AlertRow[];

  return rows.map((r) => presentAlert(r, { origin }));
}

export function cancelAlert(id: string, url: URL, body: any, origin: string, responderId?: string | null) {
  const row = getRow(id);
  // authorise first: an unauthorised caller must not learn the alert's state
  authorizeOwner(row, url, body, responderId);
  if (row.status === "CANCELLED" || row.status === "RESOLVED") throw badRequest(`Alert is already ${row.status}`);
  const reason = String(body.reason ?? "Cancelled by the person who raised the alert").slice(0, 200);
  const updated = transition(row, "CANCELLED", { cancelled_reason: reason, resolved_at: Date.now() }, "victim", reason, origin);
  return presentAlert(updated, { origin });
}

export function pushLocation(id: string, body: any, origin: string) {
  const row = getRow(id);
  if (row.status === "RESOLVED" || row.status === "CANCELLED") {
    throw badRequest(`Alert is already ${row.status}`);
  }
  const lat = num(body.lat);
  const lng = num(body.lng);
  if (lat === null || lng === null) throw badRequest("lat and lng are required");

  const now = Date.now();
  const accuracy = num(body.accuracy);
  const speed = num(body.speedKmh ?? body.speed);
  db.query(`INSERT INTO alert_locations (alert_id, lat, lng, accuracy, speed, at) VALUES (?,?,?,?,?,?)`)
    .run(id, lat, lng, accuracy, speed, now);
  db.query(`UPDATE alerts SET lat = ?, lng = ?, accuracy = ?, updated_at = ? WHERE id = ?`)
    .run(lat, lng, accuracy, now, id);

  // keep the trail bounded so a long incident cannot bloat the DB
  const { n } = db.query(`SELECT COUNT(*) AS n FROM alert_locations WHERE alert_id = ?`).get(id) as { n: number };
  if (n > 800) {
    db.query(
      `DELETE FROM alert_locations WHERE alert_id = ? AND id NOT IN
         (SELECT id FROM alert_locations WHERE alert_id = ? ORDER BY at DESC LIMIT 500)`,
    ).run(id, id);
  }

  const updated = getRow(id);
  const payload = {
    alertId: id,
    lat, lng, accuracy, speedKmh: speed, at: now,
    trail: trail(id, 120),
    status: updated.status,
  };
  toAudience(id, "alert:location", payload);
  // the injured citizen and the family watching that number follow the same trail
  if (updated.kind === "ACCIDENT") {
    toCitizensFor(
      "alert:location",
      { victimPhone: updated.victim_phone, citizenId: updated.citizen_id },
      payload,
    );
  }
  return { ok: true, alertId: id, at: now };
}

const EVIDENCE_DIR = join(import.meta.dir, "..", "data", "evidence");
const MAX_AUDIO_BYTES = 6 * 1024 * 1024;

export async function uploadAudio(id: string, req: Request, origin: string) {
  const row = getRow(id);
  const length = Number(req.headers.get("content-length") ?? 0);
  if (length > MAX_AUDIO_BYTES) throw badRequest("Audio clip is too large (max 6 MB)");

  const bytes = new Uint8Array(await req.arrayBuffer());
  if (!bytes.length) throw badRequest("Empty audio body");
  if (bytes.length > MAX_AUDIO_BYTES) throw badRequest("Audio clip is too large (max 6 MB)");

  mkdirSync(EVIDENCE_DIR, { recursive: true });
  const isWav = (req.headers.get("content-type") ?? "").includes("wav");
  const file = join(EVIDENCE_DIR, `${id}${isWav ? ".wav" : ".m4a"}`);
  writeFileSync(file, bytes);

  db.query(`UPDATE alerts SET audio_path = ?, updated_at = ? WHERE id = ?`).run(file, Date.now(), id);
  audit(id, "EVIDENCE_ATTACHED", "device", `${Math.round(bytes.length / 1024)} KB audio clip`);
  broadcastAlert(getRow(id), origin, "alert:update");
  return { ok: true, audioUrl: `/api/alerts/${id}/audio`, bytes: bytes.length };
}

export function validateCasualty(level: unknown): CasualtyLevel {
  const value = String(level ?? "").toUpperCase() as CasualtyLevel;
  if (!CASUALTY_LEVELS.includes(value)) throw badRequest(`casualtyLevel must be one of ${CASUALTY_LEVELS.join(", ")}`);
  return value;
}

/** Dispatch actions (ack, en route, triage, resolve) are staff-only. */
function responderAction(req: Request): Responder {
  return requireStaff(req);
}

export function registerAlertRoutes(api: Router): void {
  /**
   * A citizen's own emergency history. Self-identified by the reporting device:
   * the same trust level as cancelling one's own alert (see ARCHITECTURE §8).
   */
  api.get("/api/citizen/alerts", ({ url }) => {
    const deviceId = url.searchParams.get("deviceId")?.trim();
    if (!deviceId) throw badRequest("deviceId is required");
    const limit = Math.min(Number(url.searchParams.get("limit") ?? 20) || 20, 100);
    const rows = db
      .query(`SELECT * FROM alerts WHERE device_id = ? ORDER BY created_at DESC LIMIT ?`)
      .all(deviceId, limit) as AlertRow[];
    return json(rows.map((r) => presentAlert(r, { origin: url.origin })));
  });

  api.post("/api/alerts", ({ body, url, req }) => {
    const ip = req.headers.get("x-forwarded-for") ?? "device";
    return json(createAlert(body, url.origin, ip), 201);
  });

  api.get("/api/alerts", ({ url }) => {
    const responder = resolveToken(new URL(url).searchParams.get("token"));
    if (!responder) throw unauthorized("Responder session required to browse the queue");
    return json(listAlerts(url, url.origin));
  });

  api.get("/api/alerts/:id", ({ params, url }) => {
    const row = getRow(params.id);
    const responder = resolveToken(url.searchParams.get("token"));
    const isOwner =
      url.searchParams.get("trackToken") === row.track_token ||
      (url.searchParams.get("deviceId") && url.searchParams.get("deviceId") === row.device_id);
    if (!responder && !isOwner) throw unauthorized("Provide a responder session or the track token");
    return json(presentAlert(row, { origin: url.origin, withTrail: true }));
  });

  api.post("/api/alerts/:id/cancel", ({ params, url, body }) =>
    json(cancelAlert(params.id, url, body, url.origin, resolveToken(url.searchParams.get("token"))?.id)),
  );

  api.post("/api/alerts/:id/location", ({ params, body, url }) =>
    json(pushLocation(params.id, body, url.origin)),
  );

  api.post("/api/alerts/:id/audio", async ({ params, req, url }) =>
    json(await uploadAudio(params.id, req, url.origin), 201),
  );

  api.get("/api/alerts/:id/audio", ({ params, url }) => {
    const row = getRow(params.id);
    const responder = resolveToken(url.searchParams.get("token"));
    const isOwner = url.searchParams.get("trackToken") === row.track_token;
    if (!responder && !isOwner) throw unauthorized("Not allowed to read this evidence clip");
    if (!row.audio_path) throw notFound("No audio evidence for this alert");
    const file = Bun.file(row.audio_path);
    return new Response(file, { headers: { "Content-Type": "audio/mp4", "Cache-Control": "no-store" } });
  });

  api.post("/api/alerts/:id/ack", ({ params, req, url }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    if (row.status === "REPORTED") {
      transition(row, "ACKNOWLEDGED", { responder_id: responder.id, acknowledged_at: Date.now() }, responder.badgeId, "Acknowledged by responder", url.origin);
    } else {
      // re-claim by another unit keeps the same status but records the change
      db.query(`UPDATE alerts SET responder_id = ?, updated_at = ? WHERE id = ?`).run(responder.id, Date.now(), params.id);
      audit(params.id, "REASSIGNED", responder.badgeId, "Responder took over the case");
      broadcastAlert(getRow(params.id), url.origin, "alert:update");
    }
    return json(presentAlert(getRow(params.id), { origin: url.origin }));
  });

  api.post("/api/alerts/:id/enroute", ({ params, req, url }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    const updated = transition(row, "EN_ROUTE", { responder_id: responder.id, enroute_at: Date.now() }, responder.badgeId, "Unit is en route", url.origin);
    return json(presentAlert(updated, { origin: url.origin }));
  });

  api.post("/api/alerts/:id/onscene", ({ params, req, url, body }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    const patch: Record<string, unknown> = { on_scene_at: Date.now(), responder_id: responder.id };
    if (num(body.lat) !== null && num(body.lng) !== null) {
      patch.lat = num(body.lat);
      patch.lng = num(body.lng);
    }
    const updated = transition(row, "ON_SCENE", patch, responder.badgeId, "Responder on scene, verifying casualty", url.origin);
    return json(presentAlert(updated, { origin: url.origin }));
  });

  api.post("/api/alerts/:id/triage", ({ params, req, url, body }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    const level = validateCasualty(body.casualtyLevel);
    const notes = String(body.triageNotes ?? "").slice(0, 600);

    let hospitalId = row.hospital_id;
    if (body.hospitalId) {
      const hospital = getHospital(String(body.hospitalId));
      if (!hospital) throw notFound("Selected hospital does not exist");
      hospitalId = hospital.id;
    }
    const transport = body.transport ? String(body.transport).toUpperCase().slice(0, 20) : row.transport;

    if (body.reserveBed && hospitalId) {
      reserveBed(hospitalId, Boolean(body.icuRequired), `${responder.badgeId} via triage`);
    }

    const patch = {
      casualty_level: level,
      triage_notes: notes,
      hospital_id: hospitalId,
      transport,
      responder_id: responder.id,
    };

    let updated: AlertRow;
    if (hospitalId && (row.status === "ON_SCENE" || row.status === "EN_ROUTE" || row.status === "ACKNOWLEDGED")) {
      updated = transition(row, "TRANSPORTING", patch, responder.badgeId, `Triage ${level}${hospitalId ? ` -> ${hospitalId}` : ""}. ${notes}`, url.origin);
    } else {
      db.query(
        `UPDATE alerts SET casualty_level = ?, triage_notes = ?, hospital_id = ?, transport = ?, responder_id = ?, updated_at = ? WHERE id = ?`,
      ).run(level, notes, hospitalId, transport, responder.id, Date.now(), params.id);
      audit(params.id, "TRIAGE", responder.badgeId, `Casualty ${level}. ${notes}`);
      broadcastAlert(getRow(params.id), url.origin, "alert:update");
      updated = getRow(params.id);
    }
    return json(presentAlert(updated, { origin: url.origin }));
  });

  api.post("/api/alerts/:id/reserve-bed", ({ params, req, url, body }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    const hospitalId = String(body.hospitalId ?? "");
    if (!hospitalId) throw badRequest("hospitalId is required");
    const hospital = reserveBed(hospitalId, Boolean(body.icuRequired), responder.badgeId);
    db.query(`UPDATE alerts SET hospital_id = ?, updated_at = ? WHERE id = ?`).run(hospitalId, Date.now(), params.id);
    audit(params.id, "BED_RESERVED", responder.badgeId, `${Boolean(body.icuRequired) ? "ICU" : "General"} bed at ${hospital.name}`);
    toResponders("hospital:update", hospital);
    broadcastAlert(getRow(params.id), url.origin, "alert:update");
    return json({ alert: presentAlert(getRow(params.id), { origin: url.origin }), hospital });
  });

  api.post("/api/alerts/:id/resolve", ({ params, req, url, body }) => {
    const responder = responderAction(req);
    const row = getRow(params.id);
    const note = String(body.note ?? "Incident closed").slice(0, 300);
    const updated = transition(row, "RESOLVED", { resolved_at: Date.now(), resolved_note: note }, responder.badgeId, note, url.origin);
    return json(presentAlert(updated, { origin: url.origin }));
  });
}

export function openAlerts(origin: string) {
  const rows = db
    .query(`SELECT * FROM alerts WHERE status IN ('REPORTED','ACKNOWLEDGED','EN_ROUTE','ON_SCENE','TRANSPORTING') ORDER BY created_at DESC`)
    .all() as AlertRow[];
  return rows.map((r) => presentAlert(r, { origin }));
}

export function stats() {
  const total = (sql: string, ...args: any[]) => (db.query(sql).get(...args) as { n: number }).n;
  const byStatus = db.query(`SELECT status, COUNT(*) AS n FROM alerts GROUP BY status`).all() as { status: string; n: number }[];
  const byKind = db.query(`SELECT kind, COUNT(*) AS n FROM alerts GROUP BY kind`).all() as { kind: string; n: number }[];

  const acked = db
    .query(`SELECT AVG(acknowledged_at - created_at) AS ms FROM alerts WHERE acknowledged_at IS NOT NULL`)
    .get() as { ms: number | null };
  const arrived = db
    .query(`SELECT AVG(on_scene_at - created_at) AS ms FROM alerts WHERE on_scene_at IS NOT NULL`)
    .get() as { ms: number | null };

  return {
    alertsTotal: total(`SELECT COUNT(*) AS n FROM alerts`),
    alertsOpen: total(`SELECT COUNT(*) AS n FROM alerts WHERE status IN ('REPORTED','ACKNOWLEDGED','EN_ROUTE','ON_SCENE','TRANSPORTING')`),
    byStatus: Object.fromEntries(byStatus.map((r) => [r.status, r.n])),
    byKind: Object.fromEntries(byKind.map((r) => [r.kind, r.n])),
    avgAckSeconds: acked.ms ? Math.round(acked.ms / 1000) : null,
    avgOnSceneSeconds: arrived.ms ? Math.round(arrived.ms / 1000) : null,
    hospitalsWithBeds: total(`SELECT COUNT(*) AS n FROM hospitals WHERE available_beds > 0 OR icu_available > 0`),
    hospitalsTotal: total(`SELECT COUNT(*) AS n FROM hospitals`),
  };
}

export function hospitalSnapshot(): ReturnType<typeof presentHospital>[] {
  const rows = db.query(`SELECT * FROM hospitals WHERE active = 1 ORDER BY available_beds DESC`).all() as HospitalRow[];
  return rows.map((r) => presentHospital(r));
}

export { getRow as _getAlertRow, forbidden };

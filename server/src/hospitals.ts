/**
 * Hospital facility availability: nearest-facility search with distance, ETA,
 * beds, ICU capacity and trauma capability, plus bed reservation.
 */
import { db } from "./db.ts";
import { etaMinutes, haversineKm, round } from "./geo.ts";
import type { Router } from "./router.ts";
import { requireStaff } from "./auth.ts";
import { badRequest, json, notFound } from "./util/http.ts";

export type HospitalRow = {
  id: string; name: string; type: string; address: string; lat: number; lng: number;
  phone: string; total_beds: number; available_beds: number; icu_total: number;
  icu_available: number; trauma_level: number; specialties: string; updated_at: number;
};

export type HospitalDto = {
  id: string; name: string; type: string; address: string; phone: string;
  lat: number; lng: number;
  distanceKm: number | null; etaMinutes: number | null;
  totalBeds: number; availableBeds: number;
  icuTotal: number; icuAvailable: number;
  traumaLevel: number;
  specialties: string[];
  acceptsEmergency: boolean;
  updatedAt: number;
};

export function presentHospital(h: HospitalRow, lat?: number, lng?: number): HospitalDto {
  const hasOrigin = typeof lat === "number" && typeof lng === "number";
  const distanceKm = hasOrigin ? round(haversineKm(lat!, lng!, h.lat, h.lng), 2) : null;
  return {
    id: h.id,
    name: h.name,
    type: h.type,
    address: h.address,
    phone: h.phone,
    lat: h.lat,
    lng: h.lng,
    distanceKm,
    etaMinutes: distanceKm == null ? null : etaMinutes(distanceKm),
    totalBeds: h.total_beds,
    availableBeds: h.available_beds,
    icuTotal: h.icu_total,
    icuAvailable: h.icu_available,
    traumaLevel: h.trauma_level,
    specialties: h.specialties ? h.specialties.split(",").map((s) => s.trim()) : [],
    acceptsEmergency: h.available_beds > 0 || h.icu_available > 0,
    updatedAt: h.updated_at,
  };
}

export function getHospital(id: string, lat?: number, lng?: number): HospitalDto | null {
  const row = db.query(`SELECT * FROM hospitals WHERE id = ? AND active = 1`).get(id) as HospitalRow | null;
  return row ? presentHospital(row, lat, lng) : null;
}

/**
 * Nearest facilities, ranked by distance first and then by capability so a
 * trauma centre with a free ICU bed edges out a small clinic next door.
 */
export function nearbyHospitals(
  lat: number,
  lng: number,
  opts: { radiusKm?: number; limit?: number; icuOnly?: boolean; traumaOnly?: boolean; bedsOnly?: boolean } = {},
): HospitalDto[] {
  const { radiusKm = 25, limit = 8, icuOnly = false, traumaOnly = false, bedsOnly = false } = opts;
  const rows = db.query(`SELECT * FROM hospitals WHERE active = 1`).all() as HospitalRow[];

  let list = rows.map((r) => presentHospital(r, lat, lng)).filter((h) => (h.distanceKm ?? 0) <= radiusKm);
  if (icuOnly) list = list.filter((h) => h.icuAvailable > 0);
  if (bedsOnly) list = list.filter((h) => h.acceptsEmergency);
  if (traumaOnly) list = list.filter((h) => h.traumaLevel <= 2);

  list.sort((a, b) => {
    const d = (a.distanceKm ?? 1e9) - (b.distanceKm ?? 1e9);
    if (Math.abs(d) > 2) return d;
    return a.traumaLevel - b.traumaLevel || b.icuAvailable - a.icuAvailable || d;
  });
  return list.slice(0, Math.min(limit, 25));
}

function numberFrom(value: unknown, field: string, min: number, max: number): number {
  const n = typeof value === "string" ? Number(value) : value;
  if (typeof n !== "number" || !Number.isFinite(n) || n < min || n > max) {
    throw badRequest(`${field} must be a number between ${min} and ${max}`);
  }
  return Math.trunc(n);
}

export function adjustAvailability(
  hospitalId: string,
  changes: { availableBeds?: number; icuAvailable?: number },
  actor: string,
): HospitalDto {
  const row = db.query(`SELECT * FROM hospitals WHERE id = ?`).get(hospitalId) as HospitalRow | null;
  if (!row) throw notFound("Hospital not found");

  const beds = changes.availableBeds ?? row.available_beds;
  const icu = changes.icuAvailable ?? row.icu_available;
  if (beds > row.total_beds) throw badRequest(`availableBeds cannot exceed totalBeds (${row.total_beds})`);
  if (icu > row.icu_total) throw badRequest(`icuAvailable cannot exceed icuTotal (${row.icu_total})`);

  db.query(`UPDATE hospitals SET available_beds = ?, icu_available = ?, updated_at = ? WHERE id = ?`)
    .run(beds, icu, Date.now(), hospitalId);

  console.log(`[hospital] ${actor} set ${hospitalId}: beds ${row.available_beds}->${beds}, icu ${row.icu_available}->${icu}`);
  return getHospital(hospitalId)!;
}

/** Holds one bed for an incoming casualty. Called by a responder from the triage panel. */
export function reserveBed(hospitalId: string, wantIcu: boolean, actor: string): HospitalDto {
  const row = db.query(`SELECT * FROM hospitals WHERE id = ?`).get(hospitalId) as HospitalRow | null;
  if (!row) throw notFound("Hospital not found");
  if (wantIcu && row.icu_available <= 0) throw badRequest("No ICU bed is free at this facility");
  if (!wantIcu && row.available_beds <= 0) throw badRequest("No general bed is free at this facility");

  db.query(
    `UPDATE hospitals SET available_beds = available_beds - ?, icu_available = icu_available - ?, updated_at = ? WHERE id = ?`,
  ).run(wantIcu ? 0 : 1, wantIcu ? 1 : 0, Date.now(), hospitalId);

  console.log(`[hospital] ${actor} reserved ${wantIcu ? "ICU" : "general"} bed at ${hospitalId}`);
  return getHospital(hospitalId)!;
}

export function registerHospitalRoutes(api: Router): void {
  api.get("/api/hospitals", () => {
    const rows = db.query(`SELECT * FROM hospitals WHERE active = 1 ORDER BY name`).all() as HospitalRow[];
    return json(rows.map((r) => presentHospital(r)));
  });

  api.get("/api/hospitals/nearby", ({ url }) => {
    const lat = Number(url.searchParams.get("lat"));
    const lng = Number(url.searchParams.get("lng"));
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
      throw badRequest("lat and lng query parameters are required");
    }
    const list = nearbyHospitals(lat, lng, {
      radiusKm: Number(url.searchParams.get("radius") ?? 25),
      limit: Number(url.searchParams.get("limit") ?? 8),
      icuOnly: url.searchParams.get("icu") === "1",
      traumaOnly: url.searchParams.get("trauma") === "1",
      bedsOnly: url.searchParams.get("beds") === "1",
    });
    return json(list);
  });

  api.get("/api/hospitals/:id", ({ params }) => {
    const hospital = getHospital(params.id);
    if (!hospital) throw notFound("Hospital not found");
    return json(hospital);
  });

  api.put("/api/hospitals/:id/availability", ({ params, body, req }) => {
    const responder = requireStaff(req);
    const changes: { availableBeds?: number; icuAvailable?: number } = {};
    if (body.availableBeds !== undefined) changes.availableBeds = numberFrom(body.availableBeds, "availableBeds", 0, 100000);
    if (body.icuAvailable !== undefined) changes.icuAvailable = numberFrom(body.icuAvailable, "icuAvailable", 0, 100000);
    if (!Object.keys(changes).length) throw badRequest("Provide availableBeds and/or icuAvailable");
    return json(adjustAvailability(params.id, changes, `${responder.badgeId} (${responder.role})`));
  });
}

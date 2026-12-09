/** Endpoints a victim's device or family can reach without a responder session. */
import { requireStaff } from "./auth.ts";
import { countRows, db } from "./db.ts";
import { nearestPolice, presentAlert, stats, type AlertRow } from "./alerts.ts";
import { nearbyHospitals } from "./hospitals.ts";
import type { Router } from "./router.ts";
import { badRequest, json, notFound } from "./util/http.ts";

const STARTED_AT = Date.now();

export function registerPublicRoutes(api: Router): void {
  api.get("/api/health", () =>
    json({
      ok: true,
      service: "resq-server",
      uptimeSeconds: Math.round((Date.now() - STARTED_AT) / 1000),
      counts: countRows(),
      time: new Date().toISOString(),
    }),
  );

  api.get("/api/config", () =>
    json({
      emergencyNumbers: { national: "112", police: "100", ambulance: "108", womenHelpline: "1091", childHelpline: "1098" },
      facilitiesAreDemoData: true,
      facilityDataNote:
        "Hospital/police rows are a seeded demo dataset for Pune with approximate coordinates; bed counts are maintained in-app, not live hospital feeds.",
      alertKinds: ["ACCIDENT", "WOMEN_SAFETY", "MEDICAL", "FIRE", "ASSAULT", "OTHER"],
      casualtyLevels: [
        { code: "P1", label: "Critical — immediate" },
        { code: "P2", label: "Serious — urgent" },
        { code: "P3", label: "Minor — stable" },
        { code: "P4", label: "Deceased / unsalvageable" },
      ],
      version: "1.0.0",
    }),
  );

  api.get("/api/police/nearby", ({ url }) => {
    const lat = Number(url.searchParams.get("lat"));
    const lng = Number(url.searchParams.get("lng"));
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) throw badRequest("lat and lng are required");
    const nearest = nearestPolice(lat, lng);
    return json(nearest ? [nearest] : []);
  });

  /** Public family tracking page: possession of the token is the authorisation. */
  api.get("/api/track/:token", ({ params, url }) => {
    const row = db.query(`SELECT * FROM alerts WHERE track_token = ?`).get(params.token) as AlertRow | null;
    if (!row) throw notFound("This tracking link is invalid");
    const alert = presentAlert(row, { origin: url.origin, withTrail: true });
    return json({
      alert,
      hospitals: row.lat != null && row.lng != null ? nearbyHospitals(row.lat, row.lng, { radiusKm: 30, limit: 5 }) : [],
      emergencyNumbers: { national: "112", police: "100", ambulance: "108", womenHelpline: "1091" },
      serverTime: Date.now(),
    });
  });

  api.get("/api/stats", ({ req }) => {
    requireStaff(req);
    return json(stats());
  });

  api.get("/api/track/:token/audio", ({ params }) => {
    const row = db.query(`SELECT * FROM alerts WHERE track_token = ?`).get(params.token) as AlertRow | null;
    if (!row?.audio_path) throw notFound("No audio for this alert");
    return new Response(Bun.file(row.audio_path), { headers: { "Content-Type": "audio/mp4" } });
  });
}

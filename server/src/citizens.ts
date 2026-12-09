/**
 * Citizen and family accounts: the person hurt, and the people watching for them.
 *
 *   CITIZEN — the person in the accident. Raises an SOS for themselves (POST
 *             /api/citizen/sos) and follows the responders who take it.
 *   FAMILY  — watches one person by phone number. Every accident reported from that
 *             number reaches them, including the citizen's own SOS.
 *
 * The same rows feed the app's watch screen and the console's citizen view, and the
 * realtime path in realtime.ts pushes the live ones over the citizen websocket.
 */
import { isCitizenRole, requireResponder, type Responder } from "./auth.ts";
import { db } from "./db.ts";
import { createAlert, presentAlert, type AlertRow } from "./alerts.ts";
import type { Router } from "./router.ts";
import { forbidden, json } from "./util/http.ts";

export const digits = (value: unknown) => String(value ?? "").replace(/\D/g, "");

/**
 * The number an account can be recognised by: its own phone, or a phone-shaped login id.
 * This is the number a family account registers to watch, so the citizen's SOS carries it.
 */
export function accountPhone(responder: Responder): string {
  const phone = digits(responder.phone);
  if (phone.length >= 10) return phone.slice(-10);
  const fromId = digits(responder.badgeId);
  return fromId.length >= 10 ? fromId.slice(-10) : "";
}

/** Accidents this account is entitled to see, newest first. */
export function citizenFeed(responder: Responder, origin: string, limit = 30) {
  const rows = db
    .query(`SELECT * FROM alerts WHERE kind = 'ACCIDENT' ORDER BY created_at DESC LIMIT ?`)
    .all(limit) as AlertRow[];

  const family = responder.role === "FAMILY";
  const watches = family ? digits(responder.watches) : "";
  const phone = family ? "" : accountPhone(responder);

  // A citizen only ever sees their own accidents; a family account only the number it watches.
  const visible = family
    ? watches
      ? rows.filter((row) => digits(row.victim_phone) === watches)
      : []
    : rows.filter(
        (row) => row.citizen_id === responder.id || (phone !== "" && digits(row.victim_phone) === phone),
      );

  return {
    responder,
    /** What a family account watches; empty for a citizen (the injured person) account. */
    watches,
    /** The citizen's own SOS number, empty for a family account. */
    phone,
    alerts: visible.map((row) => presentAlert(row, { origin })),
  };
}

export function registerCitizenRoutes(api: Router): void {
  api.get("/api/citizen/feed", ({ req, url }) => {
    const responder = requireResponder(req);
    if (!isCitizenRole(responder.role)) {
      throw forbidden("Sign in with a citizen or family account to receive accident alerts");
    }
    return json(citizenFeed(responder, url.origin));
  });

  /**
   * The person in the accident asking for help. This is the civilian counterpart of the
   * crash sensor: one accident for the signed-in citizen, carrying their name, their phone
   * (so the family watching that number is notified) and their live location.
   */
  api.post("/api/citizen/sos", ({ req, url, body }) => {
    const responder = requireResponder(req);
    if (responder.role !== "CITIZEN") {
      throw forbidden(
        "Only a citizen account raises its own SOS — a family account watches someone else",
      );
    }
    const alert = createAlert(
      {
        kind: "ACCIDENT",
        source: "MANUAL",
        note: String(body?.note ?? "").slice(0, 300) || "SOS from the citizen account",
        victimName: responder.name,
        victimPhone: accountPhone(responder) || undefined,
        citizenId: responder.id,
        lat: body?.lat,
        lng: body?.lng,
        accuracy: body?.accuracy,
        address: body?.address,
        bloodGroup: body?.bloodGroup,
        age: body?.age,
        medicalNotes: body?.medicalNotes,
      },
      url.origin,
      `citizen:${responder.badgeId}`,
    );
    return json(alert, 201);
  });
}

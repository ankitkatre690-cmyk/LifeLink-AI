/**
 * Account authentication for every role: login id + PIN, opaque bearer tokens, 12 h sessions.
 *
 * Staff (AMBULANCE / POLICE / HOSPITAL_ADMIN) sign in with a badge; citizens and family
 * members sign in with an id they choose (their phone number works well) and get accident
 * alerts pushed to them instead of a dispatch queue.
 */
import { randomBytes } from "node:crypto";
import { db } from "./db.ts";
import { badRequest, conflict, forbidden, unauthorized } from "./util/http.ts";
import { hashPin } from "./util/pin.ts";

const SESSION_TTL_MS = 12 * 60 * 60 * 1000;

export type ResponderRole = "AMBULANCE" | "POLICE" | "HOSPITAL_ADMIN" | "CITIZEN" | "FAMILY";

export type Responder = {
  id: string;
  badgeId: string;
  name: string;
  role: ResponderRole;
  station: string;
  phone: string;
  /** FAMILY accounts only: the phone number of the person whose accidents reach them. */
  watches: string;
};

type Row = {
  id: string; badge_id: string; name: string; role: Responder["role"];
  station: string; phone: string; watches: string | null; pin_hash: string;
};

export function toResponder(row: Partial<Row>): Responder {
  return {
    id: row.id!,
    badgeId: row.badge_id!,
    name: row.name!,
    role: row.role!,
    station: row.station ?? "",
    phone: row.phone ?? "",
    watches: row.watches ?? "",
  };
}

const CITIZEN_ROLES: ResponderRole[] = ["CITIZEN", "FAMILY"];

/** Citizens and family accounts are pushed accident alerts; they never see the dispatch queue. */
export function isCitizenRole(role: string | null | undefined): boolean {
  return CITIZEN_ROLES.includes(role as ResponderRole);
}

function issueSession(row: Row): { token: string; responder: Responder } {
  const token = randomBytes(24).toString("hex");
  const now = Date.now();
  db.query(`INSERT INTO sessions (token, responder_id, created_at, expires_at) VALUES (?,?,?,?)`)
    .run(token, row.id, now, now + SESSION_TTL_MS);
  db.query(`DELETE FROM sessions WHERE expires_at < ?`).run(now);
  return { token, responder: toResponder(row) };
}

export function login(badgeId: string, pin: string): { token: string; responder: Responder } | null {
  const row = db
    .query(`SELECT * FROM responders WHERE badge_id = ? AND active = 1`)
    .get(badgeId.trim().toUpperCase()) as Row | null;
  if (!row) return null;
  if (row.pin_hash !== hashPin(row.badge_id, pin)) return null;
  return issueSession(row);
}

const ROLE_VALUES: Responder["role"][] = ["AMBULANCE", "POLICE", "HOSPITAL_ADMIN", "CITIZEN", "FAMILY"];
const BADGE_RE = /^[A-Z0-9][A-Z0-9-]{2,19}$/;
const PIN_RE = /^\d{4,6}$/;

/**
 * Creates an account for any role and signs it in with the PIN the person chose.
 * Registration is open in this demo (there is no admin console for provisioning); the
 * login id stays unique, so it works in the app, the field view and the console alike.
 * Citizen and family accounts are civilian: they receive accident alerts instead of
 * the dispatch queue, and a family account names the phone number it follows.
 */
export function registerResponder(body: Record<string, unknown>): { token: string; responder: Responder } {
  const badgeId = String(body.badgeId ?? body.badge ?? "").trim().toUpperCase();
  const pin = String(body.pin ?? "").trim();
  const name = String(body.name ?? "").trim().replace(/\s+/g, " ");
  const role = String(body.role ?? "").trim().toUpperCase() as Responder["role"];
  const station = String(body.station ?? "").trim().slice(0, 80);
  const phone = String(body.phone ?? "").trim().slice(0, 20);
  const watches = String(body.watches ?? body.watchPhone ?? "").replace(/\D/g, "").slice(0, 15);

  if (!BADGE_RE.test(badgeId)) {
    throw badRequest("Login id must be 3–20 letters, digits or dashes, e.g. POL-202 or 9876543210");
  }
  if (name.length < 2 || name.length > 60) {
    throw badRequest("Enter your full name (2–60 characters)");
  }
  if (!PIN_RE.test(pin)) throw badRequest("Choose a PIN of 4–6 digits");
  if (!ROLE_VALUES.includes(role)) {
    throw badRequest("role must be AMBULANCE, POLICE, HOSPITAL_ADMIN, CITIZEN or FAMILY");
  }
  if (role === "FAMILY" && watches.length < 10) {
    throw badRequest("Enter the 10-digit phone number of the person you want alerts about");
  }

  const existing = db
    .query(`SELECT active FROM responders WHERE badge_id = ?`)
    .get(badgeId) as { active: number } | null;
  if (existing) {
    throw conflict(
      existing.active
        ? `Badge ${badgeId} is already registered — sign in with its PIN instead`
        : `Badge ${badgeId} is deactivated — contact the dispatch desk`,
    );
  }

  const id = `r-${randomBytes(6).toString("hex")}`;
  db.query(
    `INSERT INTO responders (id,badge_id,name,role,station,phone,watches,pin_hash,active)
     VALUES (?,?,?,?,?,?,?,?,1)`,
  ).run(id, badgeId, name, role, station, phone, role === "FAMILY" ? watches : null, hashPin(badgeId, pin));

  const row = db.query(`SELECT * FROM responders WHERE id = ?`).get(id) as Row;
  return issueSession(row);
}

export function resolveToken(token: string | null | undefined): Responder | null {
  if (!token) return null;
  const row = db
    .query(
      `SELECT r.* FROM sessions s JOIN responders r ON r.id = s.responder_id
       WHERE s.token = ? AND s.expires_at > ? AND r.active = 1`,
    )
    .get(token, Date.now()) as Row | null;
  return row ? toResponder(row) : null;
}

function bearer(req: Request): string | null {
  const header = req.headers.get("authorization") ?? "";
  const fromHeader = header.replace(/^Bearer\s+/i, "").trim();
  if (fromHeader) return fromHeader;
  return new URL(req.url).searchParams.get("token");
}

/** Throws 401 when the caller has no valid account session. */
export function requireResponder(req: Request): Responder {
  const responder = resolveToken(bearer(req));
  if (!responder) throw unauthorized("Sign in with your badge or account id and PIN first");
  return responder;
}

/** Throws 401/403 unless the caller may run dispatch: citizen accounts may not. */
export function requireStaff(req: Request): Responder {
  const responder = requireResponder(req);
  if (isCitizenRole(responder.role)) {
    throw forbidden("Dispatch actions are for staff accounts");
  }
  return responder;
}

export function logout(token: string): void {
  db.query(`DELETE FROM sessions WHERE token = ?`).run(token);
}

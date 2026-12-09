/** Responder accounts: login, current session, and the live dispatch queue. */
import { login, logout, registerResponder, requireResponder, requireStaff, toResponder } from "./auth.ts";
import { db } from "./db.ts";
import { hospitalSnapshot, listAlerts, openAlerts, stats } from "./alerts.ts";
import { presence } from "./realtime.ts";
import type { Router } from "./router.ts";
import { badRequest, json, unauthorized } from "./util/http.ts";

export function registerResponderRoutes(api: Router): void {
  api.post("/api/responder/login", ({ body }) => {
    const badgeId = String(body.badgeId ?? body.badge ?? "").trim();
    const pin = String(body.pin ?? "").trim();
    if (!badgeId || !pin) throw badRequest("badgeId and pin are required");

    const session = login(badgeId, pin);
    if (!session) throw unauthorized("Badge number or PIN is incorrect");

    console.log(`[auth] ${session.responder.badgeId} (${session.responder.role}) signed in`);
    return json(session);
  });

  api.post("/api/responder/register", ({ body }) => {
    const session = registerResponder(body);
    console.log(`[auth] ${session.responder.badgeId} (${session.responder.role}) registered`);
    return json(session, 201);
  });

  api.get("/api/responder/me", ({ req }) => json({ responder: requireResponder(req) }));

  api.post("/api/responder/logout", ({ req }) => {
    const responder = requireResponder(req);
    const token = (req.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
    if (token) logout(token);
    return json({ ok: true, responder: responder.badgeId });
  });

  api.get("/api/responder/queue", ({ req, url }) => {
    const responder = requireStaff(req);
    const alerts = listAlerts(new URL(`${url.origin}/api/alerts?limit=60`), url.origin);
    return json({
      responder,
      alerts,
      openAlerts: alerts.filter((a) => a.isOpen).length,
      stats: stats(),
      hospitals: hospitalSnapshot(),
      presence: presence(),
      serverTime: Date.now(),
    });
  });

  api.get("/api/responder/roster", ({ req }) => {
    requireStaff(req);
    const rows = db
      .query(`SELECT id, badge_id, name, role, station, phone FROM responders WHERE active = 1 ORDER BY role, name`)
      .all() as any[];
    return json(rows.map((r) => toResponder(r)));
  });

  api.get("/api/responder/open", ({ req, url }) => {
    requireStaff(req);
    return json(openAlerts(url.origin));
  });
}

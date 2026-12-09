/**
 * Realtime fan-out over plain WebSockets (no socket.io, no deps).
 *
 * Channels:
 *   role=responder -> receives every new alert, status change, hospital update
 *   role=follow    -> receives only the alert/track token it subscribed to
 *   role=citizen   -> receives accident alerts (a citizen only their own, a family
 *                     account only the number it watches)
 */
import type { ServerWebSocket } from "bun";

export type WsData = {
  id: string;
  role: "responder" | "follow" | "citizen";
  alertId?: string;
  responderId?: string;
  /** FAMILY accounts only: digits of the phone number this account follows. */
  watches?: string | null;
  /** CITIZEN accounts only: digits of their own phone, so their own SOS reaches them. */
  phone?: string | null;
};

const digits = (value: unknown) => String(value ?? "").replace(/\D/g, "");

const sockets = new Set<ServerWebSocket<WsData>>();

export function register(ws: ServerWebSocket<WsData>): void {
  sockets.add(ws);
}

export function unregister(ws: ServerWebSocket<WsData>): void {
  sockets.delete(ws);
}

function send(ws: ServerWebSocket<WsData>, payload: unknown): void {
  try {
    ws.send(JSON.stringify(payload));
  } catch {
    sockets.delete(ws);
  }
}

export function toResponders(type: string, data: unknown): void {
  for (const ws of sockets) {
    if (ws.data.role === "responder") send(ws, { type, data, at: Date.now() });
  }
}

export function toFollowers(alertId: string, type: string, data: unknown): void {
  for (const ws of sockets) {
    if (ws.data.role === "follow" && ws.data.alertId === alertId) {
      send(ws, { type, data, at: Date.now() });
    }
  }
}

/**
 * Pushes an accident to the people it concerns: the injured citizen who raised it and any
 * family account watching their number. Nobody else's accidents reach a citizen account.
 */
export function toCitizens(
  type: string,
  alert: { victimPhone?: string | null; citizenId?: string | null },
): void {
  toCitizensFor(type, alert, alert);
}

/**
 * Same audience as [toCitizens], for updates that are not the alert itself
 * (live GPS pings), so the family sees the marker move.
 */
export function toCitizensFor(
  type: string,
  target: { victimPhone?: string | null; citizenId?: string | null },
  data: unknown,
): void {
  const victim = digits(target.victimPhone);
  for (const ws of sockets) {
    if (ws.data.role !== "citizen") continue;
    if (ws.data.watches) {
      // family: only the one number it registered to watch
      if (!victim || ws.data.watches !== victim) continue;
    } else {
      const mine = Boolean(target.citizenId) && target.citizenId === ws.data.responderId;
      const samePhone = victim !== "" && ws.data.phone === victim;
      if (!mine && !samePhone) continue;
    }
    send(ws, { type, data, at: Date.now() });
  }
}

/** Every connected responder and family follower that cares about this alert. */
export function toAudience(alertId: string, type: string, data: unknown): void {
  toResponders(type, data);
  toFollowers(alertId, type, data);
}

export function presence(): { responders: number; followers: number; citizens: number; total: number } {
  let responders = 0;
  let followers = 0;
  let citizens = 0;
  for (const ws of sockets) {
    if (ws.data.role === "responder") responders++;
    else if (ws.data.role === "citizen") citizens++;
    else followers++;
  }
  return { responders, followers, citizens, total: sockets.size };
}

export function broadcastPresence(): void {
  toResponders("presence", presence());
}

/**
 * RESQ server entrypoint.
 *
 *   bun run src/server.ts            # http://127.0.0.1:8090
 *   HOST=0.0.0.0 bun run src/server.ts   # expose to a phone on the same Wi-Fi
 */
import { join, normalize, resolve, sep } from "node:path";
import { countRows, db, DB_PATH } from "./db.ts";
import { Router } from "./router.ts";
import { registerAlertRoutes } from "./alerts.ts";
import { registerHospitalRoutes } from "./hospitals.ts";
import { registerResponderRoutes } from "./responders.ts";
import { registerPublicRoutes } from "./public.ts";
import { accountPhone, registerCitizenRoutes } from "./citizens.ts";
import { isCitizenRole, resolveToken } from "./auth.ts";
import { broadcastPresence, presence, register, unregister, type WsData } from "./realtime.ts";
import { ApiError, json, preflight } from "./util/http.ts";

const PUBLIC_DIR = resolve(import.meta.dir, "..", "public");

const MIME: Record<string, string> = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".ico": "image/x-icon",
  ".webmanifest": "application/manifest+json",
};

const api = new Router();
registerAlertRoutes(api);
registerHospitalRoutes(api);
registerResponderRoutes(api);
registerCitizenRoutes(api);
registerPublicRoutes(api);

function staticFile(pathname: string): Response | null {
  let rel = pathname;
  if (rel === "/" || rel === "") rel = "/index.html";
  if (rel === "/console" || rel === "/console/") rel = "/console.html";
  if (rel.startsWith("/t/")) rel = "/track.html";

  const target = resolve(join(PUBLIC_DIR, normalize(rel)));
  if (!target.startsWith(PUBLIC_DIR + sep) && target !== PUBLIC_DIR) return null;

  const file = Bun.file(target);
  if (!file.size) return null;

  const ext = target.slice(target.lastIndexOf("."));
  return new Response(file, {
    headers: {
      "Content-Type": MIME[ext] ?? "application/octet-stream",
      "Cache-Control": ext === ".html" ? "no-cache" : "public, max-age=300",
    },
  });
}

function wsAuthorize(url: URL): WsData | null {
  const role = url.searchParams.get("role");

  if (role === "responder") {
    const responder = resolveToken(url.searchParams.get("token"));
    if (!responder) return null;
    return { id: crypto.randomUUID(), role: "responder", responderId: responder.id };
  }
  if (role === "citizen") {
    const account = resolveToken(url.searchParams.get("token"));
    if (!account || !isCitizenRole(account.role)) return null;
    return {
      id: crypto.randomUUID(),
      role: "citizen",
      responderId: account.id,
      watches: account.role === "FAMILY" ? account.watches.replace(/\D/g, "") : null,
      phone: account.role === "CITIZEN" ? accountPhone(account) || null : null,
    };
  }
  if (role === "follow") {
    const token = url.searchParams.get("token");
    if (!token) return null;
    const row = db.query(`SELECT id FROM alerts WHERE track_token = ?`).get(token) as { id: string } | null;
    if (!row) return null;
    return { id: crypto.randomUUID(), role: "follow", alertId: row.id };
  }
  return null;
}

export function createServer(port = Number(process.env.PORT) || 8090, hostname = process.env.HOST || "127.0.0.1") {
  return Bun.serve<WsData>({
    port,
    hostname,
    idleTimeout: 120,
    maxRequestBodySize: 8 * 1024 * 1024,

    async fetch(req, server) {
      const url = new URL(req.url);

      if (url.pathname === "/ws") {
        const data = wsAuthorize(url);
        if (!data) return new Response("Unauthorized websocket", { status: 401 });
        if (server.upgrade(req, { data })) return undefined as unknown as Response;
        return new Response("Upgrade failed", { status: 400 });
      }

      if (req.method === "OPTIONS") return preflight();

      if (url.pathname.startsWith("/api/") || url.pathname.startsWith("/ws")) {
        try {
          const response = await api.handle(req, url);
          if (response) return response;
          return json({ error: `No such endpoint: ${req.method} ${url.pathname}` }, 404);
        } catch (error) {
          if (error instanceof ApiError) {
            return json({ error: error.message, details: error.details ?? null }, error.status);
          }
          console.error("[error]", error);
          return json({ error: "Internal server error" }, 500);
        }
      }

      const file = staticFile(decodeURIComponent(url.pathname));
      if (file) return file;
      return new Response("Not found", { status: 404 });
    },

    websocket: {
      open(ws) {
        register(ws);
        ws.send(JSON.stringify({ type: "ready", data: { presence: presence(), serverTime: Date.now() } }));
        broadcastPresence();
      },
      message(ws, raw) {
        let msg: any;
        try {
          msg = JSON.parse(String(raw));
        } catch {
          return;
        }
        if (msg?.type === "ping") {
          ws.send(JSON.stringify({ type: "pong", at: Date.now() }));
        }
        if (msg?.type === "whoami") {
          ws.send(JSON.stringify({ type: "identity", data: ws.data }));
        }
      },
      close(ws) {
        unregister(ws);
        broadcastPresence();
      },
    },
  });
}

if (import.meta.main) {
  const args = process.argv.slice(2);
  const port = Number(process.env.PORT) || 8090;
  const host = process.env.HOST || "127.0.0.1";

  if (args.includes("--seed-only")) {
    console.log(`Seeded database at ${DB_PATH}:`, countRows());
    process.exit(0);
  }

  const server = createServer(port, host);
  const counts = countRows();

  if (server.port !== port) {
    console.log(`  ⚠ port ${port} was busy — using ${server.port}. Put that port in the app's Server URL.`);
  }

  console.log("");
  console.log("  RESQ — Emergency Response & Women Safety");
  console.log("  ────────────────────────────────────────");
  console.log(`  API      http://${host}:${server.port}/api/health`);
  console.log(`  Console  http://${host}:${server.port}/console`);
  console.log(`  DB       ${DB_PATH}`);
  console.log(`  Data     ${counts.alerts} alerts · ${counts.hospitals} hospitals · ${counts.responders} responders`);
  console.log("");
  console.log("  Demo logins:  RSP-101 / 4321   POL-201 / 4321   ADM-301 / 4321");
  console.log("  Citizen accounts raise their own SOS; family accounts watch one phone number.");
  console.log("  Phone on same Wi-Fi: HOST=0.0.0.0 bun run src/server.ts");
  console.log("  Real device over USB: adb reverse tcp:8090 tcp:8090");
  console.log("");
}

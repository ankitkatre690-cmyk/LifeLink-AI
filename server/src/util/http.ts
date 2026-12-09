/** Small HTTP helpers: JSON responses, typed API errors, CORS. */

const CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type,Authorization",
  "Access-Control-Max-Age": "86400",
};

export function json(data: unknown, status = 200, extra: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...CORS,
      ...extra,
    },
  });
}

export class ApiError extends Error {
  constructor(public status: number, message: string, public details?: unknown) {
    super(message);
  }
}

export const badRequest = (m: string, details?: unknown) => new ApiError(400, m, details);
export const unauthorized = (m = "Authentication required") => new ApiError(401, m);
export const forbidden = (m = "Not allowed") => new ApiError(403, m);
export const notFound = (m = "Not found") => new ApiError(404, m);
export const conflict = (m: string) => new ApiError(409, m);

export async function readJson<T = any>(req: Request): Promise<T> {
  const text = await req.text();
  if (!text.trim()) return {} as T;
  try {
    return JSON.parse(text) as T;
  } catch {
    throw badRequest("Request body must be valid JSON");
  }
}

export const preflight = () => new Response(null, { status: 204, headers: CORS });

/** Raised when a request is not same-origin-ish / body too large etc. */
export function requireFields<T extends Record<string, unknown>>(
  body: Record<string, unknown>,
  fields: (keyof T & string)[],
): void {
  const missing = fields.filter((f) => body[f] === undefined || body[f] === null || body[f] === "");
  if (missing.length) throw badRequest(`Missing required field(s): ${missing.join(", ")}`);
}

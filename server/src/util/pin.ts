/** PIN hashing shared by seeding (db.ts) and login (auth.ts) without a cycle. */
import { createHash } from "node:crypto";

/** NOTE: for production set PIN_PEPPER in the environment. */
const PEPPER = process.env.PIN_PEPPER ?? "resq-dev-pepper";

export function hashPin(badgeId: string, pin: string): string {
  return createHash("sha256").update(`${badgeId}:${pin}:${PEPPER}`).digest("hex");
}

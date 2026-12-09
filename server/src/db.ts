/**
 * SQLite storage (Bun native driver, no npm dependencies).
 *
 * Everything the demo needs lives here: alerts, their audit trail, their GPS
 * trail, hospital bed availability, police stations, responder accounts.
 *
 * ⚠️ The facility rows are a SEEDED DEMO DATASET (public hospital names and
 * approximate coordinates for Pune). Bed counts are illustrative and are
 * maintained by responders/hospital desks inside the app — they are not a live
 * feed from any hospital. See docs/ARCHITECTURE.md.
 */
import { Database } from "bun:sqlite";
import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { hashPin } from "./util/pin.ts";

const DATA_DIR = process.env.DATA_DIR ?? join(import.meta.dir, "..", "data");
mkdirSync(DATA_DIR, { recursive: true });

export const DB_PATH = process.env.DB_PATH ?? join(DATA_DIR, "resq.db");
export const db = new Database(DB_PATH, { create: true });

db.exec("PRAGMA journal_mode = WAL;");
db.exec("PRAGMA foreign_keys = ON;");
db.exec("PRAGMA busy_timeout = 4000;");

db.exec(`
CREATE TABLE IF NOT EXISTS hospitals (
  id               TEXT PRIMARY KEY,
  name             TEXT NOT NULL,
  type             TEXT NOT NULL,          -- GOVT | PRIVATE | TRUST
  address          TEXT NOT NULL,
  lat              REAL NOT NULL,
  lng              REAL NOT NULL,
  phone            TEXT NOT NULL,
  total_beds       INTEGER NOT NULL,
  available_beds   INTEGER NOT NULL,
  icu_total        INTEGER NOT NULL,
  icu_available    INTEGER NOT NULL,
  trauma_level     INTEGER NOT NULL DEFAULT 3,  -- 1 = highest capability
  specialties      TEXT NOT NULL DEFAULT '',
  active           INTEGER NOT NULL DEFAULT 1,
  updated_at       INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS police_stations (
  id       TEXT PRIMARY KEY,
  name     TEXT NOT NULL,
  zone     TEXT NOT NULL,
  lat      REAL NOT NULL,
  lng      REAL NOT NULL,
  phone    TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS responders (
  id       TEXT PRIMARY KEY,
  badge_id TEXT NOT NULL UNIQUE,
  name     TEXT NOT NULL,
  role     TEXT NOT NULL,                  -- AMBULANCE | POLICE | HOSPITAL_ADMIN | CITIZEN | FAMILY
  station  TEXT NOT NULL DEFAULT '',
  phone    TEXT NOT NULL DEFAULT '',
  lat      REAL,                           -- ambulance base, used to assign the nearest unit
  lng      REAL,
  watches  TEXT,                           -- FAMILY: the phone number whose accidents reach them
  pin_hash TEXT NOT NULL,
  active   INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS sessions (
  token        TEXT PRIMARY KEY,
  responder_id TEXT NOT NULL REFERENCES responders(id),
  created_at   INTEGER NOT NULL,
  expires_at   INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS alerts (
  id                TEXT PRIMARY KEY,
  kind              TEXT NOT NULL,         -- ACCIDENT | WOMEN_SAFETY | MEDICAL | FIRE | ASSAULT | OTHER
  source            TEXT NOT NULL,         -- SENSOR | VOICE | SHAKE | MANUAL
  status            TEXT NOT NULL,         -- REPORTED | ACKNOWLEDGED | EN_ROUTE | ON_SCENE | TRANSPORTING | RESOLVED | CANCELLED
  created_at        INTEGER NOT NULL,
  updated_at        INTEGER NOT NULL,
  lat               REAL,
  lng               REAL,
  accuracy          REAL,
  address           TEXT,
  device_id         TEXT,
  victim_name       TEXT,
  victim_phone      TEXT,
  blood_group       TEXT,
  age               INTEGER,
  medical_notes     TEXT,
  impact_g          REAL,
  rotation_rate     REAL,
  speed_kmh         REAL,
  confidence        REAL,
  note              TEXT,
  guardians         TEXT NOT NULL DEFAULT '[]',
  police_station_id TEXT REFERENCES police_stations(id),
  hospital_id       TEXT REFERENCES hospitals(id),
  casualty_level    TEXT,                  -- P1 | P2 | P3 | P4
  triage_notes      TEXT,
  transport         TEXT,                  -- AMBULANCE | POLICE | PRIVATE | NONE
  responder_id      TEXT REFERENCES responders(id),
  citizen_id        TEXT,                  -- CITIZEN account that raised the SOS (the injured person)
  acknowledged_at   INTEGER,
  enroute_at        INTEGER,
  on_scene_at       INTEGER,
  resolved_at       INTEGER,
  resolved_note     TEXT,
  cancelled_reason  TEXT,
  track_token       TEXT NOT NULL UNIQUE,
  audio_path        TEXT
);

CREATE TABLE IF NOT EXISTS alert_locations (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  alert_id TEXT NOT NULL REFERENCES alerts(id) ON DELETE CASCADE,
  lat      REAL NOT NULL,
  lng      REAL NOT NULL,
  accuracy REAL,
  speed    REAL,
  at       INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS alert_events (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  alert_id TEXT NOT NULL REFERENCES alerts(id) ON DELETE CASCADE,
  type     TEXT NOT NULL,
  actor    TEXT NOT NULL DEFAULT 'system',
  note     TEXT NOT NULL DEFAULT '',
  at       INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_alerts_status  ON alerts(status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_alerts_kind    ON alerts(kind, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_loc_alert      ON alert_locations(alert_id, at);
CREATE INDEX IF NOT EXISTS idx_events_alert   ON alert_events(alert_id, at);
`);

type HospitalSeed = {
  id: string; name: string; type: string; address: string; lat: number; lng: number;
  phone: string; total: number; avail: number; icuTotal: number; icuAvail: number;
  trauma: number; specialties: string;
};

const HOSPITALS: HospitalSeed[] = [
  { id: "h-sassoon", name: "Sassoon General Hospital", type: "GOVT", address: "Near Pune Railway Station, Agarkar Nagar", lat: 18.5256, lng: 73.8733, phone: "02026128000", total: 1296, avail: 214, icuTotal: 96, icuAvail: 17, trauma: 1, specialties: "Trauma, Burns, Neurosurgery, Cardiac" },
  { id: "h-rubyhall", name: "Ruby Hall Clinic", type: "PRIVATE", address: "40 Sassoon Road, Pune 411001", lat: 18.5317, lng: 73.8776, phone: "02066455100", total: 750, avail: 63, icuTotal: 130, icuAvail: 21, trauma: 1, specialties: "Trauma, Cardiac, Neuro, Transplant" },
  { id: "h-jehangir", name: "Jehangir Hospital", type: "PRIVATE", address: "32 Sassoon Road, Pune 411001", lat: 18.5303, lng: 73.8787, phone: "02066819999", total: 300, avail: 41, icuTotal: 68, icuAvail: 12, trauma: 2, specialties: "Cardiac, Orthopaedics, Maternity" },
  { id: "h-kem", name: "KEM Hospital", type: "GOVT", address: "Rasta Peth, Sardar Moodliar Road", lat: 18.5236, lng: 73.8712, phone: "02026127000", total: 550, avail: 88, icuTotal: 42, icuAvail: 9, trauma: 2, specialties: "Surgery, General Medicine, ICU" },
  { id: "h-deenanath", name: "Deenanath Mangeshkar Hospital", type: "TRUST", address: "Erandwane, Near Nal Stop", lat: 18.5010, lng: 73.8290, phone: "02049150000", total: 800, avail: 97, icuTotal: 120, icuAvail: 18, trauma: 1, specialties: "Trauma, Cardiac, Paediatric, Neuro" },
  { id: "h-sahyadri", name: "Sahyadri Super Speciality Hospital", type: "PRIVATE", address: "Deccan Gymkhana, Karve Road", lat: 18.5178, lng: 73.8410, phone: "02067212000", total: 300, avail: 34, icuTotal: 80, icuAvail: 11, trauma: 2, specialties: "Cardiac, Neuro, Orthopaedics" },
  { id: "h-sancheti", name: "Sancheti Hospital", type: "PRIVATE", address: "16 Shivajinagar, Model Colony", lat: 18.5310, lng: 73.8490, phone: "02066033333", total: 200, avail: 29, icuTotal: 24, icuAvail: 5, trauma: 3, specialties: "Orthopaedics, Joint Replacement, Trauma" },
  { id: "h-aditya", name: "Aditya Birla Memorial Hospital", type: "PRIVATE", address: "Aditya Birla Marg, Thergaon, Chinchwad", lat: 18.6120, lng: 73.7600, phone: "02030717500", total: 500, avail: 74, icuTotal: 90, icuAvail: 16, trauma: 1, specialties: "Trauma, Cardiac, Neuro, Burns" },
  { id: "h-ycm", name: "Yashwantrao Chavan Memorial Hospital", type: "GOVT", address: "Sant Tukaram Nagar, Pimpri", lat: 18.6298, lng: 73.7997, phone: "02027423880", total: 700, avail: 132, icuTotal: 60, icuAvail: 14, trauma: 2, specialties: "Trauma, Medicine, Surgery" },
  { id: "h-bharati", name: "Bharati Hospital", type: "TRUST", address: "Pune-Satara Road, Dhankawadi", lat: 18.4699, lng: 73.8560, phone: "02024371101", total: 600, avail: 58, icuTotal: 70, icuAvail: 8, trauma: 2, specialties: "Trauma, Cardiac, Paediatric" },
  { id: "h-noble", name: "Noble Hospital", type: "PRIVATE", address: "Magarpatta City Road, Hadapsar", lat: 18.5090, lng: 73.9280, phone: "02066285000", total: 250, avail: 26, icuTotal: 45, icuAvail: 7, trauma: 3, specialties: "Emergency, ICU, Maternity" },
  { id: "h-inlaks", name: "Inlaks & Budhrani Hospital", type: "TRUST", address: "7-9 Koregaon Park, Pune 411001", lat: 18.5290, lng: 73.8860, phone: "02040153000", total: 250, avail: 31, icuTotal: 40, icuAvail: 6, trauma: 3, specialties: "Cardiac, ICU, Orthopaedics" },
  { id: "h-manipal", name: "Manipal Hospital, Baner", type: "PRIVATE", address: "Survey 19, Baner Road, Pune 411045", lat: 18.5590, lng: 73.7810, phone: "02068165000", total: 350, avail: 47, icuTotal: 64, icuAvail: 10, trauma: 2, specialties: "Cardiac, Neuro, Emergency" },
  { id: "h-aundh", name: "Aundh District Hospital", type: "GOVT", address: "Aundh Camp, Pune 411027", lat: 18.5600, lng: 73.8070, phone: "02027290161", total: 200, avail: 52, icuTotal: 12, icuAvail: 4, trauma: 3, specialties: "General Medicine, Maternity" },
  { id: "h-lokmanya", name: "Lokmanya Hospital", type: "PRIVATE", address: "Chinchwad, Pune 411033", lat: 18.6280, lng: 73.7890, phone: "02065701000", total: 180, avail: 22, icuTotal: 32, icuAvail: 4, trauma: 3, specialties: "Emergency, Orthopaedics" },
];

const POLICE: { id: string; name: string; zone: string; lat: number; lng: number; phone: string }[] = [
  { id: "p-shivajinagar", name: "Shivajinagar Police Station", zone: "Central", lat: 18.5305, lng: 73.8500, phone: "02026120300" },
  { id: "p-deccan", name: "Deccan Gymkhana Police Station", zone: "Central", lat: 18.5150, lng: 73.8400, phone: "02025653200" },
  { id: "p-kothrud", name: "Kothrud Police Station", zone: "West", lat: 18.5070, lng: 73.8070, phone: "02025386400" },
  { id: "p-chatuhshrungi", name: "Chatuhshrungi Police Station", zone: "West", lat: 18.5210, lng: 73.8330, phone: "02025652900" },
  { id: "p-hadapsar", name: "Hadapsar Police Station", zone: "East", lat: 18.5010, lng: 73.9260, phone: "02026812200" },
  { id: "p-hinjewadi", name: "Hinjewadi Police Station", zone: "West", lat: 18.5910, lng: 73.7100, phone: "02022932000" },
  { id: "p-vimantal", name: "Vimantal Police Station", zone: "East", lat: 18.5680, lng: 73.9140, phone: "02026145000" },
  { id: "p-warje", name: "Warje Police Station", zone: "West", lat: 18.4870, lng: 73.7990, phone: "02025232000" },
  { id: "p-camp", name: "Camp Police Station", zone: "Central", lat: 18.5150, lng: 73.8790, phone: "02026110200" },
  { id: "p-pimpri", name: "Pimpri Police Station", zone: "North", lat: 18.6270, lng: 73.8010, phone: "02027422500" },
  { id: "p-wakad", name: "Wakad Police Station", zone: "North", lat: 18.5980, lng: 73.7620, phone: "02027572000" },
  { id: "p-airport", name: "Airport Police Station", zone: "East", lat: 18.5790, lng: 73.9080, phone: "02026689000" },
];

/** Demo fleet. Units with a base position compete for the nearest-unit assignment. */
const RESPONDERS = [
  { id: "r-101", badge: "RSP-101", name: "Kothrud Ambulance 108", role: "AMBULANCE", station: "Kothrud", phone: "02025386400", lat: 18.5070, lng: 73.8070 },
  { id: "r-102", badge: "RSP-102", name: "Hadapsar Ambulance 108", role: "AMBULANCE", station: "Hadapsar", phone: "02026812200", lat: 18.5010, lng: 73.9260 },
  { id: "r-201", badge: "POL-201", name: "Shivajinagar PCR Van 21", role: "POLICE", station: "Shivajinagar", phone: "02026120300", lat: 18.5305, lng: 73.8500 },
  { id: "r-301", badge: "ADM-301", name: "Sassoon Bed Desk", role: "HOSPITAL_ADMIN", station: "Sassoon General Hospital", phone: "02026128000", lat: 18.5256, lng: 73.8733 },
];

function seed(): void {
  const now = Date.now();
  const insertHospital = db.prepare(`
    INSERT OR IGNORE INTO hospitals
      (id,name,type,address,lat,lng,phone,total_beds,available_beds,icu_total,icu_available,trauma_level,specialties,active,updated_at)
    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,1,?)`);
  const insertPolice = db.prepare(
    `INSERT OR IGNORE INTO police_stations (id,name,zone,lat,lng,phone) VALUES (?,?,?,?,?,?)`,
  );
  const insertResponder = db.prepare(
    `INSERT OR IGNORE INTO responders (id,badge_id,name,role,station,phone,lat,lng,pin_hash,active) VALUES (?,?,?,?,?,?,?,?,?,1)`,
  );
  const backfillBase = db.prepare(
    `UPDATE responders SET lat = ?, lng = ? WHERE id = ? AND (lat IS NULL OR lng IS NULL)`,
  );

  db.transaction(() => {
    for (const h of HOSPITALS) {
      insertHospital.run(h.id, h.name, h.type, h.address, h.lat, h.lng, h.phone,
        h.total, h.avail, h.icuTotal, h.icuAvail, h.trauma, h.specialties, now);
    }
    for (const p of POLICE) insertPolice.run(p.id, p.name, p.zone, p.lat, p.lng, p.phone);
    for (const r of RESPONDERS) {
      insertResponder.run(r.id, r.badge, r.name, r.role, r.station, r.phone, r.lat, r.lng, hashPin(r.badge, "4321"));
      // accounts created before base coordinates existed get them now
      backfillBase.run(r.lat, r.lng, r.id);
    }
  })();
}

// an ambulance's base position is what makes "nearest unit" possible
ensureColumn("responders", "lat", "REAL");
ensureColumn("responders", "lng", "REAL");

seed();

/**
 * Adds a column when an older database (created before this build) is opened.
 * Literal arguments only — this is not a general-purpose SQL escape hatch.
 */
function ensureColumn(table: string, column: string, definition: string): void {
  const columns = db.query(`PRAGMA table_info(${table})`).all() as { name: string }[];
  if (!columns.some((c) => c.name === column)) {
    db.exec(`ALTER TABLE ${table} ADD COLUMN ${column} ${definition}`);
    console.log(`[db] migrated: added ${table}.${column}`);
  }
}

// a family account names the phone number it follows for accident alerts
ensureColumn("responders", "watches", "TEXT");

// a citizen account raises its own SOS; alerts keep who asked for help
ensureColumn("alerts", "citizen_id", "TEXT");

// citizen medical snapshot — added with the citizen module
ensureColumn("alerts", "blood_group", "TEXT");
ensureColumn("alerts", "age", "INTEGER");
ensureColumn("alerts", "medical_notes", "TEXT");

export function audit(alertId: string, type: string, actor: string, note = ""): void {
  db.query(`INSERT INTO alert_events (alert_id, type, actor, note, at) VALUES (?,?,?,?,?)`)
    .run(alertId, type, actor, note, Date.now());
}

export function countRows(): { alerts: number; hospitals: number; responders: number } {
  const one = (sql: string) => (db.query(sql).get() as { n: number }).n;
  return {
    alerts: one("SELECT COUNT(*) AS n FROM alerts"),
    hospitals: one("SELECT COUNT(*) AS n FROM hospitals"),
    responders: one("SELECT COUNT(*) AS n FROM responders"),
  };
}

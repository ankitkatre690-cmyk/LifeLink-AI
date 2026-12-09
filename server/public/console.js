/* RESQ dispatch console — vanilla JS, no build step. */
"use strict";

const $ = (id) => document.getElementById(id);

const state = {
  token: localStorage.getItem("resq.token") || "",
  responder: null,
  alerts: [],
  hospitals: [],
  stats: null,
  selectedId: null,
  filter: "OPEN",
  watch: null,
  watchWs: null,
  ws: null,
  map: null,
  layers: null,
  audioCtx: null,
};

/* ── helpers ─────────────────────────────────────────────── */
const KIND_LABEL = {
  ACCIDENT: "Crash detected (sensor)",
  WOMEN_SAFETY: "Women safety (keyword)",
  MEDICAL: "Medical emergency",
  FIRE: "Fire",
  ASSAULT: "Assault / violence",
  OTHER: "Other emergency",
};
const CITIZEN_KINDS = ["MEDICAL", "FIRE", "ASSAULT", "OTHER"];
/** Accounts that receive accident alerts instead of the dispatch queue. */
const isCitizenRole = (role) => role === "CITIZEN" || role === "FAMILY";
const SOURCE_LABEL = {
  SENSOR: "Sensors",
  VOICE: "Voice keyword",
  SHAKE: "Shake gesture",
  MANUAL: "Manual SOS",
};
function kindLabel(alert) {
  if (alert.kind === "WOMEN_SAFETY" && alert.source === "SHAKE") return "Women safety (shake)";
  if (alert.kind === "ACCIDENT" && alert.source === "MANUAL") return "Manual SOS";
  if (alert.source === "MANUAL" && CITIZEN_KINDS.includes(alert.kind)) {
    return `${KIND_LABEL[alert.kind] || alert.kind} · citizen report`;
  }
  return KIND_LABEL[alert.kind] || alert.kind;
}

const STATUS_LABEL = {
  REPORTED: "Reported",
  ACKNOWLEDGED: "Acknowledged",
  EN_ROUTE: "En route",
  ON_SCENE: "On scene",
  TRANSPORTING: "Transporting",
  RESOLVED: "Resolved",
  CANCELLED: "Cancelled",
};

const esc = (v) =>
  String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

function ago(ts) {
  if (!ts) return "—";
  const s = Math.max(0, Math.round((Date.now() - ts) / 1000));
  if (s < 60) return `${s}s`;
  if (s < 3600) return `${Math.floor(s / 60)}m`;
  if (s < 86400) return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m`;
  return `${Math.floor(s / 86400)}d`;
}
const clock = (ts) => (ts ? new Date(ts).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" }) : "—");

function haversineKm(aLat, aLng, bLat, bLng) {
  const r = 6371.0088;
  const dLat = ((bLat - aLat) * Math.PI) / 180;
  const dLng = ((bLng - aLng) * Math.PI) / 180;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos((aLat * Math.PI) / 180) * Math.cos((bLat * Math.PI) / 180) * Math.sin(dLng / 2) ** 2;
  return 2 * r * Math.asin(Math.min(1, Math.sqrt(h)));
}

function toast(message, kind = "info") {
  const el = document.createElement("div");
  el.className = "toast";
  if (kind === "error") el.style.borderLeftColor = "var(--red)";
  if (kind === "ok") el.style.borderLeftColor = "var(--green)";
  el.textContent = message;
  $("toast").appendChild(el);
  setTimeout(() => el.remove(), 4200);
}

function beep() {
  try {
    state.audioCtx = state.audioCtx || new (window.AudioContext || window.webkitAudioContext)();
    const ctx = state.audioCtx;
    [0, 0.18].forEach((offset, i) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "square";
      osc.frequency.value = i === 0 ? 940 : 1240;
      gain.gain.value = 0.04;
      osc.connect(gain).connect(ctx.destination);
      osc.start(ctx.currentTime + offset);
      osc.stop(ctx.currentTime + offset + 0.14);
    });
  } catch { /* audio blocked before interaction */ }
}

async function api(path, { method = "GET", body, raw = false } = {}) {
  const headers = {};
  if (state.token) headers.Authorization = `Bearer ${state.token}`;
  if (body !== undefined) headers["Content-Type"] = raw ? "application/octet-stream" : "application/json";

  const res = await fetch(path, {
    method,
    headers,
    body: body === undefined ? undefined : raw ? body : JSON.stringify(body),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = { error: text }; }
  if (!res.ok) throw new Error(data?.error || `HTTP ${res.status}`);
  return data;
}

/* ── auth ────────────────────────────────────────────────── */
function showLogin() {
  $("login-view").classList.remove("hidden");
  $("register-view").classList.add("hidden");
  $("app-view").classList.add("hidden");
  $("watch-view").classList.add("hidden");
  $("user-box").style.display = "none";
  setConn(false);
}

function showRegister() {
  $("login-view").classList.add("hidden");
  $("register-view").classList.remove("hidden");
  $("app-view").classList.add("hidden");
  $("watch-view").classList.add("hidden");
  $("user-box").style.display = "none";
  setConn(false);
}

function enterApp() {
  if (state.watchWs) { state.watchWs.close(); state.watchWs = null; }
  state.watch = null;
  $("login-view").classList.add("hidden");
  $("register-view").classList.add("hidden");
  $("watch-view").classList.add("hidden");
  $("app-view").classList.remove("hidden");
  $("user-box").style.display = "flex";
  $("user-name").textContent = `${state.responder.name} · ${state.responder.role.replace("_", " ")}`;
  load();
  connectWs();
}

function setConn(ok) {
  $("conn-dot").className = "dot " + (ok ? "live" : "down");
  $("conn-text").textContent = ok ? "live" : "offline";
}

function connectWs() {
  if (!state.token) return;
  const proto = location.protocol === "https:" ? "wss" : "ws";
  const ws = new WebSocket(`${proto}://${location.host}/ws?role=responder&token=${encodeURIComponent(state.token)}`);
  state.ws = ws;

  ws.onopen = () => setConn(true);
  ws.onclose = () => {
    setConn(false);
    if (state.token) setTimeout(connectWs, 3000);
  };
  ws.onerror = () => setConn(false);
  ws.onmessage = (ev) => {
    let msg;
    try { msg = JSON.parse(ev.data); } catch { return; }
    handleSocket(msg);
  };
}

function handleSocket(msg) {
  const { type, data } = msg;
  if (type === "ready" || type === "presence") return renderPresence(data?.presence);
  if (type === "alert:new") {
    upsertAlert(data);
    beep();
    toast(`New ${kindLabel(data)} — ${data.id}`);
    if (!state.selectedId) state.selectedId = data.id;
    document.title = "● NEW ALERT — RESQ";
    setTimeout(() => (document.title = "RESQ — Dispatch console"), 12000);
    return renderAll();
  }
  if (type === "alert:update") {
    const existed = state.alerts.some((a) => a.id === data.id);
    upsertAlert(data);
    if (!existed) toast(`Alert ${data.id} received`);
    return renderAll();
  }
  if (type === "alert:location") {
    const alert = state.alerts.find((a) => a.id === data.alertId);
    if (!alert) return;
    alert.lat = data.lat;
    alert.lng = data.lng;
    alert.trail = data.trail;
    alert.status = data.status || alert.status;
    if (alert.id === state.selectedId) {
      const coords = $("coords");
      if (coords) coords.textContent = `${data.lat.toFixed(5)}, ${data.lng.toFixed(5)}`;
      drawLayers(alert);
    }
    return;
  }
  if (type === "hospital:update") {
    const i = state.hospitals.findIndex((h) => h.id === data.id);
    if (i >= 0) state.hospitals[i] = data; else state.hospitals.push(data);
    return renderHospitals();
  }
}

function renderPresence(p) {
  if (!p) return;
  $("presence").innerHTML = `<span class="dot live"></span>${p.responders} responder${p.responders === 1 ? "" : "s"} online`;
}

/* ── citizen & family watch ──────────────────────────────── */
function enterWatch() {
  if (state.ws) { state.ws.close(); state.ws = null; }
  $("login-view").classList.add("hidden");
  $("register-view").classList.add("hidden");
  $("app-view").classList.add("hidden");
  $("watch-view").classList.remove("hidden");
  $("user-box").style.display = "flex";
  $("user-name").textContent = `${state.responder.name} · ${state.responder.role.replace("_", " ")}`;
  renderWatch();
  loadWatch();
  connectWatchWs();
}

function connectWatchWs() {
  if (!state.token) return;
  const proto = location.protocol === "https:" ? "wss" : "ws";
  const ws = new WebSocket(`${proto}://${location.host}/ws?role=citizen&token=${encodeURIComponent(state.token)}`);
  state.watchWs = ws;
  ws.onopen = () => setConn(true);
  ws.onclose = () => {
    setConn(false);
    if (state.token && state.watch) setTimeout(connectWatchWs, 3000);
  };
  ws.onerror = () => setConn(false);
  ws.onmessage = (ev) => {
    let msg;
    try { msg = JSON.parse(ev.data); } catch { return; }
    if (msg.type !== "alert:new" && msg.type !== "alert:update") return;
    const alerts = state.watch?.alerts || [];
    const i = alerts.findIndex((a) => a.id === msg.data.id);
    if (i >= 0) alerts[i] = { ...alerts[i], ...msg.data };
    else alerts.unshift(msg.data);
    if (state.watch) state.watch.alerts = alerts.slice(0, 30);
    if (msg.type === "alert:new") {
      beep();
      toast(`Accident alert — ${msg.data.victimName || "a RESQ user"}`, "error");
    }
    renderWatch();
  };
}

async function loadWatch() {
  try {
    const data = await api("/api/citizen/feed");
    state.watch = data;
    setConn(true);
    renderWatch();
  } catch (err) {
    setConn(false);
    if (/session|sign in|401/i.test(err.message)) {
      localStorage.removeItem("resq.token");
      state.token = "";
      showLogin();
    }
    toast(err.message, "error");
  }
}

function renderWatch() {
  const feed = state.watch;
  const alerts = feed?.alerts || [];
  const open = alerts.filter((a) => a.isOpen).length;
  const watches = feed?.watches || "";
  const me = state.responder || feed?.responder;
  const family = me?.role === "FAMILY";
  const phone = feed?.phone || "";
  const sosPanel = $("watch-sos-panel");
  if (sosPanel) sosPanel.classList.toggle("hidden", family);

  $("watch-stats").innerHTML = `
    <div class="stat red"><b>${open}</b><span>Accidents open</span></div>
    <div class="stat"><b>${alerts.length}</b><span>${family ? "Their accidents" : "Your accidents"}</span></div>
    <div class="stat green"><b>${esc(family ? watches || "—" : phone || "—")}</b><span>${family ? "Phone you watch" : "Your SOS number"}</span></div>
  `;
  $("watch-list-title").textContent = family
    ? `Accidents of ${watches || "the person you watch"}`
    : "Your accidents";

  if (!alerts.length) {
    $("watch-list").innerHTML = `<div class="body muted center">${family
      ? "Nothing here yet — their accidents arrive the moment they press SOS or their phone reports a crash."
      : "You have not asked for help yet. Press Send accident SOS above if you are hurt."}</div>`;
  } else {
    $("watch-list").innerHTML = alerts.map((a) => {
      const where = a.address || (a.lat != null ? `${a.lat.toFixed(4)}, ${a.lng.toFixed(4)}` : "location pending");
      return `
      <div class="alert-row">
        <span class="pill ${esc(a.status)}">${esc(STATUS_LABEL[a.status] || a.status)}</span>
        <span class="grow">
          <strong>${esc(a.victimName || "Accident reported")}</strong>
          <span class="meta" style="display:block">${esc(where)}</span>
          <span class="meta mono" style="display:block">${esc(a.id)}${a.hospital ? ` · ${esc(a.hospital.name)}` : ""}</span>
        </span>
        <span class="age">${ago(a.createdAt)}</span>
      </div>`;
    }).join("");
  }

  $("watch-profile").innerHTML = `
    <div class="field"><span>Name</span><b>${esc(me?.name || "—")}</b></div>
    <div class="field"><span>Login id</span><b class="mono">${esc(me?.badgeId || "—")}</b></div>
    <div class="field"><span>Role</span><b>${esc((me?.role || "").replace("_", " "))}</b></div>
    <div class="field"><span>${family ? "Watching" : "Help line"}</span><b>${esc(family ? watches || "—" : phone || "—")}</b></div>
    <p class="tiny muted">${family
      ? "You are the family member: their accidents reach you here from the moment they press SOS, and you follow the responders until it closes. If you are hurt yourself, call 112."
      : "You are the person in the accident: press SOS and dispatch gets your name, number and location, while the family watching your number is notified. Staff accounts see the dispatch queue, never this page."}</p>`;
}

/** The injured citizen asking for help from their own account. */
function sendWatchSos() {
  const button = $("watch-sos-btn");
  if (button.disabled) return;
  const note = $("watch-sos-note").value.trim();
  button.disabled = true;
  button.textContent = "Sending SOS…";
  $("watch-sos-result").textContent = "";

  let settled = false;
  const send = async (coords) => {
    if (settled) return;
    settled = true;
    try {
      const alert = await api("/api/citizen/sos", {
        method: "POST",
        body: {
          note,
          lat: coords?.lat ?? null,
          lng: coords?.lng ?? null,
          accuracy: coords?.accuracy ?? null,
        },
      });
      $("watch-sos-note").value = "";
      $("watch-sos-result").textContent = coords
        ? `Help requested — ${alert.id}. Dispatch has your location now.`
        : `Help requested — ${alert.id}. Allow location access next time so dispatch sees exactly where you are.`;
      beep();
      toast("SOS sent to dispatch", "error");
      loadWatch();
    } catch (err) {
      $("watch-sos-result").textContent = err.message;
      toast(err.message, "error");
    } finally {
      button.disabled = false;
      button.textContent = "Send accident SOS";
    }
  };

  if (!navigator.geolocation) return send(null);
  // never hold the SOS hostage to a slow location fix: send without coordinates after 6 s
  setTimeout(() => send(null), 6000);
  navigator.geolocation.getCurrentPosition(
    (pos) => send({ lat: pos.coords.latitude, lng: pos.coords.longitude, accuracy: pos.coords.accuracy }),
    () => send(null),
    { enableHighAccuracy: true, timeout: 5000, maximumAge: 30000 },
  );
}

/* ── data ────────────────────────────────────────────────── */
async function load() {
  try {
    const data = await api("/api/responder/queue");
    state.alerts = data.alerts || [];
    state.hospitals = data.hospitals || [];
    state.stats = data.stats;
    renderPresence(data.presence);
    setConn(true);
    renderAll();
  } catch (err) {
    setConn(false);
    if (/session|sign in|401/i.test(err.message)) {
      localStorage.removeItem("resq.token");
      state.token = "";
      showLogin();
    }
    toast(err.message, "error");
  }
}

function upsertAlert(alert) {
  const i = state.alerts.findIndex((a) => a.id === alert.id);
  if (i >= 0) state.alerts[i] = { ...state.alerts[i], ...alert };
  else state.alerts.unshift(alert);
}

const selected = () => state.alerts.find((a) => a.id === state.selectedId) || null;

function filteredAlerts() {
  const f = state.filter;
  return state.alerts.filter((a) => {
    if (f === "OPEN") return a.isOpen;
    if (f === "ALL") return true;
    if (f === "CITIZEN") return CITIZEN_KINDS.includes(a.kind);
    return a.kind === f;
  });
}

/* ── render ──────────────────────────────────────────────── */
function renderAll() {
  renderStats();
  renderQueue();
  renderDetail();
  renderHospitals();
}

function renderStats() {
  const s = state.stats || {};
  const open = state.alerts.filter((a) => a.isOpen);
  const unacked = open.filter((a) => a.status === "REPORTED").length;
  const critical = open.filter((a) => a.casualtyLevel === "P1" || a.casualtyLevel === "P2").length;
  const women = open.filter((a) => a.kind === "WOMEN_SAFETY").length;

  $("stats").innerHTML = `
    <div class="stat red"><b>${open.length}</b><span>Open incidents</span></div>
    <div class="stat amber"><b>${unacked}</b><span>Awaiting ack</span></div>
    <div class="stat red"><b>${critical}</b><span>P1 / P2 on scene</span></div>
    <div class="stat"><b>${women}</b><span>Women safety</span></div>
    <div class="stat green"><b>${s.hospitalsWithBeds ?? "—"}</b><span>Hospitals with beds</span></div>
    <div class="stat"><b>${s.avgAckSeconds != null ? s.avgAckSeconds + "s" : "—"}</b><span>Avg ack time</span></div>
    <div class="stat"><b>${s.avgOnSceneSeconds != null ? Math.round(s.avgOnSceneSeconds / 60) + "m" : "—"}</b><span>Avg on scene</span></div>
  `;
}

function renderQueue() {
  const list = filteredAlerts();
  if (!list.length) {
    $("queue").innerHTML = `<div class="body muted center">No incidents in this view.</div>`;
    return;
  }
  $("queue").innerHTML = list
    .map((a) => {
      const where = a.lat != null ? `${a.lat.toFixed(4)}, ${a.lng.toFixed(4)}` : "location pending";
      return `
      <button class="alert-row ${a.id === state.selectedId ? "active" : ""}" data-select="${esc(a.id)}">
        <span class="pill ${esc(a.status)}">${esc(STATUS_LABEL[a.status] || a.status)}</span>
        <span class="grow">
          <strong>${esc(kindLabel(a))}</strong>
          <span class="meta" style="display:block">${esc(a.victimName || "Unnamed device")} · ${esc(SOURCE_LABEL[a.source] || a.source)}</span>
          <span class="meta mono" style="display:block">${esc(where)}${a.casualtyLevel ? ` · ${esc(a.casualtyLevel)}` : ""}</span>
        </span>
        <span class="age">${ago(a.createdAt)}</span>
      </button>`;
    })
    .join("");
}

function kv(label, value) {
  return `<div><span>${esc(label)}</span><b>${value}</b></div>`;
}

function triageBlock(a) {
  const canTriage = ["ACKNOWLEDGED", "EN_ROUTE", "ON_SCENE"].includes(a.status);
  if (!canTriage && !a.casualtyLevel) {
    return `<p class="muted tiny">Casualty verification unlocks after you acknowledge the incident.</p>`;
  }
  const levels = [
    ["P1", "Critical"],
    ["P2", "Serious"],
    ["P3", "Minor"],
    ["P4", "Deceased"],
  ];
  const hospitals = (a.nearestHospitals || [])
    .map((h) => {
      const d = h.distanceKm != null ? `${h.distanceKm} km · ~${h.etaMinutes} min` : "";
      return `<option value="${esc(h.id)}" ${a.hospital?.id === h.id ? "selected" : ""}>
        ${esc(h.name)} — ${h.availableBeds} beds / ${h.icuAvailable} ICU ${d ? `· ${d}` : ""}</option>`;
    })
    .join("");

  return `
    <h3 style="margin:16px 0 8px">On-scene casualty verification</h3>
    ${
      a.casualtyLevel
        ? `<div class="row" style="margin-bottom:10px"><span class="pill ${esc(a.casualtyLevel)} big-pill">${esc(a.casualtyLevel)}</span>
             <span class="muted tiny">${esc(a.triageNotes || "verified on scene")} · ${esc(a.transport || "no transport")}</span></div>`
        : ""
    }
    ${
      canTriage
        ? `<div class="triage-levels" id="triage-levels">
             ${levels
               .map(
                 ([code, label]) =>
                   `<button type="button" data-level="${code}" class="${a.casualtyLevel === code ? "sel" : ""}"><b>${code}</b><br><span class="tiny">${label}</span></button>`,
               )
               .join("")}
           </div>
           <div class="row wrap" style="margin-top:10px">
             <label class="field grow" style="margin:0"><span>Destination hospital</span>
               <select id="triage-hospital"><option value="">— none —</option>${hospitals}</select></label>
             <label class="field grow" style="margin:0"><span>Transport</span>
               <select id="triage-transport">
                 ${["AMBULANCE", "POLICE", "PRIVATE", "NONE"].map((t) => `<option ${a.transport === t ? "selected" : ""}>${t}</option>`).join("")}
               </select></label>
           </div>
           <label class="field" style="margin-top:10px"><span>Clinical note</span>
             <textarea id="triage-notes" rows="2" placeholder="GCS, bleeding, entrapment, consent...">${esc(a.triageNotes || "")}</textarea></label>
           <div class="row wrap" style="margin-bottom:10px">
             <label class="row tiny" style="gap:6px"><input type="checkbox" id="triage-reserve" style="width:auto" checked> Reserve a bed</label>
             <label class="row tiny" style="gap:6px"><input type="checkbox" id="triage-icu" style="width:auto"> Needs ICU</label>
           </div>
           <button class="primary block" data-action="triage">Confirm casualty level &amp; dispatch</button>`
        : ""
    }
  `;
}

function renderDetail() {
  const a = selected();
  if (!a) {
    $("detail-title").textContent = "No incident selected";
    $("detail-status").innerHTML = "";
    $("detail-body").innerHTML = `<p class="muted">Select an incident from the queue. New sensor and keyword alerts appear here automatically.</p>`;
    $("detail-actions").classList.add("hidden");
    $("detail-actions").innerHTML = "";
    if (state.map) { state.map.remove(); state.map = null; }
    return;
  }

  $("detail-title").textContent = `${kindLabel(a)} · ${a.id}`;
  $("detail-status").innerHTML = `<span class="pill ${esc(a.status)}">${esc(STATUS_LABEL[a.status] || a.status)}</span>`;

  const guardians = (a.guardians || [])
    .map((g) => `<a href="tel:${esc(g.phone)}">${esc(g.name)} · ${esc(g.phone)}</a>`)
    .join("<br>") || '<span class="muted">none registered</span>';

  const sensor = [
    a.impactG != null ? `${a.impactG.toFixed(1)} g impact` : null,
    a.rotationRate != null ? `${a.rotationRate.toFixed(1)} rad/s` : null,
    a.confidence != null ? `${Math.round(a.confidence * 100)}% confidence` : null,
    a.speedKmh != null ? `${Math.round(a.speedKmh)} km/h` : null,
  ].filter(Boolean).join(" · ") || "—";

  const events = (a.events || [])
    .map(
      (e) => `<li class="${["ALERT_CREATED", "ON_SCENE", "TRIAGE"].includes(e.type) ? "hot" : ""}">
        <b class="tiny">${esc(e.type.replaceAll("_", " "))}</b> <span class="muted tiny">· ${esc(e.actor)}</span>
        <div class="t">${clock(e.at)}${e.note ? ` — ${esc(e.note)}` : ""}</div></li>`,
    )
    .join("");

  $("detail-body").innerHTML = `
    <div class="row wrap" style="margin-bottom:10px">
      <span class="pill kind ${a.kind === "WOMEN_SAFETY" ? "women" : ""}">${esc(SOURCE_LABEL[a.source] || a.source)}</span>
      ${a.casualtyLevel ? `<span class="pill ${esc(a.casualtyLevel)}">${esc(a.casualtyLevel)}</span>` : ""}
      <span class="muted tiny">raised ${ago(a.createdAt)} ago · updated ${ago(a.updatedAt)} ago</span>
      <span class="grow"></span>
      ${a.audioUrl ? `<a class="btn small" href="${esc(a.audioUrl)}?token=${encodeURIComponent(state.token)}" target="_blank" rel="noopener">▶ Evidence audio</a>` : ""}
      <a class="btn small" href="https://maps.google.com/?q=${a.lat},${a.lng}" target="_blank" rel="noopener">Open in Maps</a>
    </div>

    <div id="map" class="map"></div>

    ${
      a.medicalNotes
        ? `<div class="panel" style="margin-top:12px;border-color:#7a1f2c"><div class="body">
             <h3 style="margin-bottom:4px">Citizen medical note</h3>
             <p style="margin:0;font-size:13px">${esc(a.medicalNotes)}</p>
           </div></div>`
        : ""
    }

    <div class="kv" style="margin-top:14px">
      ${kv("Victim", esc(a.victimName || "Unknown"))}
      ${kv("Phone", a.victimPhone ? `<a href="tel:${esc(a.victimPhone)}">${esc(a.victimPhone)}</a>` : "—")}
      ${kv("Live position", `<span id="coords">${a.lat != null ? `${a.lat.toFixed(5)}, ${a.lng.toFixed(5)}` : "pending"}</span>`)}
      ${kv("Sensor signature", esc(sensor))}
      ${kv("Blood group", a.bloodGroup ? esc(a.bloodGroup) : "—")}
      ${kv("Age", a.age != null ? `${a.age} yrs` : "—")}
      ${kv("Guardians", guardians)}
      ${kv("Nearest police", a.policeStation ? `<a href="tel:${esc(a.policeStation.phone)}">${esc(a.policeStation.name)}</a>${a.policeStation.distanceKm != null ? `<br><span class="muted tiny">${a.policeStation.distanceKm} km</span>` : ""}` : "—")}
      ${kv("Assigned unit", a.assignedUnit
        ? `${esc(a.assignedUnit.name)} <span class="muted tiny">· ${esc(a.assignedUnit.badgeId)}${a.assignedUnit.distanceKm != null ? ` · ${a.assignedUnit.distanceKm} km · ~${a.assignedUnit.etaMinutes} min` : ""}</span>`
        : esc(a.responder || "unassigned"))}
      ${kv("Acknowledged", a.acknowledgedAt ? clock(a.acknowledgedAt) : "—")}
      ${kv("On scene", a.onSceneAt ? clock(a.onSceneAt) : "—")}
      ${kv("Family link", `<a href="${esc(a.trackUrl)}" target="_blank" rel="noopener">/t/${esc(a.trackToken.slice(0, 8))}…</a>`)}
    </div>

    ${a.hospital ? `<div class="panel" style="margin-top:14px; border-color:#1e4b7a">
      <div class="body">
        <h3 style="margin-bottom:6px">Destination facility</h3>
        <div class="row wrap">
          <b class="grow">${esc(a.hospital.name)}</b>
          <span class="pill TRANSPORTING">${esc(a.transport || "TRANSPORT")}</span>
        </div>
        <div class="beds" style="margin-top:6px">
          <span class="b ${a.hospital.availableBeds > 0 ? "ok" : "none"}">${a.hospital.availableBeds} general beds</span>
          <span class="b ${a.hospital.icuAvailable > 0 ? "ok" : "none"}">${a.hospital.icuAvailable} ICU</span>
          <span class="b">trauma L${a.hospital.traumaLevel}</span>
          <span class="b"><a href="tel:${esc(a.hospital.phone)}">${esc(a.hospital.phone)}</a></span>
        </div>
        ${a.hospital.distanceKm != null ? `<p class="muted tiny" style="margin:6px 0 0">${a.hospital.distanceKm} km from the incident · ~${a.hospital.etaMinutes} min</p>` : ""}
      </div></div>` : ""}

    ${triageBlock(a)}

    <h3 style="margin:18px 0 8px">Audit trail</h3>
    <ul class="timeline">${events || '<li class="muted tiny">no events yet</li>'}</ul>
    <label class="field" style="margin-top:12px"><span>Close-out note</span>
      <input id="resolve-note" placeholder="Handed over to ER, patient stable..." value="${esc(a.resolvedNote || "")}" /></label>
  `;

  const actions = [];
  if (a.status === "REPORTED") actions.push(`<button class="primary" data-action="ack">Acknowledge incident</button>`);
  if (a.status === "ACKNOWLEDGED") actions.push(`<button class="primary" data-action="enroute">Start responding</button>`);
  if (a.status === "EN_ROUTE") actions.push(`<button class="primary" data-action="onscene">Mark on scene</button>`);
  if (["ACKNOWLEDGED", "EN_ROUTE", "ON_SCENE", "TRANSPORTING"].includes(a.status)) {
    actions.push(`<button class="green" data-action="resolve">Resolve incident</button>`);
  }
  if (a.victimPhone) actions.push(`<a class="btn" href="tel:${esc(a.victimPhone)}">Call victim</a>`);
  if (a.policeStation) actions.push(`<a class="btn" href="tel:${esc(a.policeStation.phone)}">Call police</a>`);
  $("detail-actions").innerHTML = actions.join("");
  $("detail-actions").classList.toggle("hidden", !actions.length);

  initMap(a);
}

function initMap(a) {
  const el = $("map");
  if (!el) return;
  if (state.map) { state.map.remove(); state.map = null; state.layers = null; }
  if (typeof L === "undefined" || a.lat == null) {
    el.innerHTML = `<div class="map-fallback">Map tiles unavailable${a.lat != null ? `<br><b>${a.lat.toFixed(5)}, ${a.lng.toFixed(5)}</b><br><a href="https://www.openstreetmap.org/?mlat=${a.lat}&mlon=${a.lng}#map=16/${a.lat}/${a.lng}" target="_blank" rel="noopener">Open in OpenStreetMap</a>` : ""}</div>`;
    return;
  }
  state.map = L.map(el, { attributionControl: false, zoomControl: true }).setView([a.lat, a.lng], 15);
  L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", { maxZoom: 19 }).addTo(state.map);
  state.layers = L.layerGroup().addTo(state.map);
  drawLayers(a);
}

function drawLayers(a) {
  if (!state.map || !state.layers || a.lat == null) return;
  state.layers.clearLayers();
  const pts = [];

  if (a.trail && a.trail.length > 1) {
    const line = a.trail.map((p) => [p.lat, p.lng]);
    L.polyline(line, { color: "#ff4d4f", weight: 3, opacity: 0.7, dashArray: "6 6" }).addTo(state.layers);
    pts.push(...line);
  }

  L.circleMarker([a.lat, a.lng], { radius: 9, color: "#fff", weight: 2, fillColor: "#ff4d4f", fillOpacity: 1 })
    .addTo(state.layers)
    .bindTooltip(`Casualty · ${a.id}`, { permanent: false });
  pts.push([a.lat, a.lng]);

  (a.nearestHospitals || []).forEach((h) => {
    L.circleMarker([h.lat, h.lng], { radius: 6, color: "#93c5fd", weight: 1, fillColor: "#3b82f6", fillOpacity: 0.95 })
      .addTo(state.layers)
      .bindTooltip(`${h.name} · ${h.availableBeds} beds / ${h.icuAvailable} ICU`);
    pts.push([h.lat, h.lng]);
  });

  if (pts.length) state.map.fitBounds(pts, { padding: [30, 30], maxZoom: 16 });
}

function bedChip(value, total) {
  const cls = value <= 0 ? "none" : value < total * 0.15 ? "low" : "ok";
  return `<span class="b ${cls}">${value}${total ? "/" + total : ""}</span>`;
}

function renderHospitals() {
  const a = selected();
  const list = [...state.hospitals].sort((x, y) => {
    if (a && a.lat != null) {
      const dx = haversineKm(a.lat, a.lng, x.lat, x.lng);
      const dy = haversineKm(a.lat, a.lng, y.lat, y.lng);
      if (Math.abs(dx - dy) > 1) return dx - dy;
    }
    return y.availableBeds - x.availableBeds;
  });

  $("hospital-list").innerHTML = list
    .slice(0, 18)
    .map((h) => {
      const distance = a && a.lat != null ? haversineKm(a.lat, a.lng, h.lat, h.lng) : null;
      return `<div class="hosp">
        <div class="row"><span class="name grow">${esc(h.name)}</span>
          ${h.traumaLevel <= 2 ? `<span class="pill P2 tiny">Trauma L${h.traumaLevel}</span>` : ""}</div>
        <div class="muted tiny">${esc(h.type)}${distance != null ? ` · ${distance.toFixed(1)} km · ~${Math.max(1, Math.round((distance / 26) * 60))} min` : ""}</div>
        <div class="beds">
          ${bedChip(h.availableBeds, h.totalBeds)}<span class="tiny muted" style="align-self:center">beds</span>
          ${bedChip(h.icuAvailable, h.icuTotal)}<span class="tiny muted" style="align-self:center">ICU</span>
          <span class="b"><a href="tel:${esc(h.phone)}">${esc(h.phone)}</a></span>
        </div>
      </div>`;
    })
    .join("") || '<div class="body muted">No facilities.</div>';

  const select = $("bed-hospital");
  const previous = select.value;
  select.innerHTML = state.hospitals
    .map((h) => `<option value="${esc(h.id)}">${esc(h.name)}</option>`)
    .join("");
  if (previous && state.hospitals.some((h) => h.id === previous)) select.value = previous;
  syncBedInputs();
}

function syncBedInputs() {
  const h = state.hospitals.find((x) => x.id === $("bed-hospital").value);
  $("bed-general").value = h ? h.availableBeds : "";
  $("bed-icu").value = h ? h.icuAvailable : "";
  $("bed-general").max = h ? h.totalBeds : 100000;
  $("bed-icu").max = h ? h.icuTotal : 100000;
}

/* ── actions ─────────────────────────────────────────────── */
async function act(action, alert) {
  const base = `/api/alerts/${encodeURIComponent(alert.id)}`;
  try {
    if (action === "ack") await api(`${base}/ack`, { method: "POST", body: {} });
    if (action === "enroute") await api(`${base}/enroute`, { method: "POST", body: {} });
    if (action === "onscene") {
      const coords = await new Promise((resolve) => {
        if (!navigator.geolocation) return resolve({});
        navigator.geolocation.getCurrentPosition(
          (pos) => resolve({ lat: pos.coords.latitude, lng: pos.coords.longitude }),
          () => resolve({}),
          { timeout: 4000 },
        );
      });
      await api(`${base}/onscene`, { method: "POST", body: coords });
    }
    if (action === "resolve") {
      const note = $("resolve-note")?.value || "Incident closed by responder";
      await api(`${base}/resolve`, { method: "POST", body: { note } });
    }
    toast(`${action} recorded`, "ok");
    await load();
  } catch (err) {
    toast(err.message, "error");
  }
}

async function submitTriage(alert) {
  const level = document.querySelector(".triage-levels button.sel")?.dataset.level;
  if (!level) return toast("Pick a casualty level (P1–P4) first", "error");
  const hospitalId = $("triage-hospital")?.value || null;
  const body = {
    casualtyLevel: level,
    triageNotes: $("triage-notes")?.value || "",
    hospitalId,
    transport: $("triage-transport")?.value || null,
    reserveBed: $("triage-reserve")?.checked && Boolean(hospitalId),
    icuRequired: $("triage-icu")?.checked || false,
  };
  try {
    await api(`/api/alerts/${encodeURIComponent(alert.id)}/triage`, { method: "POST", body });
    toast(`Casualty ${level} confirmed${hospitalId ? ", bed requested" : ""}`, "ok");
    await load();
  } catch (err) {
    toast(err.message, "error");
  }
}

async function saveBeds() {
  const id = $("bed-hospital").value;
  if (!id) return;
  const availableBeds = Number($("bed-general").value);
  const icuAvailable = Number($("bed-icu").value);
  if (!Number.isFinite(availableBeds) || !Number.isFinite(icuAvailable)) return toast("Enter valid bed counts", "error");
  try {
    const hospital = await api(`/api/hospitals/${encodeURIComponent(id)}/availability`, {
      method: "PUT",
      body: { availableBeds, icuAvailable },
    });
    const i = state.hospitals.findIndex((h) => h.id === hospital.id);
    if (i >= 0) state.hospitals[i] = hospital;
    renderHospitals();
    toast(`${hospital.name}: ${hospital.availableBeds} beds / ${hospital.icuAvailable} ICU`, "ok");
  } catch (err) {
    toast(err.message, "error");
  }
}

/* ── wiring ──────────────────────────────────────────────── */
function bindUi() {
  $("login-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      const data = await api("/api/responder/login", {
        method: "POST",
        body: { badgeId: $("badge").value.trim(), pin: $("pin").value.trim() },
      });
      state.token = data.token;
      state.responder = data.responder;
      localStorage.setItem("resq.token", data.token);
      if (isCitizenRole(data.responder.role)) enterWatch(); else enterApp();
      toast(`Signed in as ${data.responder.name}`, "ok");
    } catch (err) {
      toast(err.message, "error");
    }
  });

  $("to-register").addEventListener("click", () => showRegister());
  $("to-login").addEventListener("click", () => showLogin());
  $("watch-refresh").addEventListener("click", () => loadWatch());
  $("watch-sos-btn").addEventListener("click", () => sendWatchSos());

  // A family account has to name the person whose accidents reach it.
  $("reg-role").addEventListener("change", (e) => {
    const family = e.target.value === "FAMILY";
    $("reg-watch-field").classList.toggle("hidden", !family);
    $("reg-watches").required = family;
  });

  $("register-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const pin = $("reg-pin").value.trim();
    const pinConfirm = $("reg-pin2").value.trim();
    if (!/^\d{4,6}$/.test(pin)) return toast("Choose a PIN of 4–6 digits", "error");
    if (pin !== pinConfirm) return toast("The two PINs do not match", "error");

    try {
      const data = await api("/api/responder/register", {
        method: "POST",
        body: {
          badgeId: $("reg-badge").value.trim(),
          name: $("reg-name").value.trim(),
          role: $("reg-role").value,
          station: $("reg-station").value.trim(),
          phone: $("reg-phone").value.trim(),
          watches: $("reg-watches").value.trim(),
          pin,
        },
      });
      state.token = data.token;
      state.responder = data.responder;
      localStorage.setItem("resq.token", data.token);
      $("register-form").reset();
      $("reg-watch-field").classList.add("hidden");
      if (isCitizenRole(data.responder.role)) enterWatch(); else enterApp();
      toast(`Account created — signed in as ${data.responder.name}`, "ok");
    } catch (err) {
      toast(err.message, "error");
    }
  });

  $("logout-btn").addEventListener("click", async () => {
    try { await api("/api/responder/logout", { method: "POST", body: {} }); } catch { /* ignore */ }
    localStorage.removeItem("resq.token");
    state.token = "";
    state.responder = null;
    state.watch = null;
    if (state.ws) state.ws.close();
    if (state.watchWs) state.watchWs.close();
    showLogin();
  });

  $("filter").addEventListener("change", (e) => {
    state.filter = e.target.value;
    renderQueue();
  });

  $("refresh-hosp").addEventListener("click", load);
  $("bed-hospital").addEventListener("change", syncBedInputs);
  $("bed-save").addEventListener("click", saveBeds);

  document.addEventListener("click", (e) => {
    const row = e.target.closest("[data-select]");
    if (row) {
      state.selectedId = row.dataset.select;
      renderQueue();
      renderDetail();
      renderHospitals();
      return;
    }

    const levelBtn = e.target.closest("[data-level]");
    if (levelBtn) {
      document.querySelectorAll(".triage-levels button").forEach((b) => b.classList.remove("sel"));
      levelBtn.classList.add("sel");
      return;
    }

    const actionBtn = e.target.closest("[data-action]");
    if (actionBtn) {
      const alert = selected();
      if (!alert) return;
      if (actionBtn.dataset.action === "triage") return submitTriage(alert);
      return act(actionBtn.dataset.action, alert);
    }
  });

  // keep ages fresh
  setInterval(() => {
    if (!state.token) return;
    if (state.watch) return renderWatch();
    renderQueue();
    renderStats();
  }, 10000);
}

async function boot() {
  bindUi();
  if (!state.token) return showLogin();
  try {
    const me = await api("/api/responder/me");
    state.responder = me.responder;
    if (isCitizenRole(me.responder.role)) enterWatch(); else enterApp();
  } catch {
    localStorage.removeItem("resq.token");
    state.token = "";
    showLogin();
  }
}

boot();

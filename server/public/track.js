/* RESQ family tracking page. The URL token is the only credential. */
"use strict";

const token = location.pathname.split("/").filter(Boolean).pop() || "";
const root = document.getElementById("root");

const STATUS_TEXT = {
  REPORTED: ["Alert received", "Responders have been notified. Waiting for acknowledgement."],
  ACKNOWLEDGED: ["Help is on the way", "A responder unit has acknowledged the alert."],
  EN_ROUTE: ["Unit en route", "Emergency services are travelling to the location."],
  ON_SCENE: ["Responder on scene", "The casualty is being assessed and triaged."],
  TRANSPORTING: ["Being transported", "The patient is on the way to hospital."],
  RESOLVED: ["Incident closed", "The responding unit has closed this incident."],
  CANCELLED: ["Alert cancelled", "The alert was cancelled from the reporting device."],
};
const SOURCE_LABEL = { SENSOR: "Crash sensors", VOICE: "Voice keyword", SHAKE: "Shake gesture", MANUAL: "Manual SOS" };

const esc = (v) =>
  String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const clock = (ts) => (ts ? new Date(ts).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) : "—");
function ago(ts) {
  const s = Math.max(0, Math.round((Date.now() - ts) / 1000));
  if (s < 60) return `${s}s ago`;
  if (s < 3600) return `${Math.floor(s / 60)}m ago`;
  return `${Math.floor(s / 3600)}h ago`;
}

let map = null;
let layers = null;
let current = null;

function setConn(ok, text) {
  document.getElementById("conn-dot").className = "dot " + (ok ? "live" : "down");
  document.getElementById("conn-text").textContent = text || (ok ? "live" : "reconnecting…");
}

async function fetchData() {
  const res = await fetch(`/api/track/${encodeURIComponent(token)}`);
  if (!res.ok) {
    const body = await res.json().catch(() => ({}));
    throw new Error(body.error || "This tracking link is invalid or has expired.");
  }
  return res.json();
}

function render(data) {
  current = data;
  const a = data.alert;
  const [title, subtitle] = STATUS_TEXT[a.status] || [a.status, ""];
  const hospital = a.hospital;
  const events = (a.events || [])
    .map(
      (e) => `<li class="${["ALERT_CREATED", "ON_SCENE", "TRIAGE"].includes(e.type) ? "hot" : ""}">
        <b class="tiny">${esc(e.type.replaceAll("_", " "))}</b>
        <div class="t">${clock(e.at)}${e.note ? ` — ${esc(e.note)}` : ""}</div></li>`,
    )
    .join("");

  root.innerHTML = `
    <div class="hero-status">
      <div class="row wrap" style="margin-bottom:8px">
        <span class="pill ${esc(a.status)} big-pill">${esc(a.status.replaceAll("_", " "))}</span>
        ${a.casualtyLevel ? `<span class="pill ${esc(a.casualtyLevel)} big-pill">${esc(a.casualtyLevel)}</span>` : ""}
        <span class="grow"></span>
        <span class="muted tiny">${ago(a.createdAt)}</span>
      </div>
      <h2>${esc(title)}</h2>
      <p class="muted" style="margin:4px 0 0">${esc(subtitle)}</p>
      <p class="tiny muted" style="margin:10px 0 0">
        ${esc(a.victimName || "Registered user")} · alert ${esc(a.id)} · detected by ${esc(SOURCE_LABEL[a.source] || a.source)}
      </p>
    </div>

    <div id="track-map" class="map track-map"></div>

    <div class="sos-big" style="margin:14px 0">
      <a href="tel:108">🚑 108 ambulance</a>
      <a href="tel:100">🚓 100 police</a>
      <a href="tel:${a.victimPhone ? esc(a.victimPhone) : "112"}">📞 Call them</a>
    </div>

    <div class="panel" style="margin-bottom:14px">
      <div class="head"><h2>Live status</h2></div>
      <div class="body">
        <div class="kv">
          <div><span>Last position</span><b>${a.lat != null ? `${a.lat.toFixed(5)}, ${a.lng.toFixed(5)}` : "pending"}</b></div>
          <div><span>Location accuracy</span><b>${a.accuracy != null ? Math.round(a.accuracy) + " m" : "—"}</b></div>
          <div><span>Responding unit</span><b>${esc(a.assignedUnit?.name || a.responder || "dispatching")}${a.assignedUnit?.distanceKm != null ? `<br><span class="tiny muted">${a.assignedUnit.distanceKm} km away · ~${a.assignedUnit.etaMinutes} min</span>` : ""}</b></div>
          <div><span>On scene</span><b>${a.onSceneAt ? clock(a.onSceneAt) : "not yet"}</b></div>
          <div><span>Nearest police</span><b>${esc(a.policeStation?.name || "—")}</b></div>
          <div><span>Guardians notified</span><b>${(a.guardians || []).length}</b></div>
        </div>
      </div>
    </div>

    ${
      hospital
        ? `<div class="panel" style="margin-bottom:14px; border-color:#1e4b7a">
             <div class="head"><h2>Hospital for this casualty</h2></div>
             <div class="body">
               <b>${esc(hospital.name)}</b>
               <p class="muted tiny" style="margin:4px 0 8px">${esc(hospital.address)}</p>
               <div class="beds">
                 <span class="b ${hospital.availableBeds > 0 ? "ok" : "none"}">${hospital.availableBeds} beds free</span>
                 <span class="b ${hospital.icuAvailable > 0 ? "ok" : "none"}">${hospital.icuAvailable} ICU free</span>
                 <span class="b"><a href="tel:${esc(hospital.phone)}">${esc(hospital.phone)}</a></span>
               </div>
             </div>
           </div>`
        : ""
    }

    <div class="panel" style="margin-bottom:14px">
      <div class="head"><h2>Timeline</h2></div>
      <div class="body"><ul class="timeline">${events || '<li class="muted tiny">no events yet</li>'}</ul></div>
    </div>

    ${(a.guardians || []).length ? `<div class="panel"><div class="head"><h2>Guardians notified</h2></div>
      <div class="body">${a.guardians.map((g) => `<div class="row" style="margin-bottom:6px"><span class="grow">${esc(g.name)}</span><a href="tel:${esc(g.phone)}">${esc(g.phone)}</a></div>`).join("")}</div></div>` : ""}

    <p class="footer-note">
      This page updates live. Keep it open for the family.<br>
      If the situation is life-threatening right now call <b>112</b>.
    </p>
  `;

  initMap(a);
  document.title = `${title} — RESQ`;
}

function initMap(a) {
  const el = document.getElementById("track-map");
  if (!el) return;
  if (map) { map.remove(); map = null; layers = null; }
  if (typeof L === "undefined" || a.lat == null) {
    el.innerHTML = `<div class="map-fallback">Map unavailable${a.lat != null ? `<br><b>${a.lat.toFixed(5)}, ${a.lng.toFixed(5)}</b>` : ""}</div>`;
    return;
  }
  map = L.map(el, { attributionControl: false, zoomControl: false }).setView([a.lat, a.lng], 15);
  L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", { maxZoom: 19 }).addTo(map);
  layers = L.layerGroup().addTo(map);
  drawLayers(a);
}

function drawLayers(a) {
  if (!map || !layers || a.lat == null) return;
  layers.clearLayers();
  const pts = [];
  if (a.trail && a.trail.length > 1) {
    const line = a.trail.map((p) => [p.lat, p.lng]);
    L.polyline(line, { color: "#ff4d4f", weight: 3, opacity: 0.65, dashArray: "6 6" }).addTo(layers);
    pts.push(...line);
  }
  L.circleMarker([a.lat, a.lng], { radius: 10, color: "#fff", weight: 2, fillColor: "#ff4d4f", fillOpacity: 1 }).addTo(layers);
  pts.push([a.lat, a.lng]);
  if (a.assignedUnit?.lat != null && a.assignedUnit?.lng != null) {
    L.circleMarker([a.assignedUnit.lat, a.assignedUnit.lng], { radius: 7, color: "#fff", weight: 2, fillColor: "#22c55e", fillOpacity: 1 })
      .addTo(layers)
      .bindTooltip(`Ambulance ${a.assignedUnit.badgeId}`, { permanent: false });
    pts.push([a.assignedUnit.lat, a.assignedUnit.lng]);
  }
  (a.hospital ? [a.hospital] : []).forEach((h) =>
    L.circleMarker([h.lat, h.lng], { radius: 6, color: "#93c5fd", fillColor: "#3b82f6", fillOpacity: 0.9 })
      .addTo(layers)
      .bindTooltip(h.name),
  );
  map.fitBounds(pts, { padding: [30, 30], maxZoom: 16 });
}

function connectWs(alertId) {
  const proto = location.protocol === "https:" ? "wss" : "ws";
  const ws = new WebSocket(`${proto}://${location.host}/ws?role=follow&token=${encodeURIComponent(token)}`);
  ws.onopen = () => setConn(true, "live");
  ws.onclose = () => {
    setConn(false, "reconnecting…");
    setTimeout(() => connectWs(alertId), 4000);
  };
  ws.onmessage = (ev) => {
    let msg;
    try { msg = JSON.parse(ev.data); } catch { return; }
    if (msg.type === "alert:location" && current) {
      current.alert.lat = msg.data.lat;
      current.alert.lng = msg.data.lng;
      current.alert.trail = msg.data.trail;
      drawLayers(current.alert);
      return;
    }
    if (msg.type === "alert:update") {
      fetchData().then(render).catch(() => {});
    }
  };
}

async function boot() {
  try {
    const data = await fetchData();
    render(data);
    connectWs(data.alert.id);
    // safety net if the socket drops without firing close
    setInterval(() => {
      if (!document.hidden) fetchData().then((d) => { if (d.alert.status !== current?.alert.status) render(d); }).catch(() => {});
    }, 20000);
  } catch (err) {
    root.innerHTML = `<div class="panel"><div class="body">
      <h2>Link unavailable</h2>
      <p class="muted">${esc(err.message)}</p>
      <p class="muted tiny">Ask the person who raised the alert for a fresh tracking link.</p>
      <a class="btn" href="tel:112">Call 112</a>
    </div></div>`;
    setConn(false, "no link");
  }
}

boot();

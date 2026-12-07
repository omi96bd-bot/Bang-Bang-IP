// Shared by background.js (importScripts) and popup.js (<script>)

const DEFAULT_CFG = {
  notify: true,        // notification when IP changes / phone goes offline
  autoReconnect: true, // re-apply the proxy if Chrome's setting was lost
  matchTz: true,       // timezone follows the phone's IP
  matchLang: true,     // Accept-Language + navigator.language follow the IP
  matchGeo: true,      // navigator.geolocation follows the IP
  webrtc: true,        // stop WebRTC leaking the real IP while connected
  syncOn: true,        // sync phones + settings across browsers (chrome.storage.sync)
  syncPass: false      // also sync passwords (off by default)
};
const LOCAL_ONLY = ["syncOn", "syncPass"];

const LANG = {
  BD: "bn-BD", IN: "en-IN", PK: "en-PK", NP: "ne-NP", LK: "si-LK", US: "en-US", GB: "en-GB",
  CA: "en-CA", AU: "en-AU", NZ: "en-NZ", IE: "en-IE", SG: "en-SG", PH: "en-PH", ZA: "en-ZA",
  NG: "en-NG", DE: "de-DE", AT: "de-AT", CH: "de-CH", FR: "fr-FR", BE: "nl-BE", NL: "nl-NL",
  ES: "es-ES", MX: "es-MX", AR: "es-AR", CO: "es-CO", CL: "es-CL", IT: "it-IT", PT: "pt-PT",
  BR: "pt-BR", RU: "ru-RU", UA: "uk-UA", PL: "pl-PL", SE: "sv-SE", NO: "nb-NO", DK: "da-DK",
  FI: "fi-FI", TR: "tr-TR", JP: "ja-JP", KR: "ko-KR", CN: "zh-CN", TW: "zh-TW", HK: "zh-HK",
  MY: "ms-MY", ID: "id-ID", TH: "th-TH", VN: "vi-VN", SA: "ar-SA", AE: "ar-AE", EG: "ar-EG",
  IL: "he-IL", IR: "fa-IR", GR: "el-GR", CZ: "cs-CZ", RO: "ro-RO", HU: "hu-HU"
};

function langsFor(cc, fallback) {
  const l = LANG[cc];
  if (!l) return fallback && fallback.length ? fallback : ["en-US", "en"];
  const base = l.split("-")[0];
  return base === "en" ? [l, "en"] : [l, base, "en-US", "en"];
}
function acceptLang(langs) {
  return langs.map((l, i) => (i === 0 ? l : `${l};q=${Math.max(0.1, 1 - i * 0.1).toFixed(1)}`)).join(",");
}

async function getAll() {
  const s = await chrome.storage.local.get({
    hosts: [], activeId: null, selId: null, cfg: {}, history: [], geo: null,
    lastIp: {}, online: {}, updatedAt: 0, rotatingUntil: 0, match: null, syncError: null
  });
  s.cfg = { ...DEFAULT_CFG, ...s.cfg };
  return s;
}

async function api(h, path, ms = 4000) {
  const ctl = new AbortController();
  const t = setTimeout(() => ctl.abort(), ms);
  try {
    const headers = {};
    if (h.username) {
      headers.Authorization = "Basic " + btoa(unescape(encodeURIComponent(`${h.username}:${h.password || ""}`)));
    }
    const r = await fetch(`http://${h.host}:${h.controlPort}${path}`, { headers, signal: ctl.signal, cache: "no-store" });
    return await r.json();
  } finally {
    clearTimeout(t);
  }
}

// ---------- sync across browsers (chrome.storage.sync) ----------
async function pushSync() {
  const s = await getAll();
  if (!s.cfg.syncOn) return;
  try {
    const hosts = s.hosts.map((h) => {
      if (s.cfg.syncPass) return h;
      const { password, ...rest } = h;
      return rest;
    });
    const cfg = { ...s.cfg };
    LOCAL_ONLY.forEach((k) => delete cfg[k]);
    await chrome.storage.sync.set({ hosts, cfg, updatedAt: s.updatedAt });
    await chrome.storage.local.set({ syncError: null });
  } catch (e) {
    await chrome.storage.local.set({ syncError: String((e && e.message) || e) });
  }
}

// returns true if newer data was pulled from the cloud
async function pullSync() {
  const s = await getAll();
  if (!s.cfg.syncOn) return false;
  const r = await chrome.storage.sync.get({ hosts: null, cfg: null, updatedAt: 0 });
  if (!r.hosts || r.updatedAt <= s.updatedAt) return false;
  const hosts = r.hosts.map((rh) => {
    const l = s.hosts.find((x) => x.id === rh.id);
    return { ...rh, password: rh.password !== undefined ? rh.password : l ? l.password || "" : "" };
  });
  const cfg = { ...s.cfg, ...(r.cfg || {}), syncOn: s.cfg.syncOn, syncPass: s.cfg.syncPass };
  await chrome.storage.local.set({ hosts, cfg, updatedAt: r.updatedAt });
  return true;
}

async function syncInit() {
  const s = await getAll();
  if (!s.cfg.syncOn) return;
  if (await pullSync()) return;
  const r = await chrome.storage.sync.get({ updatedAt: 0 });
  if (s.updatedAt > r.updatedAt) await pushSync();
}

// save phones and/or settings locally, then push to the cloud
async function persist(patch) {
  const next = { updatedAt: Date.now() };
  if (patch.hosts) next.hosts = patch.hosts;
  if (patch.cfg) next.cfg = patch.cfg;
  await chrome.storage.local.set(next);
  await pushSync();
}

// ---------- pairing codes (shared by popup and scan page) ----------
const uid = () => Math.random().toString(36).slice(2, 10);

function decodeCode(text) {
  const t = String(text || "").trim();
  if (!t.startsWith("BB1.")) throw new Error("This is not a Bang Bang IP code");
  let b = t.slice(4).replace(/-/g, "+").replace(/_/g, "/");
  b += "=".repeat((4 - (b.length % 4)) % 4);
  const bytes = Uint8Array.from(atob(b), (c) => c.charCodeAt(0));
  const j = JSON.parse(new TextDecoder().decode(bytes));
  if (j.v !== 1 || !j.id || !j.k) throw new Error("The code is incomplete");
  return j;
}

// builds a code for a saved phone (used for "Show QR" to move a phone to another browser)
function encodeCode(h) {
  const j = { v: 1, id: h.deviceId || h.id, u: h.username || "", k: h.password || "",
    h: h.host, l: "", p: Number(h.proxyPort) || 8080, c: Number(h.controlPort) || 8081 };
  const bin = String.fromCharCode(...new TextEncoder().encode(JSON.stringify(j)));
  return "BB1." + btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

// verifies the phone's Device ID, saves it, returns { id, verified }
async function pairFromCode(text, label) {
  const j = decodeCode(text);
  const addrs = [j.h, j.l].filter(Boolean);
  if (!addrs.length) throw new Error("The code has no phone address. Turn on Tailscale on the phone and copy it again.");
  const base = {
    id: j.id, deviceId: j.id, label: label || j.id,
    proxyPort: j.p || 8080, controlPort: j.c || 8081, username: j.u || j.id, password: j.k
  };
  let chosen = addrs[0], verified = false;
  for (const host of addrs) {
    try {
      const st = await api({ ...base, host }, "/status", 4000);
      if (st.device_id === j.id) { chosen = host; verified = true; break; }
    } catch (e) {}
  }
  const s = await getAll();
  const h = { ...base, host: chosen };
  const hosts = s.hosts.some((x) => x.id === j.id)
    ? s.hosts.map((x) => (x.id === j.id ? { ...x, ...h, label: label || x.label || h.label } : x))
    : [...s.hosts, h];
  await persist({ hosts });
  await chrome.storage.local.set({ selId: j.id });
  return { id: j.id, verified };
}

// Phone Proxy Sync - service worker (MV3)
importScripts("common.js");

const ALARM = "ps-watch";
const RES_TYPES = ["main_frame", "sub_frame", "stylesheet", "script", "image", "font", "object",
  "xmlhttprequest", "ping", "media", "websocket", "other"];

function ensureAlarm() {
  chrome.alarms.get(ALARM).then((a) => { if (!a) chrome.alarms.create(ALARM, { periodInMinutes: 0.5 }); });
}
function badge(text, color) {
  chrome.action.setBadgeText({ text });
  if (color) chrome.action.setBadgeBackgroundColor({ color });
}
function notify(cfg, title, message) {
  if (!cfg.notify) return;
  chrome.notifications.create({ type: "basic", iconUrl: "icon128.png", title, message });
}

// ---------- proxy ----------
async function setProxy(h) {
  await chrome.proxy.settings.set({
    value: {
      mode: "fixed_servers",
      rules: {
        singleProxy: { scheme: "http", host: h.host, port: Number(h.proxyPort) || 8080 },
        bypassList: ["<local>", "localhost", "127.0.0.1", h.host] // phone's control port stays direct
      }
    },
    scope: "regular"
  });
}

async function ensureProxy(h) {
  const cur = await chrome.proxy.settings.get({ incognito: false });
  if (cur.levelOfControl === "controlled_by_other_extensions" || cur.levelOfControl === "not_controllable") return;
  const p = cur.value && cur.value.rules && cur.value.rules.singleProxy;
  const ok = cur.value && cur.value.mode === "fixed_servers" && p &&
    p.host === h.host && Number(p.port) === (Number(h.proxyPort) || 8080);
  if (!ok) await setProxy(h);
}

async function connect(id) {
  const s = await getAll();
  const h = s.hosts.find((x) => x.id === id);
  if (!h) throw new Error("Phone not found");
  await setProxy(h);
  await chrome.storage.local.set({ activeId: id });
  badge("ON", "#1D9E75");
  await applyMatching();
  watch();
}

async function disconnect() {
  await chrome.proxy.settings.clear({ scope: "regular" });
  await chrome.storage.local.set({ activeId: null });
  badge("", null);
  await applyMatching();
}

// ---------- proxy auth ----------
const tried = new Set();
chrome.webRequest.onAuthRequired.addListener(
  (details, cb) => {
    if (!details.isProxy) return cb({});
    getAll().then(({ hosts, activeId }) => {
      const h = hosts.find((x) => x.id === activeId);
      if (!h || !h.username || tried.has(details.requestId)) return cb({});
      tried.add(details.requestId);
      setTimeout(() => tried.delete(details.requestId), 60000);
      cb({ authCredentials: { username: h.username, password: h.password || "" } });
    });
  },
  { urls: ["<all_urls>"] },
  ["asyncBlocking"]
);

// ---------- IP geo lookup ----------
async function getJson(url) {
  const c = new AbortController();
  const t = setTimeout(() => c.abort(), 7000);
  try {
    const r = await fetch(url, { signal: c.signal, cache: "no-store" });
    return await r.json();
  } finally { clearTimeout(t); }
}

async function lookupGeo(ip) {
  try {
    const j = await getJson(`https://ipwho.is/${encodeURIComponent(ip)}`);
    if (j && j.success !== false && j.timezone) {
      return { ip, cc: j.country_code, country: j.country, city: j.city, tz: j.timezone.id,
        lat: j.latitude, lon: j.longitude, langs: langsFor(j.country_code) };
    }
  } catch (e) {}
  try {
    const j = await getJson(`https://ipapi.co/${encodeURIComponent(ip)}/json/`);
    if (j && j.timezone && !j.error) {
      return { ip, cc: j.country_code, country: j.country_name, city: j.city, tz: j.timezone,
        lat: j.latitude, lon: j.longitude,
        langs: langsFor(j.country_code, String(j.languages || "").split(",").filter(Boolean)) };
    }
  } catch (e) {}
  return null;
}

// ---------- make the browser look like it is where the IP is ----------
async function applyMatching() {
  const s = await getAll();
  const c = s.cfg, g = s.geo;
  const connected = !!s.activeId;
  const on = connected && g;

  const match = on ? {
    tz: c.matchTz ? g.tz : null,
    langs: c.matchLang ? g.langs : null,
    lat: c.matchGeo ? g.lat : null,
    lon: c.matchGeo ? g.lon : null
  } : null;
  await chrome.storage.local.set({ match });

  const rules = on && c.matchLang ? [{
    id: 1, priority: 1,
    action: { type: "modifyHeaders", requestHeaders: [{ header: "Accept-Language", operation: "set", value: acceptLang(g.langs) }] },
    condition: { resourceTypes: RES_TYPES }
  }] : [];
  try { await chrome.declarativeNetRequest.updateDynamicRules({ removeRuleIds: [1], addRules: rules }); } catch (e) {}

  try {
    if (connected && c.webrtc) {
      await chrome.privacy.network.webRTCIPHandlingPolicy.set({ value: "disable_non_proxied_udp" });
    } else {
      await chrome.privacy.network.webRTCIPHandlingPolicy.clear({});
    }
  } catch (e) {}
}

// ---------- IP change handling ----------
async function onIpChanged(h, prev, ip, s) {
  const geo = s.geo && s.geo.ip === ip ? s.geo : await lookupGeo(ip);
  const seen = s.history.some((e) => e.ip === ip && e.phoneId === h.id);
  const entry = {
    ts: Date.now(), phoneId: h.id, label: h.label || h.host, ip, prev: prev || null,
    cc: geo && geo.cc, city: geo && geo.city, tz: geo && geo.tz, repeat: seen
  };
  await chrome.storage.local.set({
    history: [entry, ...s.history].slice(0, 100),
    lastIp: { ...s.lastIp, [h.id]: ip },
    geo
  });
  await applyMatching();
  if (prev) {
    notify(s.cfg, seen ? "IP changed (seen before)" : "IP changed",
      `${prev} → ${ip}${geo ? ` · ${geo.city || ""} ${geo.cc || ""}` : ""}`);
  }
}

let watching = false;
async function watch() {
  if (watching) return;
  watching = true;
  try {
    const s = await getAll();
    const h = s.hosts.find((x) => x.id === s.activeId);
    if (!h) return;

    let st = null;
    try { st = await api(h, "/status", 5000); } catch (e) {}

    const online = { ...s.online };
    const o = online[h.id] || { up: true, fails: 0 };

    if (!st) {
      if (Date.now() < s.rotatingUntil) return; // expected drop during rotation
      o.fails += 1;
      if (o.fails >= 2 && o.up) {
        o.up = false;
        notify(s.cfg, "Phone unreachable", `${h.label || h.host} is not responding. Check Tailscale and the app.`);
        badge("OFF", "#c0392b");
      }
      online[h.id] = o;
      await chrome.storage.local.set({ online });
      return;
    }

    if (!o.up) notify(s.cfg, "Phone is back online", `${h.label || h.host} is reachable again.`);
    online[h.id] = { up: true, fails: 0 };
    await chrome.storage.local.set({ online });
    badge("ON", "#1D9E75");

    if (st.rotating) return;
    const ip = st.public_ip;
    if (ip && ip !== "—" && s.lastIp[h.id] !== ip) await onIpChanged(h, s.lastIp[h.id], ip, s);
    if (s.cfg.autoReconnect) await ensureProxy(h);
  } finally {
    watching = false;
  }
}

// ---------- wiring ----------
chrome.alarms.onAlarm.addListener((a) => { if (a.name === ALARM) watch(); });

chrome.storage.onChanged.addListener(async (_ch, area) => {
  if (area !== "sync") return;
  if (await pullSync()) {
    await applyMatching();
    const s = await getAll();
    const h = s.hosts.find((x) => x.id === s.activeId);
    if (h && s.cfg.autoReconnect) await ensureProxy(h);
  }
});

chrome.runtime.onMessage.addListener((msg, _sender, send) => {
  (async () => {
    try {
      if (msg.type === "connect") await connect(msg.id);
      else if (msg.type === "disconnect") await disconnect();
      else if (msg.type === "watchNow") await watch();
      else if (msg.type === "applyNow") await applyMatching();
      else if (msg.type === "syncNow") await syncInit();
      send({ ok: true });
    } catch (e) {
      send({ ok: false, error: String((e && e.message) || e) });
    }
  })();
  return true;
});

async function boot() {
  ensureAlarm();
  await syncInit();
  const s = await getAll();
  badge(s.activeId ? "ON" : "", s.activeId ? "#1D9E75" : null);
  await applyMatching();
  if (s.activeId) watch();
}
chrome.runtime.onStartup.addListener(boot);
chrome.runtime.onInstalled.addListener(boot);
ensureAlarm();

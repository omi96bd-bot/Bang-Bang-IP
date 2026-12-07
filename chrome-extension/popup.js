const $ = (id) => document.getElementById(id);
let S = null;
let rotating = false;
let editingId = null;
let lastKick = 0;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const setMsg = (t) => { $("msg").textContent = t || ""; };
const cur = () => S && S.hosts.find((h) => h.id === S.selId);

function fmtBytes(b) {
  if (b >= 1073741824) return (b / 1073741824).toFixed(2) + " GB";
  if (b >= 1048576) return (b / 1048576).toFixed(1) + " MB";
  return Math.round(b / 1024) + " KB";
}
function fmtSpeed(b) {
  if (b >= 1048576) return (b / 1048576).toFixed(1) + " MB/s";
  return Math.round(b / 1024) + " KB/s";
}
function ago(ts) {
  const s = Math.round((Date.now() - ts) / 1000);
  if (s < 60) return s + "s ago";
  if (s < 3600) return Math.round(s / 60) + "m ago";
  if (s < 86400) return Math.round(s / 3600) + "h ago";
  return Math.round(s / 86400) + "d ago";
}

async function load() {
  S = await getAll();
  if (!S.hosts.find((h) => h.id === S.selId)) {
    S.selId = S.activeId || (S.hosts[0] && S.hosts[0].id) || null;
  }
  render();
}

function render() {
  const sel = $("phone");
  sel.innerHTML = "";
  S.hosts.forEach((h) => {
    const o = document.createElement("option");
    o.value = h.id;
    o.textContent = (h.label || h.host) + (h.id === S.activeId ? "  (connected)" : "");
    if (h.id === S.selId) o.selected = true;
    sel.appendChild(o);
  });
  const h = cur();
  const connected = !!h && S.activeId === h.id;
  $("toggle").textContent = connected ? "Disconnect" : "Connect";
  $("toggle").disabled = !h;
  $("rotate").disabled = !h || rotating;
  $("state").textContent = !h ? "Add a phone under “Manage phones”"
    : connected ? `Browser traffic goes through ${h.host}:${h.proxyPort}` : "Not connected";
  $("dot").className = "dot" + (connected ? " on" : "");
  $("did").textContent = h && h.deviceId ? "Device ID: " + h.deviceId : "";
  if (h && h.deviceId && !h.password && !rotating) setMsg("Password missing on this browser. Paste the pairing code again under “Pair with a code”.");

  const g = S.geo;
  $("geo").textContent = g
    ? `Location: ${g.city || "?"}, ${g.cc || ""} · ${g.tz} · matching ${S.match ? "on" : "off"}`
    : "Location: —";

  document.querySelectorAll("[data-cfg]").forEach((el) => { el.checked = !!S.cfg[el.dataset.cfg]; });
  $("syncerr").textContent = S.syncError ? "Sync problem: " + S.syncError : "";

  const hist = $("hist");
  hist.innerHTML = "";
  if (!S.history.length) hist.textContent = "No changes recorded yet.";
  S.history.slice(0, 10).forEach((e) => {
    const d = document.createElement("div");
    d.className = "hist";
    d.textContent = `${ago(e.ts)} · ${e.ip}${e.city || e.cc ? ` · ${e.city || ""} ${e.cc || ""}` : ""}` +
      `${e.repeat ? " · seen before" : ""} · ${e.label}`;
    hist.appendChild(d);
  });
}

function showStatus(s) {
  $("ip").textContent = s.public_ip || "—";
  $("down").textContent = fmtSpeed(s.speed.down_bps);
  $("up").textContent = fmtSpeed(s.speed.up_bps);
  $("devs").textContent = `${(s.clients || []).length} / ${s.active_connections}`;
  $("data").textContent = `${fmtBytes(s.total.rx_bytes)} / ${fmtBytes(s.total.tx_bytes)}`;
}
function showOffline() {
  ["ip", "down", "up", "devs", "data"].forEach((id) => ($(id).textContent = "—"));
}

async function poll() {
  const h = cur();
  if (!h || rotating) return;
  try {
    const st = await api(h, "/status");
    if (h.deviceId && st.device_id && st.device_id !== h.deviceId) {
      showOffline();
      setMsg(`Warning: ${h.host} now belongs to another phone (${st.device_id}). Pair again.`);
      return;
    }
    showStatus(st);
    // popup noticed a new IP: let the background record it and update matching right away
    if (S.activeId === h.id && st.public_ip && !st.rotating && S.lastIp[h.id] !== st.public_ip && Date.now() - lastKick > 5000) {
      lastKick = Date.now();
      chrome.runtime.sendMessage({ type: "watchNow" });
    }
    if ($("msg").textContent.startsWith("Phone unreachable")) setMsg("");
  } catch (e) {
    showOffline();
    setMsg("Phone unreachable. Is Tailscale on and the app running?");
  }
}

$("phone").onchange = async (e) => {
  S.selId = e.target.value;
  await chrome.storage.local.set({ selId: S.selId });
  render();
  showOffline();
  poll();
};

$("toggle").onclick = async () => {
  const h = cur();
  if (!h) return;
  const connected = S.activeId === h.id;
  const res = await chrome.runtime.sendMessage({ type: connected ? "disconnect" : "connect", id: h.id });
  if (!res.ok) setMsg("Error: " + res.error);
  await load();
};

$("rotate").onclick = async () => {
  const h = cur();
  if (!h) return;
  rotating = true;
  render();
  await chrome.storage.local.set({ rotatingUntil: Date.now() + 100000 });
  setMsg("Rotating… this can take up to 60 seconds");
  try {
    const r = await api(h, "/rotate", 90000);
    if (r.ok) setMsg(`New IP: ${r.new_ip}  (old ${r.old_ip}, ${(r.duration_ms / 1000).toFixed(1)}s via ${r.method})`);
    else setMsg("Rotate failed: " + r.error);
  } catch (e) {
    setMsg("Connection dropped, waiting for the phone…");
    const end = Date.now() + 70000;
    let got = null;
    while (Date.now() < end) {
      await sleep(3000);
      try {
        const s = await api(h, "/status", 4000);
        if (s.public_ip && !s.rotating) { got = s; break; }
      } catch (_) {}
    }
    setMsg(got ? `New IP: ${got.public_ip}` : "Phone did not come back. Check Tailscale and the app.");
  } finally {
    rotating = false;
    await chrome.storage.local.set({ rotatingUntil: 0 });
    await chrome.runtime.sendMessage({ type: "watchNow" });
    await load();
    poll();
  }
};

// ---------- settings ----------
document.querySelectorAll("[data-cfg]").forEach((el) => {
  el.onchange = async () => {
    const key = el.dataset.cfg;
    const cfg = { ...S.cfg, [key]: el.checked };
    await persist({ cfg });
    await chrome.runtime.sendMessage({ type: "applyNow" });
    if (key === "syncOn" || key === "syncPass") await chrome.runtime.sendMessage({ type: "syncNow" });
    await load();
  };
});

// ---------- pairing ----------
$("pairBtn").onclick = async () => {
  try {
    setMsg("Looking for the phone…");
    const r = await pairFromCode($("pairCode").value, $("pairLabel").value.trim());
    $("pairCode").value = "";
    $("pairLabel").value = "";
    setMsg(r.verified ? `Paired with ${r.id}` : `Saved ${r.id}, but the phone did not answer yet. Check Tailscale and that the app is running.`);
    await load();
    poll();
  } catch (e) {
    setMsg("Pairing failed: " + e.message);
  }
};

$("scanBtn").onclick = () => chrome.tabs.create({ url: chrome.runtime.getURL("scan.html") });

$("showQr").onclick = () => {
  const h = cur();
  const box = $("qrBox");
  if (!h) return setMsg("Select a phone first");
  if (box.innerHTML) { box.innerHTML = ""; return; }
  const qr = qrcode(0, "M");
  qr.addData(encodeCode(h));
  qr.make();
  box.innerHTML = qr.createImgTag(4, 8);
  const img = box.querySelector("img");
  if (img) { img.style.width = "100%"; img.style.background = "#fff"; img.style.borderRadius = "8px"; }
  setMsg("This QR contains the phone's login. Show it only to your own other browser, then press Show QR again to hide it.");
};

// ---------- phones ----------
function readForm() {
  return {
    label: $("f_label").value.trim(),
    host: $("f_host").value.trim(),
    proxyPort: Number($("f_pport").value) || 8080,
    controlPort: Number($("f_cport").value) || 8081,
    username: $("f_user").value.trim(),
    password: $("f_pass").value
  };
}
function fillForm(h) {
  $("f_label").value = h ? h.label || "" : "";
  $("f_host").value = h ? h.host : "";
  $("f_pport").value = h ? h.proxyPort : 8080;
  $("f_cport").value = h ? h.controlPort : 8081;
  $("f_user").value = h ? h.username || "" : "";
  $("f_pass").value = h ? h.password || "" : "";
}

$("save").onclick = async () => {
  const f = readForm();
  if (!f.host) return setMsg("Enter the phone host / IP");
  let hosts;
  if (editingId) {
    hosts = S.hosts.map((h) => (h.id === editingId ? { ...h, ...f } : h));
    S.selId = editingId;
  } else {
    const h = { id: uid(), ...f };
    hosts = [...S.hosts, h];
    S.selId = h.id;
  }
  editingId = null;
  await persist({ hosts });
  await chrome.storage.local.set({ selId: S.selId });
  fillForm(null);
  setMsg("Saved");
  await load();
  poll();
};

$("edit").onclick = () => {
  const h = cur();
  if (!h) return;
  editingId = h.id;
  fillForm(h);
  setMsg(`Editing “${h.label || h.host}”. Change fields and press Save.`);
};

$("del").onclick = async () => {
  const h = cur();
  if (!h) return;
  if (S.activeId === h.id) await chrome.runtime.sendMessage({ type: "disconnect" });
  const hosts = S.hosts.filter((x) => x.id !== h.id);
  await persist({ hosts });
  await chrome.storage.local.set({ selId: hosts[0] ? hosts[0].id : null });
  await load();
  showOffline();
};

// ---------- export / import ----------
$("exp").onclick = () => {
  $("io").value = JSON.stringify({ v: 2, hosts: S.hosts, cfg: S.cfg }, null, 1);
  $("io").select();
};
$("imp").onclick = async () => {
  try {
    const j = JSON.parse($("io").value);
    if (!j || !Array.isArray(j.hosts)) throw new Error("no hosts array");
    const hosts = j.hosts.filter((h) => h && h.host).map((h) => ({
      id: h.id || uid(), label: h.label || "", host: String(h.host),
      proxyPort: Number(h.proxyPort) || 8080, controlPort: Number(h.controlPort) || 8081,
      username: h.username || "", password: h.password || ""
    }));
    const cfg = j.cfg ? { ...S.cfg, ...j.cfg, syncOn: S.cfg.syncOn, syncPass: S.cfg.syncPass } : S.cfg;
    await persist({ hosts, cfg });
    setMsg(`Imported ${hosts.length} phone(s)`);
    await load();
  } catch (e) {
    setMsg("Import failed: " + e.message);
  }
};

// refresh when background / sync changes data
chrome.storage.onChanged.addListener((_c, area) => {
  if (area === "local" || area === "sync") load();
});

load().then(poll);
setInterval(poll, 2000);

// Runs in the page (MAIN world). Best effort: makes timezone, language and geolocation
// follow the phone's current IP. Inactive until background.js says "match" is on.
(() => {
  if (window.__psx) return;
  Object.defineProperty(window, "__psx", { value: 1, enumerable: false });
  let M = null;
  addEventListener("message", (e) => {
    const d = e.data;
    if (e.source === window && d && d.__ps === 1) M = d.match;
  });

  // ---- timezone ----
  const DTF = Intl.DateTimeFormat;
  function PDTF(l, o) {
    const opts = M && M.tz && !(o && o.timeZone) ? Object.assign({}, o, { timeZone: M.tz }) : o;
    return new DTF(l, opts);
  }
  PDTF.prototype = DTF.prototype;
  PDTF.supportedLocalesOf = DTF.supportedLocalesOf.bind(DTF);
  Object.defineProperty(PDTF, "name", { value: "DateTimeFormat" });
  Intl.DateTimeFormat = PDTF;

  const DP = Date.prototype;
  const oGTO = DP.getTimezoneOffset;

  function off(d) {
    const t = Math.floor(d.getTime() / 1000) * 1000;
    const p = {};
    new DTF("en-US", {
      timeZone: M.tz, hourCycle: "h23", year: "numeric", month: "numeric", day: "numeric",
      hour: "numeric", minute: "numeric", second: "numeric"
    }).formatToParts(t).forEach((x) => (p[x.type] = x.value));
    return Math.round((t - Date.UTC(+p.year, +p.month - 1, +p.day, +p.hour % 24, +p.minute, +p.second)) / 60000);
  }
  DP.getTimezoneOffset = function () {
    if (!M || !M.tz || isNaN(this)) return oGTO.call(this);
    try { return off(this); } catch (e) { return oGTO.call(this); }
  };

  ["toLocaleString", "toLocaleDateString", "toLocaleTimeString"].forEach((k) => {
    const o = DP[k];
    DP[k] = function (l, opt) {
      if (M && M.tz && !(opt && opt.timeZone)) opt = Object.assign({}, opt, { timeZone: M.tz });
      return o.call(this, l, opt);
    };
  });

  function tzName(d) {
    try {
      const p = new DTF("en-US", { timeZone: M.tz, timeZoneName: "long" }).formatToParts(d).find((x) => x.type === "timeZoneName");
      return p ? p.value : M.tz;
    } catch (e) { return M.tz; }
  }
  function gmt(d) {
    const o = -off(d), a = Math.abs(o);
    return "GMT" + (o < 0 ? "-" : "+") + String(Math.floor(a / 60)).padStart(2, "0") + String(a % 60).padStart(2, "0");
  }
  function build(d, kind) {
    const p = {};
    new DTF("en-US", {
      timeZone: M.tz, weekday: "short", month: "short", day: "2-digit", year: "numeric",
      hourCycle: "h23", hour: "2-digit", minute: "2-digit", second: "2-digit"
    }).formatToParts(d).forEach((x) => (p[x.type] = x.value));
    const date = `${p.weekday} ${p.month} ${p.day} ${p.year}`;
    const time = `${p.hour}:${p.minute}:${p.second} ${gmt(d)} (${tzName(d)})`;
    return kind === "d" ? date : kind === "t" ? time : `${date} ${time}`;
  }
  [["toString", ""], ["toDateString", "d"], ["toTimeString", "t"]].forEach(([k, kind]) => {
    const o = DP[k];
    DP[k] = function () {
      if (!M || !M.tz || isNaN(this)) return o.call(this);
      try { return build(this, kind) || o.call(this); } catch (e) { return o.call(this); }
    };
  });

  // ---- language ----
  const NP = Object.getPrototypeOf(navigator);
  const dl = Object.getOwnPropertyDescriptor(NP, "language");
  const dls = Object.getOwnPropertyDescriptor(NP, "languages");
  let ck = "", ca = null;
  if (dl) Object.defineProperty(NP, "language", {
    configurable: true, enumerable: true,
    get() { return M && M.langs ? M.langs[0] : dl.get.call(this); }
  });
  if (dls) Object.defineProperty(NP, "languages", {
    configurable: true, enumerable: true,
    get() {
      if (M && M.langs) {
        const k = M.langs.join(",");
        if (k !== ck) { ck = k; ca = Object.freeze(M.langs.slice()); }
        return ca;
      }
      return dls.get.call(this);
    }
  });

  // ---- geolocation ----
  const GP = window.Geolocation && Geolocation.prototype;
  if (GP) {
    const oGet = GP.getCurrentPosition, oWatch = GP.watchPosition, oClear = GP.clearWatch;
    const on = () => M && typeof M.lat === "number" && typeof M.lon === "number";
    const pos = () => ({
      coords: {
        latitude: M.lat, longitude: M.lon, accuracy: 25 + Math.round(Math.random() * 40),
        altitude: null, altitudeAccuracy: null, heading: null, speed: null
      },
      timestamp: Date.now()
    });
    const ws = {};
    let wid = 1000;
    GP.getCurrentPosition = function (ok, err, opt) {
      if (!on()) return oGet.call(this, ok, err, opt);
      setTimeout(() => { try { ok(pos()); } catch (e) {} }, 50);
    };
    GP.watchPosition = function (ok, err, opt) {
      if (!on()) return oWatch.call(this, ok, err, opt);
      const id = ++wid;
      ws[id] = 1;
      setTimeout(() => { try { ok(pos()); } catch (e) {} }, 50);
      return id;
    };
    GP.clearWatch = function (id) {
      if (ws[id]) { delete ws[id]; return; }
      return oClear.call(this, id);
    };
  }
})();

// Isolated-world bridge: hands the current "match" settings to spoof.js (MAIN world).
(function () {
  const send = (m) => window.postMessage({ __ps: 1, match: m }, "*");
  chrome.storage.local.get({ match: null }).then((r) => send(r.match)).catch(() => {});
  chrome.storage.onChanged.addListener((c, area) => {
    if (area === "local" && c.match) send(c.match.newValue || null);
  });
})();

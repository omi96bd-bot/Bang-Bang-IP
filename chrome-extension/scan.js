const $ = (id) => document.getElementById(id);
const v = $("v"), c = $("c"), ctx = c.getContext("2d", { willReadFrequently: true });
let stream = null, running = false, handled = false;

const msg = (t) => { $("msg").textContent = t; };

function stop() {
  running = false;
  if (stream) stream.getTracks().forEach((t) => t.stop());
  stream = null;
}

async function handle(text) {
  if (handled) return;
  handled = true;
  stop();
  msg("Found a code. Looking for the phone…");
  try {
    const r = await pairFromCode(text, $("label").value.trim());
    msg(r.verified ? `Paired with ${r.id}. You can close this tab.` : `Saved ${r.id}, but the phone did not answer yet. Check Tailscale and that the app is running.`);
  } catch (e) {
    handled = false;
    msg("Pairing failed: " + e.message);
  }
}

function tick() {
  if (!running) return;
  if (v.readyState === v.HAVE_ENOUGH_DATA && v.videoWidth) {
    c.width = v.videoWidth;
    c.height = v.videoHeight;
    ctx.drawImage(v, 0, 0);
    const d = ctx.getImageData(0, 0, c.width, c.height);
    const r = jsQR(d.data, d.width, d.height);
    if (r && r.data) {
      if (r.data.startsWith("BB1.")) return handle(r.data);
      msg("That QR is not from Bang Bang IP.");
    }
  }
  requestAnimationFrame(tick);
}

async function start() {
  handled = false;
  stop();
  try {
    stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" } });
    v.srcObject = stream;
    await v.play();
    running = true;
    msg("Point the camera at the QR code…");
    tick();
  } catch (e) {
    msg("Camera not available (" + e.message + "). Choose a screenshot of the QR instead.");
  }
}

$("again").onclick = start;
$("f").onchange = (e) => {
  const file = e.target.files[0];
  if (!file) return;
  const img = new Image();
  img.onload = () => {
    c.width = img.naturalWidth;
    c.height = img.naturalHeight;
    ctx.drawImage(img, 0, 0);
    const d = ctx.getImageData(0, 0, c.width, c.height);
    const r = jsQR(d.data, d.width, d.height);
    if (r && r.data && r.data.startsWith("BB1.")) handle(r.data);
    else msg("No Bang Bang IP QR found in that image.");
  };
  img.src = URL.createObjectURL(file);
};

start();
window.addEventListener("pagehide", stop);

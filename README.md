# Bang Bang IP – Mobile Proxy, Traffic Monitor & IP Rotator

Turn an Android phone's mobile data into an HTTP/HTTPS proxy, watch live traffic per client device, and rotate the mobile IP from the app or remotely from Chrome.

```
.github/workflows/build-apk.yml   -> builds the APK on every push
android-app/                      -> Kotlin + Jetpack Compose app
chrome-extension/                 -> Manifest V3 companion extension
```

[English](#english) · [বাংলা](#বাংলা)

---

## English

### 1. Push to GitHub
Create an **empty** repository on GitHub (no README), then run in this folder:

```bash
git init
git add .
git commit -m "Initial commit"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

### 2. Download the APK from GitHub Actions
1. Open your repo on GitHub → **Actions** tab.
2. Open the latest **Build APK** run (green tick). You can also press **Run workflow** to build manually.
3. Scroll to **Artifacts** → download **mobile-proxy-apk** (a zip).
4. Unzip it and copy `app-debug.apk` to the phone. Allow *Install unknown apps* and install.

### 3. Tailscale connection
1. Install **Tailscale** on the phone and on your computer; log in with the **same account**.
2. Note the phone's Tailscale IP (`100.x.x.x`) – it is also shown in the app's top card.
3. In the app set port (default `8080`), a **username and password**, then switch **Proxy server** on.
4. Test from the computer: `curl -x http://USER:PASS@100.x.x.x:8080 https://api.ipify.org`

### 3b. Pair the phone with the extension (Device ID)
Every phone gets a unique **Device ID** (like `BB-7K4M-9QX2`) and a secret key the first time the app opens. The app shows a **pairing code** that holds the ID, key, Tailscale/LAN address and ports.
1. Phone: open Bang Bang IP → **Copy code** (or **Share**).
2. Browser: extension → **Pair with a code** → paste → **Pair phone**.
3. The extension checks the phone's ID, saves it and fills in the address and login for you.
   **Faster with QR:** in the app tap **Show QR**; in the extension press **Scan QR** (opens a camera tab) and point the webcam at the phone. No webcam? Take a screenshot or photo of the QR and choose it on the same page. In the extension, **Show QR** displays the selected phone's QR so you can move it to another browser.
4. **New secret key** in the app cuts off every browser that was paired before; pair again afterwards.
The proxy and control API now always require a login: by default the Device ID is the username and the secret key is the password.

### 4. Shizuku setup (recommended, no root)
1. Install **Shizuku** (Play Store or https://shizuku.rikka.app).
2. Enable *Developer options → Wireless debugging* (phone must be on Wi-Fi once), then in Shizuku choose **Start via Wireless debugging** and pair.
3. Open Bang Bang IP → tap **Shizuku** → approve the permission dialog. Status shows *Shizuku: ready*.
4. Shizuku must be started again after every phone reboot.

### 5. Accessibility fallback
1. Bang Bang IP → **Accessibility** → *Installed apps* → **Bang Bang IP Rotator** → turn on.
2. Make sure the **Airplane mode** tile is on the first page of Quick Settings.
3. The phone must be **unlocked** while rotating this way.
4. Root (`su`) is used automatically only if Shizuku and Accessibility are unavailable.

### 6. Chrome extension
1. Open `chrome://extensions` → enable **Developer mode**.
2. **Load unpacked** → select the `chrome-extension` folder. If you cloned the repo with `git clone`, that folder already exists, so no unzipping is needed.
3. Click the extension → **Manage phones** → enter label, phone Tailscale IP, proxy port `8080`, control port `8081`, username/password → **Save**.
4. Press **Connect**. The popup shows phone IP, live speed, devices and data used. **Rotate IP** shows the new IP.
5. **v2 sync features:** when the phone's IP changes the extension records it in **IP history**, notifies you, re-applies the proxy if needed, and makes browser timezone, language and location match the new IP. Phones and settings sync across your browsers through your Chrome account (passwords only if you enable it). Details: `chrome-extension/README.md`.

### 7. Control API (port 8081)
```bash
curl -u USER:PASS http://100.x.x.x:8081/status
curl -u USER:PASS http://100.x.x.x:8081/rotate
```
`/status` → public IP, active connections, speed, total RX/TX, client list. `/rotate` → old IP, new IP, duration.

### Notes and security
- Always set a username/password. The servers listen on `0.0.0.0`; without auth anyone on the same network can use your phone.
- Use Tailscale and do not port-forward these ports to the internet.
- Disable battery optimisation for the app (Settings → Apps → Bang Bang IP → Battery → Unrestricted).
- Rotation toggles Airplane mode; whether you get a new IP depends on your carrier. Existing proxy connections drop during rotation.
- Outbound traffic is bound to the cellular network when available, even if Wi-Fi is on.
- On Android 14+ the service runs as a *special use* foreground service, so it is not cut off by the 6-hour data-sync limit.

---

## বাংলা

### ১. GitHub-এ পুশ করা
GitHub-এ একটি **খালি** repository বানান (README যোগ করবেন না)। তারপর এই ফোল্ডারে টার্মিনাল খুলে চালান:

```bash
git init
git add .
git commit -m "Initial commit"
git branch -M main
git remote add origin https://github.com/<আপনার-ইউজারনেম>/<repo-নাম>.git
git push -u origin main
```

### ২. GitHub Actions থেকে APK ডাউনলোড
১. GitHub-এ আপনার repo খুলে **Actions** ট্যাবে যান।
২. সর্বশেষ **Build APK** রানটি খুলুন (সবুজ টিক থাকতে হবে)। চাইলে **Run workflow** চেপে নিজে থেকেও বিল্ড করতে পারেন।
৩. নিচে **Artifacts** অংশ থেকে **mobile-proxy-apk** ডাউনলোড করুন (zip ফাইল)।
৪. zip খুলে `app-debug.apk` ফোনে কপি করুন, *Install unknown apps* অনুমতি দিয়ে ইনস্টল করুন।

### ৩. Tailscale সংযোগ
১. ফোন ও কম্পিউটার — দুটোতেই **Tailscale** ইনস্টল করুন এবং **একই অ্যাকাউন্টে** লগইন করুন।
২. ফোনের Tailscale IP (`100.x.x.x`) টুকে রাখুন; অ্যাপের উপরের কার্ডেও এটি দেখা যায়।
৩. অ্যাপে পোর্ট (ডিফল্ট `8080`), **username ও password** দিন, তারপর **Proxy server** চালু করুন।
৪. কম্পিউটার থেকে টেস্ট: `curl -x http://USER:PASS@100.x.x.x:8080 https://api.ipify.org`

### ৩খ. ফোন ও extension pair করা (Device ID)
অ্যাপ প্রথমবার খুললে প্রতিটি ফোন একটি আলাদা **Device ID** (যেমন `BB-7K4M-9QX2`) ও একটি secret key পায়। অ্যাপ একটি **pairing code** দেখায়, যাতে ID, key, Tailscale/LAN ঠিকানা ও পোর্ট থাকে।
১. ফোনে Bang Bang IP খুলে **Copy code** (বা **Share**) চাপুন।
২. ব্রাউজারে extension → **Pair with a code** → পেস্ট করুন → **Pair phone**।
৩. Extension ফোনের ID মিলিয়ে দেখে, ঠিকানা ও লগইন নিজেই বসিয়ে দেয়।
   **QR দিয়ে আরও দ্রুত:** অ্যাপে **Show QR** চাপুন; extension-এ **Scan QR** চাপুন (ক্যামেরার একটি ট্যাব খুলবে) এবং ওয়েবক্যাম ফোনের দিকে ধরুন। ওয়েবক্যাম না থাকলে QR-এর স্ক্রিনশট বা ছবি একই পেজে বেছে নিন। Extension-এর **Show QR** দিয়ে নির্বাচিত ফোনের QR দেখিয়ে অন্য ব্রাউজারে সরানো যায়।
৪. অ্যাপে **New secret key** চাপলে আগে pair করা সব ব্রাউজার কেটে যায়; তখন আবার pair করতে হবে।
এখন proxy ও control API-তে সবসময় লগইন লাগে: ডিফল্টে Device ID হলো username আর secret key হলো password।

### ৪. Shizuku সেটআপ (সুপারিশকৃত, root লাগে না)
১. **Shizuku** ইনস্টল করুন (Play Store বা https://shizuku.rikka.app)।
২. *Developer options → Wireless debugging* চালু করুন (একবার Wi-Fi লাগবে), তারপর Shizuku-তে **Start via Wireless debugging** দিয়ে pairing করুন।
৩. Bang Bang IP খুলে **Shizuku** বাটন চাপুন → permission দিন। স্ট্যাটাসে *Shizuku: ready* দেখাবে।
৪. ফোন রিস্টার্ট দিলে Shizuku আবার চালু করতে হবে।

### ৫. Accessibility ফলব্যাক
১. Bang Bang IP → **Accessibility** চাপুন → *Installed apps* → **Bang Bang IP Rotator** → চালু করুন।
২. Quick Settings-এর প্রথম পাতায় **Airplane mode** টাইল রাখুন।
৩. এই পদ্ধতিতে IP বদলানোর সময় ফোন **আনলক** থাকতে হবে।
৪. Shizuku ও Accessibility না থাকলে তবেই root (`su`) ব্যবহার হবে।

### ৬. Chrome Extension লোড করা
১. Chrome-এ `chrome://extensions` খুলুন → **Developer mode** চালু করুন।
২. **Load unpacked** চাপুন → `chrome-extension` ফোল্ডারটি বেছে নিন। `git clone` করে থাকলে ফোল্ডারটি আগে থেকেই আছে, আনজিপ লাগে না।
৩. Extension-এ ক্লিক করে **Manage phones** খুলুন → লেবেল, ফোনের Tailscale IP, proxy port `8080`, control port `8081`, username/password দিয়ে **Save** করুন।
৪. **Connect** চাপুন। পপআপে ফোনের IP, লাইভ স্পিড, ডিভাইস সংখ্যা ও ডেটা ব্যবহার দেখা যাবে। **Rotate IP** চাপলে নতুন IP দেখাবে।
৫. **v2 sync ফিচার:** ফোনের IP বদলালে extension সেটি **IP history**-তে রাখে, notification দেয়, দরকার হলে proxy আবার বসায় এবং ব্রাউজারের timezone, ভাষা ও লোকেশন নতুন IP-র সাথে মিলিয়ে দেয়। ফোনের তালিকা ও সেটিং আপনার Chrome অ্যাকাউন্টের মাধ্যমে সব ব্রাউজারে sync হয় (পাসওয়ার্ড চালু না করলে sync হয় না)। বিস্তারিত: `chrome-extension/README.md`।

### ৭. Control API (পোর্ট 8081)
```bash
curl -u USER:PASS http://100.x.x.x:8081/status
curl -u USER:PASS http://100.x.x.x:8081/rotate
```

### সতর্কতা
- অবশ্যই username/password দিন। সার্ভার `0.0.0.0`-তে চলে, auth না থাকলে একই নেটওয়ার্কের যে কেউ আপনার ফোন প্রক্সি হিসেবে ব্যবহার করতে পারবে।
- শুধু Tailscale দিয়ে ব্যবহার করুন; এই পোর্টগুলো ইন্টারনেটে খুলে দেবেন না।
- অ্যাপের ব্যাটারি অপ্টিমাইজেশন বন্ধ করুন (Settings → Apps → Bang Bang IP → Battery → Unrestricted)।
- IP বদলানো মানে Airplane mode অন-অফ করা; নতুন IP পাবেন কি না তা ক্যারিয়ারের উপর নির্ভর করে। রোটেশনের সময় চলমান কানেকশন কেটে যায়।

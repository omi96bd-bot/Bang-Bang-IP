# Bang Bang IP – Chrome extension v2 (Manifest V3)

Everything from v1 (multiple phones, connect/disconnect, auto proxy login, live status, Rotate IP) plus:

| Feature | What it does |
|---------|--------------|
| IP change watcher | Checks the phone every 30 s (and right after Rotate). Records every new IP in **IP history**, flags IPs you got before, shows a notification. |
| Auto-reconnect | If Chrome's proxy setting disappears or changes, it is re-applied. Phone offline / back-online notifications. |
| Timezone, language, location match | Looks up the new IP (ipwho.is, fallback ipapi.co) and makes `Date`/`Intl` timezone, `navigator.language(s)`, `Accept-Language` and `navigator.geolocation` follow it. |
| WebRTC leak block | While connected, WebRTC cannot use your real IP. |
| Sync across browsers | Phones and settings sync through your Chrome account (`chrome.storage.sync`). Passwords are **not** synced unless you turn that on. Export/Import JSON for Brave/Edge or signed-out browsers. |

## Pairing with a Device ID
Each phone app has a unique Device ID and secret key. In the app tap **Copy code**, then in this extension open **Pair with a code**, paste, and press **Pair phone**. The extension verifies the ID, saves the address and login, and warns you if that address later belongs to a different phone. Synced browsers without password sync show a hint to paste the code again.

## QR pairing
- **Scan QR** opens a camera tab (jsQR, bundled). Point it at the QR the app shows with **Show QR**. A screenshot or photo of the QR also works.
- **Show QR** displays the selected phone's QR (it contains the login) so you can move the phone to another browser. Press it again to hide.

## Install
`chrome://extensions` → **Developer mode** → **Load unpacked** → select this folder (Chrome 111 or newer). If you had v1 loaded, press the reload icon on it.

## Notes
- Matching is best effort: it patches common timezone/language/geolocation APIs in the page. A page that reads them in the first few milliseconds, `new Date(y, m, d)` local-time maths and some fingerprinting scripts can still see your real values.
- The alarm runs every 30 s (Chrome's minimum), so a change made without the popup open is noticed within about 30 s.
- IP lookups send the phone's public IP to ipwho.is / ipapi.co.
- Sync needs Chrome signed in with sync on. `chrome.storage.sync` allows about 8 KB for phones, so keep the list reasonable.

## বাংলা
- **IP change ধরা:** প্রতি ৩০ সেকেন্ডে ফোন চেক করে। নতুন IP **IP history**-তে জমা হয়, আগে পাওয়া IP হলে চিহ্নিত হয়, আর notification আসে।
- **Auto-reconnect:** Chrome-এর proxy setting হারিয়ে গেলে নিজে থেকে আবার বসায়। ফোন অফলাইন/অনলাইন হলে notification দেয়।
- **Timezone, ভাষা, লোকেশন মেলানো:** নতুন IP থেকে দেশ/টাইমজোন বের করে ব্রাউজারের timezone, language ও geolocation সেই অনুযায়ী করে (সম্পূর্ণ নিখুঁত নয়, best effort)।
- **WebRTC leak বন্ধ:** কানেক্টেড থাকলে আসল IP ফাঁস হয় না।
- **Sync:** ফোনের তালিকা ও সেটিং Chrome অ্যাকাউন্টের মাধ্যমে সব ব্রাউজারে sync হয়। পাসওয়ার্ড ডিফল্টে sync হয় না। Brave/Edge-এর জন্য Export/Import আছে।
- ইনস্টল: `chrome://extensions` → Developer mode → Load unpacked → এই ফোল্ডার। আগের ভার্সন থাকলে reload দিন।

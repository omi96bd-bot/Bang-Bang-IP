# Bang Bang IP – Android app

Kotlin, Jetpack Compose, minSdk 26, targetSdk 34.

| File | Purpose |
|------|---------|
| `ProxyService.kt` | Foreground service, live notification, wake lock |
| `ProxyServer.kt` | HTTP + CONNECT proxy, Basic auth, per-client byte counting |
| `ControlServer.kt` | `GET /status`, `GET|POST /rotate` on port 8081 |
| `IpRotator.kt` | `IpRotator` interface: Shizuku, Accessibility, Root + `RotationManager` |
| `AirplaneAccessibilityService.kt` | Quick Settings airplane toggle fallback |
| `NetUtil.kt` | Cellular binding, public IP (ipify), speed/latency test |
| `Dashboard.kt` | Compose UI |

## Build locally
Requires JDK 17, Android SDK 34 and Gradle 8.9:

```bash
cd android-app
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```
Or push to GitHub and download the artifact from the Actions tab (see the root README).

## বাংলা
লোকালি বিল্ড করতে JDK 17, Android SDK 34 ও Gradle 8.9 লাগবে: `cd android-app && gradle assembleDebug`। অথবা GitHub-এ পুশ করে Actions থেকে APK নামান (মূল README দেখুন)।

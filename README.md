# Wonder Shield

Wonder Shield is a privacy-focused Android DNS filtering app by Wonder Studios.

## Android status

The current Android application uses Kotlin and Jetpack Compose. It includes a native DNS-only Android VPN service and an integrated WebView browser. The Android interface is being modernized with a translucent, glass-inspired design.

### Current features

- Manual start and pause controls for device-wide DNS protection.
- DNS-over-TLS to Cloudflare Family resolvers, with a secondary resolver.
- Local ad and tracker domain rules, with an in-app enable/disable switch.
- Personal blocklist with domain validation, add and remove controls.
- Integrated browser with Android Safe Browsing, third-party cookies disabled, mixed-content blocking, and local domain checks.
- On-device blocked-domain and event statistics.
- Optional floating quick-access menu.
- No advertising SDK and no browsing-history upload.

### Important technical limitations

- The VPN currently processes IPv4 UDP DNS packets only. IPv6 DNS, DNS-over-TCP and other DNS transports are not handled by this TUN implementation.
- The service has a last-resort UDP DNS fallback if encrypted DNS-over-TLS cannot connect. That fallback is not encrypted.
- DNS filtering cannot inspect HTTPS page contents, remove every advert, or reliably block ads served from the same domains as the content (including many video-platform ads).
- Apps using their own encrypted DNS, proxies, direct IP connections or alternate network routes may bypass device DNS filtering.
- Cloudflare Family DNS supplies upstream family filtering; local domain lists add device-side rules.
- Statistics are stored locally and count DNS filtering events/domains, not every visual advert or tracker element.
- Android permits only one active VPN service at a time. The user must approve the system VPN permission.

## Build Android APK

Requirements:

- JDK 17
- Android SDK 35
- Gradle 8.7 or compatible Gradle distribution for Android Gradle Plugin 8.6.1

Build:

```bash
gradle :app:assembleDebug --no-daemon
```

Output:

```
app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow builds one installable debug APK named `WonderShield.apk`. Version tags beginning with `v` publish that APK as a GitHub Release asset. A production distribution should use a privately managed release-signing key.

## Install

1. Download `WonderShield.apk` from a successful GitHub Actions run or GitHub Release.
2. Install the APK on Android 8.0 (API 26) or newer.
3. Open Wonder Shield and tap **Enable protection**.
4. Approve Android's VPN permission prompt.

## Tauri 2 and Linux

The current Android VPN engine is platform-native Kotlin. A Tauri 2 shared interface and Linux edition are not yet integrated in this repository. Any migration must retain and test the Android VPN service through a native bridge; replacing the service with a web-only implementation would break device-wide DNS filtering.

## Privacy

DNS queries are sent to Cloudflare Family DNS. Wonder Shield does not upload browsing history. The optional browser uses Android WebView and Android Safe Browsing.

# Wonder Shield

Wonder Shield is a single-APK Android application by Wonder Studios for DNS-based adult-content filtering, with an integrated browser.

## Implemented foundation

- Android 8.0+ (API 26+) Kotlin application.
- One application package and one installable APK.
- DNS-only Android VPN that forwards IPv4 UDP DNS requests over DNS-over-TLS to Cloudflare Family DNS (1.1.1.3 / family.cloudflare-dns.com).
- Optional local domain suffix overrides in `app/src/main/assets/blocked-domains.txt`.
- Integrated WebView browser with Safe Browsing, third-party cookies disabled, mixed-content blocking, and Google SafeSearch query preference.
- No browsing-history upload or advertising SDK.
- GitHub Actions builds and uploads one `WonderShield.apk`.

## Important limitations

No app can guarantee every explicit page or item is blocked. This implementation filters IPv4 UDP DNS requests that use the Android system resolver. Apps or browsers using their own encrypted DNS, proxies, direct IP connections, DNS-over-HTTPS, or other network paths may bypass it. IPv6 DNS, DNS-over-TCP and browser-specific bypass behavior require additional testing. The built-in browser's local override list starts empty and relies on the filtered system resolver for upstream adult-domain classification. The app does not decrypt HTTPS traffic.

The VPN uses Android's standard user-approved VPN permission. Only one ordinary VPN can be active at a time.

## Build

Use JDK 17 and Android SDK 35, then run:

```bash
gradle :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions uploads exactly one installable debug-signed APK as `WonderShield.apk`. It is a test build; a production release should use a privately managed release signing key.

## Install

Download `WonderShield.apk` from the latest successful GitHub Actions run or GitHub Release, install it, open Wonder Shield, and approve Android's VPN connection prompt.

## Privacy

DNS queries are sent over TLS to Cloudflare Family DNS to provide upstream filtering. The app itself does not upload browsing history. Review the resolver provider's privacy terms before use.

## Build notes

The initial CI run identified two Kotlin compilation errors; both have been corrected in the current source. CI is being rerun against the corrected commit.

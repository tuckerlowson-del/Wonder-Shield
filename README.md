# Wonder Shield

Wonder Shield is a single-APK Android application by Wonder Studios for DNS-based adult-content filtering, with an integrated browser.

## Current implementation

- Android 8.0+ (API 26+) Kotlin application.
- One installable APK.
- DNS-only Android VPN; ordinary app traffic is not routed through a VPN server.
- IPv4 UDP DNS queries are sent over DNS-over-TLS to Cloudflare Family DNS.
- Secondary Cloudflare Family resolver retry if the primary resolver fails.
- A DNS SERVFAIL response is returned if both upstream resolvers are unavailable, rather than silently dropping the lookup.
- Optional local domain suffix overrides in `app/src/main/assets/blocked-domains.txt`.
- Integrated WebView browser with Android Safe Browsing, third-party cookies disabled, mixed-content blocking, SafeSearch query preference, and local domain checks for navigation and subresources.
- No browsing-history upload or advertising SDK.
- GitHub Actions builds and uploads one `WonderShield.apk`.

## Important limitations

This is DNS-based filtering, not a full traffic-inspection VPN. It does not decrypt HTTPS traffic and cannot guarantee that every explicit page or item is blocked. Apps or browsers using their own encrypted DNS, proxies, direct IP connections, or other network paths may bypass device DNS filtering. The current TUN handler supports IPv4 UDP DNS only; IPv6 DNS and DNS-over-TCP are not implemented. The local browser domain override list is optional and starts empty; upstream domain classification is provided by Cloudflare Family DNS. SafeSearch is requested for Google searches but cannot force every search provider or app to use a safe mode.

The VPN does not increase internet bandwidth. It only handles DNS lookups; real download and streaming speed remain limited by the phone, Wi-Fi, ISP, and destination server. It does not provide a 5–9 Gbps VPN tunnel.

Only one ordinary Android VPN can be active at a time. Android requires the user to approve the VPN connection.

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

DNS queries are sent over TLS to Cloudflare Family DNS for upstream filtering. The app itself does not upload browsing history. Review Cloudflare's resolver privacy terms before use.

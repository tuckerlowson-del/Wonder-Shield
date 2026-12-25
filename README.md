# Wonder Shield

Wonder Shield is a single-APK Android application by Wonder Studios for DNS-based adult-content and ad-domain filtering, with an integrated browser.

## Android 1.1.0

- Updated dark navy and metallic blue shield app icon.
- Android VPN settings shortcut with guidance for Always-on VPN and Android's "Block connections without VPN" lockdown option where supported.
- Encrypted DNS-over-TLS remains enabled for both Cloudflare Family resolvers.
- DNS now fails closed with SERVFAIL if both encrypted resolvers are unavailable; it no longer downgrades DNS queries to plaintext UDP.
- Validates upstream DNS transaction IDs and response flags before returning answers.
- Personal block-list domain validation now handles IDN names safely and rejects malformed hostnames.
- Personal block-list entries can be removed through the policy API.
- Local statistics count actual local block-list hits; upstream NXDOMAIN answers are no longer incorrectly reported as confirmed adult-content blocks.

## Current implementation

- Android 8.0+ (API 26+) Kotlin application.
- One installable APK.
- DNS-only Android VPN; ordinary app traffic is not routed through a VPN server.
- IPv4 UDP DNS queries are sent over DNS-over-TLS to Cloudflare Family DNS.
- Secondary Cloudflare Family resolver retry if the primary resolver fails.
- A DNS SERVFAIL response is returned if both upstream resolvers are unavailable.
- Optional local domain suffix overrides in `app/src/main/assets/blocked-domains.txt`.
- Integrated WebView browser with Android Safe Browsing, third-party cookies disabled, mixed-content blocking, SafeSearch query preference, and local domain checks for navigation and subresources.
- No browsing-history upload or advertising SDK.
- GitHub Actions builds and uploads one `WonderShield.apk`.

## Stronger Android protection

For stronger system-level enforcement, open Android **Settings → Network & internet → VPN → Wonder Shield** (the exact labels vary by device), then enable **Always-on VPN** and, if offered, **Block connections without VPN**. Android owns these controls. They are visible and reversible in Android Settings.

Wonder Shield does not hide itself, prevent its owner from uninstalling it, or interfere with Android recovery and system settings. Standard Android apps cannot guarantee uninstall-proof operation. Device-owner management is intended for properly provisioned managed devices and is not silently enabled by this app.

## Important limitations

This is DNS-based filtering, not a full traffic-inspection VPN. It does not decrypt HTTPS traffic and cannot guarantee that every explicit page or item is blocked. Apps or browsers using their own encrypted DNS, proxies, direct IP connections, or other network paths may bypass device DNS filtering. The current TUN handler supports IPv4 UDP DNS only; IPv6 DNS and DNS-over-TCP are not implemented. The local browser domain override list is optional and starts empty; upstream domain classification is provided by Cloudflare Family DNS. SafeSearch is requested for Google searches but cannot force every search provider or app to use a safe mode.

The VPN does not increase internet bandwidth. It only handles DNS lookups; real download and streaming speed remain limited by the phone, Wi-Fi, ISP, and destination server. It does not provide a 5–9 Gbps VPN tunnel.

Only one ordinary Android VPN can be active at a time. Android requires the user to approve the VPN connection. Always-on and lockdown availability depends on the Android version and device manufacturer.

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

DNS queries are sent over TLS to Cloudflare Family DNS for upstream filtering. If both TLS resolvers fail, DNS requests receive SERVFAIL rather than being sent unencrypted. The app itself does not upload browsing history. Review Cloudflare's resolver privacy terms before use.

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

## Build and install

Use JDK 17 and Android SDK 35, then run:

```bash
gradle :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. The debug build has the `.debug` application ID suffix and remains separate from the production app. The main-branch / pull-request workflow uploads it as `WonderShield-debug-APK`; it never publishes Releases and receives no production signing secrets.

Install a debug APK from a successful Actions run for testing. Install the production APK from the GitHub Releases page, open Wonder Shield, and approve Android's VPN connection prompt.

## Production signing and releases

The release build is produced unsigned and then signed in a separate protected job. Debug continues to use Android's debug signer and its separate application ID. The production `applicationId` remains `com.wonderstudios.wondershield`.

Before enabling releases, an owner must:

1. Protect `main` with required review and disallow direct/unreviewed pushes; require the relevant CI checks.
2. Create the GitHub Actions environment `android-production`, restrict deployment branches to `main`, and require an independent reviewer for deployments. Keep secrets environment-scoped.
3. Add these four secrets to the `android-production` environment (no key material in the repository):
   - `WS_RELEASE_KEYSTORE_BASE64` — base64 of the owner-controlled keystore file.
   - `WS_RELEASE_STORE_PASSWORD`
   - `WS_RELEASE_KEY_ALIAS` — the keystore must contain exactly this one private-key entry.
   - `WS_RELEASE_KEY_PASSWORD`
4. Add the public environment variable `CERT_SHA256` to `android-production`: the pinned SHA-256 fingerprint of the production signing certificate as 64 hexadecimal characters (colons are also accepted). This is public configuration, not a secret; the workflow fails closed if it is absent or does not match both the keystore and final APK signer.
5. Back up the original keystore and its passwords/alias securely in owner-controlled, separate locations. The signing key is irreplaceable: losing it can prevent updates to existing installations. Never create, rotate, or replace it casually.
6. Confirm the keystore is the same signing identity used by any existing production distribution before the first release. This repository does not establish which key, if any, has signed prior distributed production builds. Android will not accept an update signed by a different key (except under eligible Play App Signing arrangements).

The production workflow is manual-dispatch only, refuses anything other than a `workflow_dispatch` on `main`, pins third-party actions to commit SHAs, and uses a protected environment. A first job checks all published releases and builds an unsigned APK without production credentials. A separate fresh protected-environment runner downloads only that APK, does not check out or execute repository code, then aligns, signs, and verifies it. The workflow requires versioned assets named exactly `WonderShield-v<integer-versionCode>.apk` and matching `v<integer-versionCode>` tags, and rejects a versionCode that is not strictly greater than every existing release. It verifies the package ID, checked versionCode, signature validity, and pinned `CERT_SHA256`; immediately before publishing it fails closed if the version tag already exists or the tag lookup cannot be trusted. Only the verified APK is published as a GitHub Release. No tag or pull-request code path receives production signing secrets.

The release workflow uses the repository's current literal `versionCode`; increment it in `app/build.gradle.kts` for each production release. A release is not production-verified until the protected workflow actually succeeds.

## Privacy

DNS queries are sent over TLS to Cloudflare Family DNS for upstream filtering. The app itself does not upload browsing history. Review Cloudflare's resolver privacy terms before use.

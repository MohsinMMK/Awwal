# Awwal 1.1.6 Release Readiness

Version source of truth: `versionName = 1.1.6`, `versionCode = 32`.

## Included

- Material 3 Expressive kit on the live Awwal surfaces: segmented Home filters, tooltips on compact icon actions, status/count badges, and expressive loading states.
- Hermes 0.20 single-container pin: one supervised Hermes process owns messaging and native RPC on loopback `:9119`.
- Current official library pins: Compose BOM `2026.08.00`, Material 3 `1.5.0-alpha26`, Material 3 Adaptive `1.3.0`, Ktor `3.5.2`, Helmet `8.3.0`, Express Rate Limit `8.6.2`, and node-postgres `8.23.0`.

## Compatibility

- Phone contract is unchanged: Android still talks only to the authenticated Gateway API.
- Existing paired phones keep their scoped device credentials. A Cloud outage still cannot enter the already-paired phone → Gateway → Hermes path.
- Bundled VPS installs from this tag use one Hermes data directory in one live container. Do not remount that directory into a second container.

## Release gates

- Run Gateway and Cloud `npm test`, plus Android `testDebug`, `lintDebug`, `assembleDebug`, and `assembleRelease`.
- Confirm Home filters remain visible on the empty inbox and dispatch All/Pinned/Archived.
- Tag `v1.1.6` from `main` only after those checks pass so `android-release.yml` can publish `Awwal.apk`.

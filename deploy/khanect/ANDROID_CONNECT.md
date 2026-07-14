# Connect Awwal Android To Khanect

Current gateway:

```text
https://awwal.khanect.com
```

The Android app package is:

```text
com.universal.messenger
```

## VPS

```bash
DEPLOY_HOST=codex@khanect-vps ./scripts/bootstrap-khanect-vps.sh <full-git-sha>
```

Gateway and reverse-proxy status:

```bash
ssh khanect-vps 'sudo khanect status'
```

Caddy is the production reverse proxy and owns ports 80/443. The gateway and Hermes run in the canonical `awwal` Compose project; Nginx remains masked.

Gateway secrets:

```bash
ssh khanect-vps \
  'sudo grep -E "^(GATEWAY_API_KEY|HERMES_BRIDGE_KEY|HERMES_UPSTREAM_URL|HERMES_UPSTREAM_KEY)=" /etc/khanect/awwal.env'
```

## Verify Gateway

```bash
curl -s https://awwal.khanect.com/
curl -s https://awwal.khanect.com/healthz
curl -s https://awwal.khanect.com/readyz
curl -s -H "Authorization: Bearer YOUR_GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```

## Get the production APK

Preferred: download `Awwal.apk` from the repository **GitHub Releases** page (published by `v*` tags via `.github/workflows/android-release.yml`). See [`docs/android-apk-release-flow.md`](../../docs/android-apk-release-flow.md).

Local debug build (development only):

```bash
cd android-client-shell
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
```

Local release build (requires `keystore.properties`):

```bash
cd android-client-shell
./gradlew assembleRelease \
  -Pawwal.gateway.url=https://awwal.khanect.com \
  -Pawwal.requireReleaseSigning=true
```

## Install

```bash
adb uninstall com.universal.messenger || true
# Production release from GitHub, or local outputs:
# adb install path/to/Awwal.apk
adb install android-client-shell/build/outputs/apk/release/AwwalAndroidClient-release.apk
adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
```

## Phone Setup

1. Open `https://awwal.khanect.com/setup`.
2. Enter `GATEWAY_API_KEY`.
3. Generate a 15-minute setup QR/link.
4. In the Android app, scan or paste the setup link.
5. Tap Connect/Add Hermes when prompted; the app calls `/api/setup/connect-hermes` through the gateway.
6. Open Hermes chat and send `hi`.

Manual fallback:

1. Settings -> Server address: `https://awwal.khanect.com`
2. Settings -> Access key: `GATEWAY_API_KEY`
3. Save.
4. Reopen setup from the dock `+` or Agents screen and connect Hermes through the guided flow.
5. Open Hermes chat and send `hi`.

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

Caddy is the production reverse proxy and owns ports 80/443. The Gateway and one supervised
Hermes container run in the canonical `awwal` Compose project; Nginx remains masked. Hermes owns
both its messaging gateway and headless session/command RPC backend, so no two containers
share its data directory. A pinned Alpine `netns` container owns the stable loopback namespace;
Gateway and Hermes share it, while RPC listens only on `127.0.0.1:9119` with no host or public
port. The phone reaches it only through Gateway-owned contracts.

Confirm root-only secret permissions without printing their contents:

```bash
ssh khanect-vps 'sudo stat -c "%a %U:%G %n" /etc/khanect/awwal.env'
```

## Verify Gateway

```bash
curl -s https://awwal.khanect.com/
curl -s https://awwal.khanect.com/healthz
curl -s https://awwal.khanect.com/readyz
ssh khanect-vps 'sudo khanect doctor'
```

The doctor check must include an authenticated Hermes RPC session probe. For bundled installs,
also confirm that `/etc/khanect/hermes-rpc.env` is root-owned mode `0600` without printing its
contents. Gateway's `HERMES_RPC_TOKEN` and Hermes' supervised backend
`HERMES_DASHBOARD_SESSION_TOKEN` must be the same 256-bit value.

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
  -Pawwal.cloud.url=https://cloud.awwal.khanect.com \
  -Pawwal.cloud.googleWebClientId="$AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID" \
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

## Phone Setup (Awwal 1.1+)

1. Sign in with Google or request an email magic link.
2. Existing owner: tap **Connect**. New owner: tap **Add VPS**, enter the domain and choose bundled or existing Hermes.
3. Run the one checksum-verified installation command with `sudo` on the VPS.
4. Keep Awwal open while it watches enrollment, DNS, TLS, Gateway and Hermes readiness.
5. Awwal exchanges a 60-second signed grant directly with the Gateway and stores a per-phone token in Android Keystore.
6. Open Hermes chat and send `hi`.

No Gateway or Hermes secret is copied, and normal setup uses no QR. Cloud is not in the chat or SSE path after pairing.

## Local Recovery

Use this only if account pairing is unavailable:

```bash
ssh khanect-vps 'sudo khanect pair awwal --local "Mohsin phone"'
```

Open or paste the returned five-minute link/code under **Advanced / local recovery**. For diagnostics:

```bash
ssh khanect-vps 'sudo khanect status && sudo khanect doctor'
```

Manual URL/operator-key entry remains temporarily available for 1.0.25 compatibility and is not the normal setup path.

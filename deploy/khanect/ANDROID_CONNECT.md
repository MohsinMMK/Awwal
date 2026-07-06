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
SKIP_DNS=1 DEPLOY_HOST=root@194.164.149.3 ./scripts/bootstrap-khanect-vps.sh
```

Gateway service:

```bash
ssh -i ~/.ssh/codex-hostinger-admin root@194.164.149.3 \
  'systemctl status awwal-gateway --no-pager; systemctl status nginx --no-pager'
```

Gateway secrets:

```bash
ssh -i ~/.ssh/codex-hostinger-admin root@194.164.149.3 \
  'sudo grep -E "^(GATEWAY_API_KEY|HERMES_BRIDGE_KEY|HERMES_UPSTREAM_URL|HERMES_UPSTREAM_KEY)=" /etc/awwal/gateway.env'
```

## Verify Gateway

```bash
curl -s https://awwal.khanect.com/
curl -s -H "Authorization: Bearer YOUR_GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```

## Build Android APK

```bash
cd android-client-shell
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
```

APK:

```text
android-client-shell/build/outputs/apk/debug/AwwalAndroidClient-debug.apk
```

## Install

```bash
adb uninstall com.universal.messenger || true
adb install android-client-shell/build/outputs/apk/debug/AwwalAndroidClient-debug.apk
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

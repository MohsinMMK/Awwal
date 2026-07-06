# Android APK Release Flow

Awwal builds one Android app package:

```text
com.universal.messenger
```

There are no Android product flavors. The same app is used for local, Khanect, and any other gateway by changing the gateway URL/key through setup or Settings.

## GitHub Workflow

Workflow file:

```text
.github/workflows/android-release.yml
```

Triggers:

- Manual `workflow_dispatch`
- `v*` tag push

Inputs:

| Input | Default | Purpose |
| --- | --- | --- |
| `gateway_url` | `https://awwal.khanect.com` | Default gateway URL baked into `BuildConfig` |
| `include_api_key` | `false` | Bake `AWWAL_GATEWAY_API_KEY` into trusted APKs only |
| `publish_release` | `false` | Publish a GitHub Release instead of artifact-only output |

## Output

Each run builds:

```bash
cd android-client-shell
./gradlew testDebug --no-daemon
./gradlew assembleDebug --no-daemon -Pawwal.gateway.url=<gateway_url>
```

Uploaded files:

```text
AwwalAndroidClient-<version>-<ref>-debug.apk
AwwalAndroidClient-debug.apk
*.sha256
INSTALL.md
```

## Operator Install

1. Download `AwwalAndroidClient-debug.apk` from the workflow artifact or GitHub Release.
2. Install it on Android.
3. Open Awwal.
4. Use setup QR/link or Settings to save gateway URL and `GATEWAY_API_KEY`.
5. Add Hermes.
6. Send `hi` in Hermes chat.

## Local Build

```bash
cd android-client-shell
./gradlew assembleDebug
adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
```

For Khanect default URL:

```bash
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
```

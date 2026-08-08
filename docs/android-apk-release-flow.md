# Android APK Release Flow

Awwal ships one production Android package:

```text
com.universal.messenger
```

There are no Android product flavors. The same app is used for local, Khanect, and any other gateway by changing the gateway URL/key through setup or Settings.

GitHub distribution follows the official **tag → GitHub Release → binary assets** model:

- [About releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
- [Managing releases](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository)
- [Building Java with Gradle](https://docs.github.com/en/actions/use-cases-and-examples/building-and-testing/building-and-testing-java-with-gradle)
- [Using secrets](https://docs.github.com/en/actions/security-guides/using-secrets-in-github-actions)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)

Ordinary pushes to `main` run CI only (`.github/workflows/ci.yml`). They do **not** publish a GitHub Release. Production APKs publish when you push a `v*` version tag.

The release workflow also requires the `AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID` Actions
secret. It passes the fixed production Cloud origin and OAuth audience as Gradle
properties; no Gateway, Hermes, or device secret is embedded in the APK.

All publication passes through the `android-production-release` environment; configure its
required reviewers before publishing. Manual publication is additionally accepted only from the
current `main` commit when `workflow_dispatch` uses `publish_release=true`.

## Operator release (automated)

1. Bump **both** fields in `android-client-shell/build.gradle.kts` (source of truth). Also update the verified version line in `agents.md` and the version bullet in `android-client-shell/README.md` in the **same commit**:

```kotlin
versionCode = N          // integer, always increase
versionName = "X.Y.Z"    // must match the git tag without the leading v
```

2. Commit and push to `main`:

```bash
git add android-client-shell/build.gradle.kts agents.md android-client-shell/README.md
git commit -m "chore(android): bump version to X.Y.Z"
git push origin main
```

3. Tag the release commit with `v` + `versionName` and push the tag:

```bash
git tag vX.Y.Z
git push origin vX.Y.Z
```

4. GitHub Actions workflow `Android release` runs automatically and:

- runs unit tests
- builds a **signed release** APK (`assembleRelease`, minify + shrink)
- defaults gateway URL to `https://awwal.khanect.com`
- never bakes `GATEWAY_API_KEY` into the published APK
- publishes a GitHub Release with assets

Tag must match `versionName` (for example tag `vX.Y.Z` requires `versionName = "X.Y.Z"`). Read the live version only from Gradle / `agents.md`, never from this example.

## GitHub Workflow

Workflow file:

```text
.github/workflows/android-release.yml
```

Triggers:

- `v*` tag push (always publishes a GitHub Release)
- Manual `workflow_dispatch` (optional rebuild; set `publish_release=true` to publish)

Inputs (manual only):

| Input | Default | Purpose |
| --- | --- | --- |
| `gateway_url` | `https://awwal.khanect.com` | Default gateway URL baked into `BuildConfig` |
| `publish_release` | `false` | Publish a GitHub Release for the current commit |

## Required signing secrets

Configure once under **Settings → Secrets and variables → Actions**:

| Secret | Purpose |
| --- | --- |
| `AWWAL_RELEASE_KEYSTORE_BASE64` | Base64 of the production `.jks` / `.keystore` file |
| `AWWAL_RELEASE_KEYSTORE_PASSWORD` | Keystore store password |
| `AWWAL_RELEASE_KEY_ALIAS` | Key alias |
| `AWWAL_RELEASE_KEY_PASSWORD` | Key password |

Encode the keystore (macOS):

```bash
base64 -i awwal-release.jks | pbcopy
```

Linux:

```bash
base64 -w 0 awwal-release.jks
```

Local release signing continues to use `android-client-shell/keystore.properties` (gitignored) when present:

```properties
storeFile=awwal-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

CI builds pass `-Pawwal.requireReleaseSigning=true` so missing secrets fail the job instead of falling back to debug signing.

## Output

Each production run builds:

```bash
cd android-client-shell
./gradlew testDebug --no-daemon
./gradlew assembleRelease --no-daemon \
  -Pawwal.gateway.url=https://awwal.khanect.com \
  -Pawwal.requireReleaseSigning=true
```

The GitHub Release exposes exactly one downloadable asset:

```text
Awwal.apk
```

## Operator install

1. Open the repository **Releases** page and download `Awwal.apk`.
2. Install on Android.
3. Sign in, connect the claimed VPS and verify that a scoped device token replaces any stored legacy operator key. Use QR/manual setup only under Advanced local recovery.
4. Add Hermes and send `hi`.

If a previous install was **debug-signed**, uninstall it first before installing the production-signed APK (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).

## Local builds

Debug (development):

```bash
cd android-client-shell
./gradlew assembleDebug
adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
```

Production release (local, requires keystore):

```bash
cd android-client-shell
./gradlew assembleRelease \
  -Pawwal.gateway.url=https://awwal.khanect.com \
  -Pawwal.requireReleaseSigning=true
adb install -r build/outputs/apk/release/AwwalAndroidClient-release.apk
```

## Notes

- Production APKs never bake the gateway API key.
- Release builds disable mock stream fallback by default.
- Do not publish new `*-staging` tags as the Latest production channel.
- Back up the release keystore offline; losing it blocks update installs over the same package identity.

# Android APK release flow

Awwal uses a free-first GitHub Actions workflow to build a staging debug APK for Android devices. Do not publish a Release unless an operator explicitly chooses to do so.

## Workflow

File: `.github/workflows/android-release.yml`

Triggers:

- Manual `workflow_dispatch` run from GitHub Actions.
- `v*` tag push for versioned staging releases.

Manual inputs:

| Input | Default | Purpose |
| --- | --- | --- |
| `gateway_url` | `https://awwal.khanect.com` | Baked default gateway URL. User can still override in Settings. |
| `include_api_key` | `false` | If true, uses `AWWAL_GATEWAY_API_KEY` secret and bakes it into `BuildConfig`. Prefer false for shared APKs. |
| `publish_release` | `false` | If true, creates a prerelease with APK assets. Otherwise artifact only. |

## Outputs

Each run uploads one artifact containing:

- `AwwalAndroidClient-<version>-<ref>-staging-debug.apk`
- matching `.sha256` checksum
- `INSTALL.md` with install/setup steps

Tag/manual publish attaches same files to GitHub Release and marks it as prerelease.

## Operator flow

1. Run **Android release** workflow manually.
2. Keep `include_api_key=false` unless APK is only for a trusted operator/device.
3. Download workflow artifact.
4. Verify checksum:

   ```bash
   shasum -a 256 -c AwwalAndroidClient-*.apk.sha256
   ```

5. Install APK.
6. Use setup QR/link or Settings to enter `GATEWAY_API_KEY`.
7. Add/refresh Hermes from Agents and send `hi`.

## Publishing rule

Artifact-only is default. Publish Release only when requested by operator.

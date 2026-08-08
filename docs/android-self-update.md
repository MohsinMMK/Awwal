# Awwal self-hosted Android updates

Awwal 1.1.3 (`versionCode 29`) contains the updater bootstrap. The signed in-app stable channel
is not currently live: its public release repository, Pages feed, DNS and HTTPS activation remain
deployment gates. Until those gates are complete, install production `Awwal.apk` releases
manually. Once activated, stable releases are discovered, downloaded, verified and handed to
Android from inside Awwal; application source stays private.

## Trust model

- Feed: `https://updates.awwal.khanect.com/v1/android/stable.json`
- Public binaries: `MohsinMMK/awwal-releases` GitHub Release assets
- Public release assets: GitHub release immutability enabled
- Feed signature: ECDSA P-256 key `awwal-update-2026-01`
- APK identity: `com.universal.messenger`
- APK certificate SHA-256: `acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c`

The app verifies the signed envelope before parsing its payload. It then checks rollout policy,
downloads only the allowlisted release URL, and verifies size, SHA-256, package, increasing
version and production certificate before creating a `PackageInstaller` session. Neither a
customer Gateway nor Hermes can select an update source.

The feed reader rejects redirects and stops after 128 KiB, even for chunked responses. APK
hashing, package inspection and installer-session file copying run off the UI thread, and one
verification/download/install coordinator prevents duplicate sessions after taps or process
restoration.

The update-signing private key is separate from the APK signing key. It exists in the private
repository secret `AWWAL_UPDATE_SIGNING_PRIVATE_KEY_PEM` and must also have an operator-held
offline backup. Never commit either private key.

## User experience

- A background check runs at most once every 24 hours; Settings can force a check.
- Normal releases show Update now and Later.
- A signed minimum-version rule becomes blocking only at its signed `requiredAfter` time.
- A required update lets the current Hermes run finish but blocks new sends, commands and retries.
- The first update opens Android's per-app “Allow from this source” setting.
- Android 12 and later may install after the user's one update tap. Every version still supports
  Android's `STATUS_PENDING_USER_ACTION` confirmation fallback.
- A download that finishes in the background or during a run waits until Awwal is foregrounded
  and the run is terminal.

Chats, Room data, encrypted Gateway/Cloud credentials and persisted composer drafts remain in
place because the production signing identity and package name do not change.

## Stable promotion

The normal `android-release.yml` workflow still creates the private, production-signed source
release. It does not automatically distribute that build to phones.

Run **Promote Android in-app update** from `main` only after the source release and phone smoke
test pass. Required inputs are:

- an existing non-draft, non-prerelease `vX.Y.Z` source tag
- rollout percentage (`10` initially, then `100` after observation)
- minimum supported versionCode (`1` for an optional release)
- RFC3339 `requiredAfter` whenever raising the minimum
- one release-note item per line

The workflow requires:

- `AWWAL_UPDATE_SIGNING_PRIVATE_KEY_PEM`
- `AWWAL_RELEASES_TOKEN`: a fine-grained token with Contents read/write on only
  `MohsinMMK/awwal-releases`
- the `android-stable-promotion` environment

Promotion re-verifies the private source APK, publishes or reuses its public immutable release,
reuses the same rollout salt when expanding a release, signs the exact payload bytes, advances
the Pages feed and verifies the public result. A rollback is always a new APK with a higher
versionCode; never point updated devices at a downgrade.

## One-time external setup

1. Create the fine-grained public-repository token and add it to the private Awwal repository.
2. Verify `khanect.com` in the MohsinMMK GitHub account using GitHub's TXT record.
3. Add Hostinger DNS CNAME `updates` → `MohsinMMK.github.io`. The Pages custom domain is already
   reserved; wait for GitHub's certificate, then enforce HTTPS.
4. Complete full-distribution identity verification and register `com.universal.messenger` plus
   the production certificate in Android Developer Console before broad sideload distribution.
5. Store an encrypted offline backup of the update-signing key separately from GitHub.
6. Add Uptime Kuma checks for `/health.json`, the signed stable feed and the advertised APK.

## Acceptance sequence

1. Install production-signed 1.1.2 and create a chat, draft and paired Gateway credential.
2. Install production-signed 1.1.3 manually with `adb install -r` and verify all state remains.
3. On a dedicated test device/feed, update from 1.1.3 to a signed current candidate entirely inside
   Awwal.
4. Repeat installation behavior on API 26, 30, 31, 35 and 37; always verify the confirmation
   fallback as well as the seamless path.

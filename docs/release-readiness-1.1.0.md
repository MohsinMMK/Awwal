# Awwal 1.1.0 Release Readiness

Version source of truth: `versionName = 1.1.0`, `versionCode = 26`.

## Included

- Account-first Android onboarding with Google Credential Manager and ten-minute email magic links.
- Add VPS flow for bundled or existing Hermes, live installation stages and one-command copy.
- Separate Android Keystore aliases for Cloud sessions, legacy operator credentials and Gateway device tokens.
- Stable Gateway identity and transactional Room re-keying so credential migration preserves chats.
- Automatic authenticated migration from a stored 1.0.25 operator key to a scoped device token.
- Device list/revocation and an explicit reconnect state for expired or revoked phone credentials.
- Cloud-independent five-minute local recovery code flow under Advanced setup.
- Gateway Ed25519 identity, signed-grant exchange, replay protection, scoped device auth and hash-only persistence.
- Isolated Cloud control plane, Postgres store, invite mode, installer, operational CLI, signing and provenance workflow.

## Compatibility

- Awwal 1.0.25 continues to authenticate while `AWWAL_ENABLE_LEGACY_PHONE_AUTH=true`.
- Android 1.1.0 verifies its new device credential before replacing the locally stored operator credential.
- Keep legacy phone authentication for 90 days and at least two stable Android releases.
- Operator authentication and `sudo awwal pair --local` remain recovery paths after phone legacy auth is disabled.

## Release gates

- Publish Gateway and Cloud GHCR packages publicly and confirm Cosign/SBOM/provenance verification.
- Configure `cloud.awwal.khanect.com`, Google OAuth clients, release certificate asset links, SMTP, SPF, DKIM and DMARC.
- Keep the repaired, restore-drilled VPS backup job green and copy the Cloud backup encryption key off-host before adding the Cloud stack.
- Run installer matrix tests on Ubuntu 22.04, Ubuntu 24.04 and Debian 12 for managed/external proxy and bundled/existing Hermes modes.
- Validate one-command first phone, second phone, revocation, local recovery, Cloud outage chat, update, rollback, backup and reboot.
- Run the full Android release suite and physical-device macrobenchmarks before tagging `v1.1.0`.

This snapshot records source readiness. It is not permission to publish or retire the 1.0.25 compatibility path before every gate passes.

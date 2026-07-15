# Awwal Cloud Control Plane

Awwal Cloud handles account identity, VPS enrollment, short-lived pairing approvals and
minimal Gateway readiness. It does not proxy or store chats, prompts, attachments, Hermes
keys, Gateway operator keys or device tokens.

## Local run

```bash
npm ci
npm test
npm start
```

The default local URL is `http://localhost:3010`. Development uses an in-memory store and
ephemeral signing key unless configured otherwise. Production refuses incomplete database,
HTTPS, access-token and signing-key configuration.

## Production variables

| Variable | Purpose |
| --- | --- |
| `AWWAL_CLOUD_PUBLIC_URL` | Exact HTTPS issuer, normally `https://cloud.awwal.khanect.com` |
| `DATABASE_URL` | Dedicated Postgres database |
| `AWWAL_ACCESS_TOKEN_SECRET` | 32+ byte access-token signing secret |
| `AWWAL_PAIRING_PRIVATE_KEY_PATH` | Ed25519 pairing-grant signing key |
| `AWWAL_PAIRING_PUBLIC_JWK_PATH` | Public JWK served through the JWKS endpoint |
| `AWWAL_PAIRING_PREVIOUS_JWKS_PATH` | Optional retained public keys during signing-key rotation |
| `AWWAL_PAIRING_KEY_ID` | Current signing-key identifier |
| `AWWAL_SIGNUP_MODE` | `invite` for beta or `open` after acceptance |
| `GOOGLE_ANDROID_CLIENT_ID` | Android OAuth client |
| `GOOGLE_WEB_CLIENT_ID` | Web/server OAuth client used as Android token audience |
| `GOOGLE_WEB_CLIENT_SECRET` | Web OAuth secret |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` | Replaceable SMTP adapter |
| `AWWAL_ANDROID_APP_CERT_SHA256` | Release signing fingerprint for verified magic-link app links |

## Trust boundaries

- Account access tokens expire after 15 minutes; refresh tokens rotate and expire after 30 days.
- Magic links are single-use and expire after ten minutes.
- Pairing requires a sign-in less than five minutes old.
- Pairing grants are Ed25519-signed, single-use, audience-bound and expire after 60 seconds.
- The Gateway creates the 256-bit device secret and returns it directly to the phone. Cloud never sees it.
- Heartbeats contain only Gateway version, readiness, last-seen time and a coarse error code.

## Published artifacts

CI publishes immutable, provenance-enabled Gateway and Cloud images, signs both images with
Cosign, signs `public/install.sh` and `public/awwal-cli`, and publishes SBOM attestations. The
Cloud build pins the exact Gateway digest into the installer. GHCR package visibility must be
set to public before a customer beta.

The customer installer supports Ubuntu 22.04/24.04 and Debian 12 on amd64. It never changes
SSH or firewall rules, preserves data under `/srv/awwal`, and provides resumable DNS/proxy setup.

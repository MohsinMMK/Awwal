# Awwal

Awwal is a mobile-first messaging app for AI agents you run on your own server. The Android app talks to a self-hosted **Gateway**, which connects to **Hermes** (and optionally **OpenClaw**) and streams replies, tool activity, and approvals back to the phone. **Awwal Cloud** only handles sign-in and pairing; it never sees chat traffic.

| Component | Path | Stack |
| --- | --- | --- |
| Android app | [`android-client-shell/`](android-client-shell/README.md) | Kotlin, Jetpack Compose, Material 3 Expressive, Room, Ktor SSE, WorkManager, Jetpack Glance |
| Gateway | [`gateway-orchestrator/`](gateway-orchestrator/README.md) | Node.js 26, Express 5, resumable SSE, Hermes JSON-RPC bridge, Standard Webhooks, OpenAPI 3.2 |
| Cloud control plane | [`cloud-control-plane/`](cloud-control-plane/README.md) | Node.js 26, Express 5, Google sign-in, signed pairing grants |
| Deployment | [`deploy/`](deploy/khanect/ANDROID_CONNECT.md), [`scripts/`](scripts/) | Docker, Caddy, systemd examples |

## Quick start

```bash
# Gateway
cd gateway-orchestrator && npm ci && npm test && npm start

# Cloud control plane
cd cloud-control-plane && npm ci && npm test

# Android (JDK 17+, Android SDK 37)
cd android-client-shell && ./gradlew testDebugUnitTest lintDebug assembleDebug
```

`./test.sh` runs a local smoke check against a running Gateway.

## Documentation

- [`agents.md`](agents.md) — project manual: product identity, versioning, architecture, invariants, release flow.
- [`docs/features/README.md`](docs/features/README.md) — index of the 1.2.0 features (resumable streaming, rate-limit handling, webhooks, plugins, voice, notifications, shortcuts, widget, Markdown, edit/regenerate, search, system status, and more), with one document per feature.
- [`docs/OFFICIAL_DOCUMENTATION.md`](docs/OFFICIAL_DOCUMENTATION.md) — pinned dependency versions and their official references.
- [`docs/material3-expressive-ui-guide.md`](docs/material3-expressive-ui-guide.md) — how the Android app applies Material 3 Expressive (navigation, headers, lists/Settings, FAB, sheets, insets, accessibility) and the latest UI audit.
- [`PRODUCT.md`](PRODUCT.md) and [`design-qa.md`](design-qa.md) — product principles and UI QA checklist.
- [`docs/`](docs/) — release flow, self-update, Hermes integration and attachment contract, gateway streaming/webhook/plugin guides, readiness, and dated release snapshots.

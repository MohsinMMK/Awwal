# Awwal 1.2.0 Release Readiness

Version source of truth: `versionName = 1.2.0`, `versionCode = 34`. Not published: this snapshot records the source
build target. Tagging `v1.2.0` is a separate operator decision.

Per-feature documentation: [`../features/README.md`](../features/README.md).

## Included

Android:

- **Connections**:
  - Resumable chat streaming (`Last-Event-ID`, no duplicate text, never a second prompt submission).
  - Send cooldown and background retry that follow `Retry-After` / `RateLimit`.
  - A connectivity banner on Home and Chat.
- **Chat and composer**:
  - Markdown rendering for agent replies.
  - In-conversation search.
  - Last-turn edit/regenerate through Hermes rewind.
  - A state-based composer with a Markdown formatting toolbar.
  - Keyboard/paste/drag rich content (gated off until agents accept image attachments).
- **Voice**: dictation through the device speech service; Read aloud and hands-free voice mode through text-to-speech.
- **System surfaces**:
  - `MessagingStyle` conversation notifications with direct reply and Mark as read.
  - Launcher, Direct Share and pinned conversation shortcuts.
  - The "Awwal chats" Jetpack Glance widget.
- **Manage**:
  - Inbox swipe actions with Undo.
  - Pull to refresh on Home and Agents.
  - Agent details sheet (default agent, local alias).
  - Appearance settings (theme mode, dynamic color).
  - Settings > Advanced > System status.

Gateway (versioned separately from Android):

- SSE `id:`/`retry:` with bounded memory replay, `204` + `Awwal-Resume-Status`, and idempotent `clientRequestId`.
- IETF draft-8 `RateLimit` fields and `Retry-After` on every 429/503.
- Outbound Standard Webhooks with SSRF-guarded egress, and a built-in plugin host (`secret-redaction`, `run-metrics`).
- `GET /api/system/status` and the OpenAPI 3.2.0 document at `GET /api/openapi.json`.
- `POST /api/agents/:agentId/sessions/:sessionId/rewind`, plus the `prefill` command result type for `/undo`.

New pins: Jetpack Glance `1.2.0` (`glance-appwidget`, `glance-material3`, `glance-appwidget-testing`) and
`androidx.work:work-testing` `2.12.0`. No new Gateway dependencies.

## Compatibility

- Room schema 10 → 11 (read state for unread badges). Existing conversations start as read.
- New Android permission: `RECORD_AUDIO`, requested only on mic tap. `android.hardware.microphone` is optional.
- New gateway environment variables are optional with safe defaults: `AWWAL_STREAM_*`, `AWWAL_GATEWAY_PLUGINS`
  (empty), and `AWWAL_WEBHOOK*` (`AWWAL_WEBHOOK_ALLOW_HTTP` is refused in production). The JSON store moves to
  version 7 (v6 loads with empty webhook tables). Postgres gains `migrations/004_webhooks.sql`.
- Older gateways keep working:
  - Streams without `id:` frames do not auto-reconnect.
  - Edit/regenerate is hidden without `runtimeCapabilities.rewind`.
  - System status shows "This Gateway doesn't report system status yet" on a `404`.
- Phone contract additions are listed in [`../../gateway-orchestrator/README.md`](../../gateway-orchestrator/README.md).
  `test/openapi.test.js` keeps that table and the OpenAPI document in sync.

## Verification in this change

Local only, against mocks. No VPS, production gateway or live Hermes was contacted.

- Android: `testDebugUnitTest` (JVM, Robolectric and screenshot tests) and `assembleDebug` pass.
- Gateway: `npm run lint` and `npm test` pass (Postgres round-trip tests are skipped without `TEST_GATEWAY_DATABASE_URL`).

## Release gates (not yet run)

- Gateway and Cloud `npm test`; Android `testDebug`, `lintDebug`, `assembleDebug`, `assembleRelease` and
  `connectedDebugAndroidTest`. This includes the compiled-only Room 10 → 11 instrumented migration test.
- The 1.2.0 device checks in [`../../android-client-shell/README.md`](../../android-client-shell/README.md#test) and the
  Required Smoke Checks in [`../../agents.md`](../../agents.md).
- The rewind checks against a staging Hermes in [`../native-hermes-integration.md`](../native-hermes-integration.md).
- Tag `v1.2.0` from `main` only after these pass, so `android-release.yml` can publish `Awwal.apk`.

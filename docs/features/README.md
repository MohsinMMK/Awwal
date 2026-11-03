# Feature index (Awwal 1.2.0)

This index lists the 23 features in Android **1.2.0** (`versionCode 34`) and the gateway changes that ship with it.
Each feature has its own document. The document covers what the feature does, how it works, the official references
it relied on, configuration, tests, manual verification, limitations and spec deviations. T3-F2 spans both
components, so it has two documents.

**Status key**

- **Implemented**: merged on this branch and covered by unit, Robolectric or gateway (`node:test`) tests against
  local mocks. Nothing here was verified against a real device, a production gateway or a live Hermes. Each
  document lists the manual steps for that.
- **Implemented (gated)**: the code ships, but a capability gate keeps it off until a dependency lands.

Platforms: **Android** is `android-client-shell/`. **Gateway** is `gateway-orchestrator/`.

Each document ends with a "Shared docs to update" list. For 1.2.0 those lists were folded into the root
`README.md`, `agents.md`, both component READMEs, `docs/OFFICIAL_DOCUMENTATION.md`,
`docs/native-hermes-integration.md`, `docs/hermes-attachment-upload-contract.md` and the gateway env examples.

## UI/UX

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T3-F1 | [Rich message rendering](t3-f1-markdown-rendering.md) | Agent replies render a CommonMark subset (headings, emphasis, lists, quotes, links, code) with selectable text and real links. | Implemented | Android | [CommonMark 0.31.2](https://spec.commonmark.org/0.31.2/), [`AnnotatedString.Builder`](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/AnnotatedString.Builder), [Compose text interactions](https://developer.android.com/develop/ui/compose/text/user-interactions) |
| T3-F3 | [In-conversation search](t3-f3-conversation-search.md) | Search inside the open chat with `AppBarWithSearch`, a match count, next/previous navigation and highlights. | Implemented | Android | [`AppBarWithSearch`](https://developer.android.com/reference/kotlin/androidx/compose/material3/AppBarWithSearch.composable), [Search bars](https://developer.android.com/develop/ui/compose/components/search-bar) |
| T5-F1 | [Inbox swipe actions](t5-f1-inbox-swipe-actions.md) | Swipe a Home row to pin/unpin or archive/unarchive. Undo is in a Snackbar, and every swipe has a matching accessibility custom action. | Implemented | Android | [Swipe to dismiss](https://developer.android.com/develop/ui/compose/touch-input/user-interactions/swipe-to-dismiss), [WCAG 2.2 SC 2.5.7](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html) |
| T5-F2 | [Pull to refresh](t5-f2-pull-to-refresh.md) | Home and Agents refresh with the Expressive pull-to-refresh `LoadingIndicator`, and also have a Refresh button. | Implemented | Android | [Pull to refresh](https://developer.android.com/develop/ui/compose/components/pull-to-refresh), [`PullToRefreshDefaults`](https://developer.android.com/reference/kotlin/androidx/compose/material3/pulltorefresh/PullToRefreshDefaults) |
| T5-F4 | [Appearance settings](t5-f4-appearance-settings.md) | Settings > Appearance has a System/Light/Dark theme choice and an optional Material You dynamic color (Android 12+). | Implemented | Android | [Dynamic colors](https://developer.android.com/develop/ui/views/theming/dynamic-colors), [Dark theme](https://developer.android.com/develop/ui/views/theming/darktheme), [`UiModeManager.setApplicationNightMode`](https://developer.android.com/reference/android/app/UiModeManager#setApplicationNightMode(int)) |

## Connections

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T1-F1 | [SSE stream resumption](t1-f1-sse-stream-resumption.md) | SSE frames carry `id:` and `retry:`. A reconnect with `Last-Event-ID` replays only the missed frames, and `clientRequestId` makes sends idempotent. | Implemented | Gateway | [WHATWG SSE](https://html.spec.whatwg.org/multipage/server-sent-events.html), [IETF Idempotency-Key draft](https://datatracker.ietf.org/doc/html/draft-ietf-httpapi-idempotency-key-header) |
| T1-F4 | [Rate-limit signaling](t1-f4-rate-limit-signaling.md) | Every 429/503 carries `Retry-After` and a JSON `code` + `retryAfterSeconds`. Limiters send IETF draft-8 `RateLimit` / `RateLimit-Policy`. | Implemented | Gateway | [IETF RateLimit fields](https://datatracker.ietf.org/doc/draft-ietf-httpapi-ratelimit-headers/), [RFC 9110 §10.2.3](https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3), [RFC 6585 §4](https://www.rfc-editor.org/rfc/rfc6585#section-4) |
| T6-F1 | [Resumable chat streaming](t6-f1-resumable-streaming.md) | The phone resumes a dropped answer from the last event id with no duplicate or lost text, and falls back to run/history reconciliation. | Implemented | Android | [WHATWG SSE](https://html.spec.whatwg.org/multipage/server-sent-events.html), [Ktor client SSE](https://ktor.io/docs/client-server-sent-events.html) |
| T6-F2 | [Rate-limit and backoff handling](t6-f2-rate-limit-backoff.md) | A send cooldown with a wavy progress indicator follows `Retry-After`. Background GETs retry when the wait is short, and the retry worker honors the server wait. | Implemented | Android | [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html), [Ktor request retry](https://ktor.io/docs/client-request-retry.html), [WorkManager define work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) |
| T6-F3 | [Connectivity awareness](t6-f3-connectivity-awareness.md) | A Home/Chat banner shows offline, no-internet, captive-portal, gateway-unreachable and needs-reconnect states. Recovery runs automatically when the network returns. | Implemented | Android | [Read network state](https://developer.android.com/develop/connectivity/network-ops/reading-network-state), [`ConnectivityManager.NetworkCallback`](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback) |

## Plugins & hooks

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T1-F2 | [Outbound webhooks](t1-f2-standard-webhooks.md) | Signed Standard Webhooks events (run, approval, device and agent status) go to owner-registered HTTPS endpoints, with retries, a delivery log and SSRF guards. | Implemented | Gateway | [Standard Webhooks spec](https://github.com/standard-webhooks/standard-webhooks/blob/main/spec/standard-webhooks.md), [OWASP SSRF cheat sheet](https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html) |
| T1-F3 | [Plugin host with lifecycle hooks](t1-f3-plugin-host.md) | Built-in plugins enabled by name (`secret-redaction`, `run-metrics`) hook into agent requests, stream frames and run completion. | Implemented | Gateway | [Fastify Hooks](https://fastify.dev/docs/latest/Reference/Hooks/) (design precedent), [`node:events`](https://nodejs.org/docs/latest-v26.x/api/events.html) |

## Voice

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T2-F1 | [Voice dictation](t2-f1-voice-dictation.md) | A composer mic toggle dictates through the device speech service, with an in-context `RECORD_AUDIO` request. | Implemented | Android | [`SpeechRecognizer`](https://developer.android.com/reference/android/speech/SpeechRecognizer), [Request permissions](https://developer.android.com/training/permissions/requesting) |
| T2-F2 | [Voice mode and Read aloud](t2-f2-voice-mode-read-aloud.md) | Read any agent reply aloud with text-to-speech. Hands-free voice mode can listen after replies and auto-send dictation. | Implemented | Android | [`TextToSpeech`](https://developer.android.com/reference/android/speech/tts/TextToSpeech), [Audio focus](https://developer.android.com/media/optimize/audio-focus) |

## Chat integrations (system surfaces)

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T4-F1 | [Conversation notifications](t4-f1-conversation-notifications.md) | `MessagingStyle` notifications for runs started on this device, with direct reply, Mark as read, approval alerts and real unread badges (Room 11). | Implemented | Android | [About conversations](https://developer.android.com/develop/ui/views/notifications/conversations), [Create a notification](https://developer.android.com/develop/ui/views/notifications/build-notification) |
| T4-F2 | [Conversation shortcuts](t4-f2-conversation-shortcuts.md) | Launcher shortcuts (static New chat plus recent conversations), Direct Share targets and pinned conversation shortcuts. | Implemented | Android | [Create shortcuts](https://developer.android.com/develop/ui/views/launch/shortcuts/creating-shortcuts), [Direct Share targets](https://developer.android.com/develop/ui/compose/sharing/direct-share-targets) |
| T4-F3 | [Home-screen widget](t4-f3-home-screen-widget.md) | The "Awwal chats" Jetpack Glance widget lists recent conversations and has a New chat button. | Implemented | Android | [Glance app widgets](https://developer.android.com/develop/ui/compose/glance/create-app-widget), [Glance release notes](https://developer.android.com/jetpack/androidx/releases/glance) |

## Rich input & editing

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T2-F3 | [Markdown composer toolbar](t2-f3-markdown-composer.md) | A state-based `TextField(state)` composer with an Expressive horizontal floating toolbar for bold, italic, code, lists and links. | Implemented | Android | [State-based text fields](https://developer.android.com/develop/ui/compose/text/user-input), [`HorizontalFloatingToolbar`](https://developer.android.com/reference/kotlin/androidx/compose/material3/HorizontalFloatingToolbar.composable) |
| T2-F4 | [Rich content in the composer](t2-f4-rich-content.md) | Keyboard images, clipboard paste and drag-and-drop become attachment chips through `Modifier.contentReceiver`. | Implemented (gated: off until agents accept image attachments) | Android | [`contentReceiver`](https://developer.android.com/reference/kotlin/androidx/compose/foundation/content/contentReceiver.modifier), [Receive rich content](https://developer.android.com/develop/ui/views/receive-rich-content) |
| T3-F2 | Edit / regenerate (Hermes rewind): [Android](t3-f2-edit-regenerate.md), [Gateway](t3-f2-edit-regenerate-rewind.md) | Edit the last user message or regenerate the last reply. The gateway removes the last exchange with Hermes `command.dispatch undo`, behind a precondition and an idempotency key. | Implemented | Android + Gateway | [Hermes slash commands](https://hermes-agent.nousresearch.com/docs/reference/slash-commands), [Hermes programmatic integration v2026.8.3](https://github.com/NousResearch/hermes-agent/blob/v2026.8.3/website/docs/developer-guide/programmatic-integration.md) |

## Agent management

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T5-F3 | [Agent details sheet](t5-f3-agent-details-sheet.md) | The Agents list opens a bottom sheet with status, capabilities, commands and health. The phone can set a default agent and a local alias, and operators can remove an agent. | Implemented | Android | [Bottom sheets](https://developer.android.com/develop/ui/compose/components/bottom-sheets), [DataStore](https://developer.android.com/topic/libraries/architecture/datastore) |

## Running the system

| ID | Feature | What it does | Status | Platform | Primary official references |
| --- | --- | --- | --- | --- | --- |
| T1-F5 | [System status and OpenAPI 3.2](t1-f5-system-status-openapi.md) | `GET /api/system/status` is a redacted read model of the gateway, store, bridges, agents, streams, webhooks, plugins and limits. `GET /api/openapi.json` serves an OpenAPI 3.2.0 document. | Implemented | Gateway | [OpenAPI 3.2.0](https://spec.openapis.org/oas/v3.2.0.html), [Express health checks](https://expressjs.com/en/advanced/healthcheck-graceful-shutdown.html) |
| T5-F5 | [System status screen](t5-f5-system-status-screen.md) | Settings > Advanced > System status renders `GET /api/system/status`, with pull to refresh. | Implemented | Android | [Pull to refresh](https://developer.android.com/develop/ui/compose/components/pull-to-refresh), [Type-safe navigation](https://developer.android.com/guide/navigation/design/type-safety) |

## Related contracts and guides

- [`../gateway-streaming-contract.md`](../gateway-streaming-contract.md): the SSE resume and idempotency contract (T1-F1 / T6-F1).
- [`../gateway-webhooks.md`](../gateway-webhooks.md): the webhook receiver and operator guide (T1-F2).
- [`../gateway-plugins.md`](../gateway-plugins.md): the plugin host contract (T1-F3).
- [`../native-hermes-integration.md`](../native-hermes-integration.md): Hermes rewind and the `prefill` command type (T3-F2).
- [`../OFFICIAL_DOCUMENTATION.md`](../OFFICIAL_DOCUMENTATION.md): every official reference, with what it governs.
- [`../history/release-readiness-1.2.0.md`](../history/release-readiness-1.2.0.md): release notes and gates for 1.2.0.

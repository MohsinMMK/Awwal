# T6-F1 — Resumable chat streaming (Android)

Track: T6 client connections. Component: `android-client-shell/`. Gateway contract: T1 §0.1
(SSE `id:` / `retry:` / `Last-Event-ID`, `204` + `Awwal-Resume-Status`, `clientRequestId`).

## What it does (user-facing)

- A drop mid-answer (tunnel, Wi-Fi ↔ LTE handoff, proxy reset) keeps the answer bubble. The run
  activity row shows **"Reconnecting to live stream…"** with the M3 Expressive loading indicator
  and "Attempt 2 of 6", then resumes from the exact frame where it stopped: no duplicated text, no
  lost text, and the prompt is never submitted twice. The first frame after a drop shows
  "Back online, continuing" for up to 2 s.
- With no usable network the row shows **"Waiting for network…"** with the `wifi_off` symbol and
  "Your answer will continue when you're back online." Waiting does not spend reconnect attempts;
  the stream resumes as soon as the OS reports the network is back (T6-F3 observer).
- When the default network changes (Wi-Fi → mobile) the client reconnects at once instead of
  stalling until the 45 s read timeout.
- If the gateway can no longer replay (`204` with `gap` / `expired` / `unknown`, `400
  LAST_EVENT_ID_INVALID`, or the 110 s window / 6 attempts are exhausted) the stream hands over to
  the existing recovery path: Room phase `RECONNECTING` + `GET /api/chat/runs/:runId` + history
  sync ("Run still active on the VPS" / "Completed"), never a generic error.
- Older gateways (frames without `id:`) behave exactly as before: without an event id the client
  never reconnects on its own.
- A `422 CLIENT_REQUEST_ID_CONFLICT` marks the message failed with "This message changed. Send it
  again." and does not requeue it.

## How it works

### Request (POST `/api/chat/stream`)

```http
POST /api/chat/stream
Authorization: Bearer awd_…
Accept: application/json,text/event-stream
Content-Type: application/json
Last-Event-ID: str_Q2hhdFN0cmVhbUlkMDAx:42        ← only on resume
{"agentId":"hermes","sessionId":"20261103_101500_ab12cd","prompt":"hi","clientRequestId":"hermes_20261103_101500_ab12cd_6f1c…"}
```

The resume body is byte-identical to the first one (wire-tested). `clientRequestId` is the
persisted `ChatMessageEntity.clientRequestId` mapped through `ClientRequestIds.forWire` (kept when
it matches `^[A-Za-z0-9._:-]{8,128}$`, otherwise `cr_` + 40 hex chars of its SHA-256). Messages
without an id (old rows, `NoOpChatDao`) stream with resume disabled.

### Responses consumed

`200 text/event-stream` (with `retry:`, `id: <streamId>:<seq>`, keepalive comments),
`204` + `Awwal-Resume-Status: complete|expired|gap|unknown`, `400 {code:"LAST_EVENT_ID_INVALID"}`,
`409 {code:"STREAM_SUBSCRIBERS_EXCEEDED"}`, `422 {code:"CLIENT_REQUEST_ID_CONFLICT"}`, `429`/`503`
+ `Retry-After` (T6-F2), `401`/`403`.

### Components

| Piece | File |
| --- | --- |
| Idempotency key wire form | `network/ClientRequestIds.kt` |
| WHATWG reconnect loop above Ktor, event-id dedupe, network race | `network/ResumableGatewayStreamSource.kt` (`ResumableGatewayStreamSource`, `KtorSseConnector`, `SseEventId`, `GatewayStreamEvent`, `StreamResumeUnavailableException`) |
| Public entry point | `StreamProcessor.streamAgentEventsResumable(prompt, agentId, sessionId, clientRequestId, connectivity)` |
| `clientRequestId` in the body | `applyChatStreamRequest(..., clientRequestId)` |
| Live-stream UI state | `viewmodel/StreamConnectionCoordinator.kt` → `ChatUiState.liveStreamConnection` (`model/ConnectionUiModels.kt` `LiveStreamConnectionUi`) |
| Row UI | `ui/RunActivityRow.kt` (`liveConnection`), threaded through `ChatTimeline` / `ChatShell` / `ChatIntegrationRoute` |
| Background resend | `work/AgentRetryWorker.kt` uses the resumable stream and writes "Reconnecting to live stream…" to the Room run row |

Ktor's built-in SSE reconnection stays off (`maxReconnectionAttempts = 0`): it is invisible to
the caller, cannot read `Awwal-Resume-Status`, cannot wait for the OS network signal, and is a
plugin-wide setting. Each connection is one `client.sse(..., showRetryEvents = true)` call.

Algorithm per drop: reconnection time from `retry:` clamped to 1–30 s (default 3 s);
`delay = min(30 s, reconnectionTime · 2^(attempt-1))`, at least `Retry-After`, plus 0–500 ms
jitter (0 for the first attempt after a network change); at most 6 attempts and 110 s per drop
(below the gateway's 120 s detach grace); attempts reset only after the first new frame of a
resumed connection; frames whose `seq` is not greater than the last one are dropped (debug
counter `duplicatesDropped`). A stream that ends after a terminal run thought
(`category:"run"`, `state` SUCCESS/FAILED/CANCELLED, or `code:"STREAM_DETACHED"`) never
reconnects. Failures before any event id are rethrown so the existing WorkManager requeue (with
the same `clientRequestId`) handles them.

`ChatViewModel` changes are three isolated hooks: the collect site wraps
`streamAgentEventsResumable` (frames go to the unchanged body, lifecycle events to the
coordinator; `Connected.rateLimit` feeds T6-F2 proactive pacing), the pre-acceptance catch handles
`422 CLIENT_REQUEST_ID_CONFLICT`, and `streamConnection.clear/reset` runs in the stream `finally`
and on Stop. Accepted-run polling waits for the network (implemented with T6-F3).

### Accessibility

The row keeps `liveRegion = Polite`; its `stateDescription` becomes "reconnecting to live stream"
/ "waiting for network" (plus the existing "details collapsed/expanded"), so it is announced once
per state change. The attempt counter uses `clearAndSetSemantics {}`; the `wifi_off` icon is
decorative. 48 dp minimum height and `maxLines = 2` on the supporting line; while a live-stream
state is shown the headline may also wrap to two lines, so "Reconnecting to live stream…"
survives 200% font scale.

### Already-handled requests (fresh POST answered 204)

T1 answers a fresh POST (no `Last-Event-ID`) that reuses a `clientRequestId` with `204` when it
cannot replay it: `expired` (the run is a tombstone, kept 30 min) or `gap` (the retained run has
dropped its first frames). The gateway already ran that prompt. The source throws
`StreamResumeUnavailableException(requestAlreadyHandled = true)` (helper
`Throwable.isStreamRequestAlreadyHandled()`), and both the ViewModel and `AgentRetryWorker`
treat it as terminal for automatic retry: the run row is marked `FAILED` with
"Your gateway already received this message, but its reply can't be streamed. Refresh the chat to
load it." (`stream_request_already_handled`), the user message is marked delivered (`sent`), retry
work is cancelled and nothing is requeued. The reply is loaded by the normal history sync
(pull to refresh / reopening the chat). Without this, every retry would get the same 204 until the
tombstone expired and the next retry would then run the prompt a second time.

### Resume cursor

`lastSeq` / `Last-Event-ID` move only after `send()` of the frame returns. A `send()` that is
suspended when the connection is cancelled (default-network change) leaves the cursor on the last
frame the collector actually received, so the resume replays the undelivered frame instead of
skipping it.

## Official references relied on

- WHATWG HTML, Server-sent events — https://html.spec.whatwg.org/multipage/server-sent-events.html
- Ktor client SSE — https://ktor.io/docs/client-server-sent-events.html
- Ktor 3.6.1 sources: `DefaultClientSSESession.kt`, `SSE.kt`, `SSEConfig.kt`, `builders.kt` —
  https://raw.githubusercontent.com/ktorio/ktor/3.6.1/ktor-client/ktor-client-core/common/src/io/ktor/client/plugins/sse/
- RFC 9110 §9.2.2 (idempotent methods) — https://www.rfc-editor.org/rfc/rfc9110.html
- Read network state (default-network switches terminate old connections) — https://developer.android.com/develop/connectivity/network-ops/reading-network-state
- Compose semantics (live regions, stateDescription) — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Loading indicator guidance (MDC-Android mirror of m3.material.io) — https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/LoadingIndicator.md
- Material Symbols Rounded `wifi_off` Android XML —
  https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/wifi_off/materialsymbolsrounded/wifi_off_24px.xml

## Configuration

`StreamResumePolicy` defaults: 6 attempts per drop, 1–30 s delay clamp, 110 s window, 500 ms
jitter. No user settings, no persistence (the last event id lives only in the flow).

## Tests

- `network/ResumableGatewayStreamSourceTest.kt` — resume with dedupe and `Last-Event-ID`;
  `retry:` clamps; `204` outcomes; legacy (no ids) and resume-disabled make one request;
  401 rethrow, 400 `LAST_EVENT_ID_INVALID` → INVALID, 409 retries, 429 waits ≥ `Retry-After`,
  422 conflict rethrown after one request, pre-id failures rethrown; 6 attempts then EXPIRED;
  waiting for the network without spending attempts and expiry when the wait exceeds the window;
  default-network change reconnects with delay 0 / `NETWORK_CHANGED`; cancellation during the wait
  makes no further request; plugin rejection resumes once to `204 complete`; `SseEventId.parse`;
  `204 expired`/`gap` on the first connect is "already handled" (one request, flag set, also
  through a wrapping exception) while the same 204 on a resume is not; a network change while
  `send()` is suspended on a rendezvous collector resumes from the last delivered frame and loses
  no text.
- `viewmodel/ChatViewModelSessionTest.kt` — `alreadyHandledRequestIsMarkedDeliveredAndNeverRequeued`:
  `NoContent("expired")` on the first connect marks the message `sent`, the run `FAILED` with the
  already-handled copy, and schedules no retry.
- `work/AgentRetryWorkerReconnectPhaseTest.kt` — a worker reconnect keeps `WAITING_APPROVAL`.
- `network/ResumableSseWireTest.kt` — real OkHttp client from `GatewayHttpClientFactory` against
  the JDK `HttpServer` on 127.0.0.1: drop + resume with identical body and `Last-Event-ID`;
  `429 Retry-After: 1` classified (status 429, 1 000 ms, `RATE_LIMITED`); `204` on the first
  request completes without frames.
- `network/GatewaySseStreamSourceTest.kt` — `clientRequestId` present only when given.
- `network/ClientRequestIdsTest.kt` — pass-through, deterministic hash, blank → null.
- `viewmodel/StreamConnectionCoordinatorTest.kt` — event mapping, Resumed auto-clear after 2 s,
  stale run tokens ignored.
- `ui/RunActivityRowConnectionTest.kt` — stateDescription "reconnecting to live stream, details
  collapsed", silent attempt counter, live state ignored for persisted `RECONNECTING`.
- `screenshots/ConnectionStatesScreenshotTest.kt` — `run-row-reconnecting-light`,
  `run-row-reconnecting-light-fontscale2`, `run-row-waiting-network-dark`.

## Manual verification (physical device + local T1 gateway mock)

1. Send a long prompt with the T1 dev slow-stream mock; toggle airplane mode for 10 s. The row
   shows Waiting for network, then Reconnecting, then continues with no duplicated words; the
   gateway mock counter shows one submission.
2. Turn Wi-Fi off mid-stream with mobile data on: the client reconnects within about a second
   (`NETWORK_CHANGED`) rather than after 45 s.
3. Restart the gateway mid-stream: the run falls back to "Run still active on the VPS" /
   "Completed" through run-status polling, without a generic error.

## Known limitations / descoped

- Real Wi-Fi ↔ LTE handoff and Doze are covered by fakes and wire tests only.
- `lastEventId` is not persisted across process death (T1 replay is memory-only; history
  reconciliation covers it).
- Slash commands and UI actions are not SSE and are not resumed.
- `Accept` is `application/json,text/event-stream`: the SSE plugin adds `text/event-stream` and
  the shared client's `ContentNegotiation` also lists JSON (unchanged from the legacy stream).

## Deviations from the spec

- `SseConnectionEnd.Failed` carries the gateway JSON `code` (read once, bounded to 4 KiB) so the
  pure loop can classify `LAST_EVENT_ID_INVALID` / `CLIENT_REQUEST_ID_CONFLICT` without re-reading
  the response. `SseConnector`, `SseConnectionSink` and `SseConnectionEnd` are public because
  `StreamProcessor`'s public constructor exposes the `resumableConnectorFactory` seam.
- Wire test 2 pinned the exception type: a non-2xx SSE open with `expectSuccess = true` surfaces
  as `io.ktor.client.plugins.sse.SSEClientException` carrying the saved response (no nested
  `ClientRequestException`). `GatewayHttpFailure.responseOf` handles both.
- An exception thrown inside the `sse {}` block is wrapped by Ktor in an `SSEClientException`
  whose response is the saved `200`; the connector therefore treats status 200 as "no status" and
  classifies by cause (timeout → `READ_TIMEOUT`, `IOException` → `CONNECTION_CLOSED`).
- The connector does not add its own `Accept` header (the SSE plugin already sends it; adding it
  produced a duplicated value).
- `streamAgentEventsResumable` wraps a custom legacy `streamSourceFactory` (tests) without resume
  so existing ViewModel tests keep injecting frames unchanged.
- `Retry-After` on a 429 during resume is not capped by the 30 s backoff limit; it is instead
  checked against the 110 s window (EXPIRED when it would exceed it).
- The worker also honours `422 CLIENT_REQUEST_ID_CONFLICT` (marks the message failed, no requeue).
- §1.3.6 hook 2 assumed a `204` on a request without `Last-Event-ID` "cannot normally happen".
  T1 does send it (`routes/chat.js`: `gap` for a retained run with `firstRetainedSeq > 1`,
  `expired` for a tombstone) whenever a requeued send runs more than 5 minutes after a
  pre-acceptance failure. That case is handled as "already handled" (see above) instead of the
  generic requeue.
- §1.3.7: the worker's reconnect write (`Reconnecting` / `WaitingForNetwork`) keeps the phase it
  last persisted when that phase is `WAITING_APPROVAL`, changing only `currentActivity`. The spec
  wrote `RUNNING` unconditionally, which erased the pending approval card for good: the resume
  replays only frames after `Last-Event-ID`, so the approval frame is never sent again.
- The resume cursor is committed after delivery, not on receipt (see "Resume cursor").
- Headline `maxLines` is 2 (not 1) while a live-stream state is shown (§1.5, 200% font scale).

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: WHATWG SSE, Ktor client SSE (3.6.1 sources).
- `android-client-shell/README.md`: "Connection resilience" — resume semantics, limits, legacy
  gateway behaviour.
- `agents.md` "Required Smoke Checks": "Airplane mode mid-answer → Waiting for network → answer
  continues on reconnect without duplicate text".

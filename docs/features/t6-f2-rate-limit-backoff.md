# T6-F2 — Rate-limit and backoff handling (Android)

Track: T6 client connections. Component: `android-client-shell/`.

## What it does (user-facing)

- **Send cooldown.** When the gateway answers a chat send with `429 Too Many Requests` (or
  `503 Service Unavailable` with a wait), the composer's send button turns into a disabled
  `FilledIconButton` with a determinate Material 3 Expressive `CircularWavyProgressIndicator`
  that drains over the server-specified wait. A supporting line under the field reads
  "Too many requests. You can send again in 27 s." (or "Gateway is temporarily unavailable.
  Try again in 4:59." for 503, in the error colour). The draft text is never cleared.
  When the countdown ends the button re-enables.
- **Queued, not lost.** The message that hit the limit keeps the existing `queued` delivery state
  and `AgentRetryWorker` sends it automatically, never before the `Retry-After` deadline.
- **Proactive pacing.** A successful chat response with an exhausted `RateLimit` item
  (`"chat-stream"; r=0; t=40`) starts the same cooldown before a 429 happens (wired through the
  stream `Connected` event in T6-F1).
- **Background GETs** (agents, sessions, history, commands, capabilities, run status) retry
  automatically on 429/503 when the wait is 10 s or less, at most twice. Longer waits surface
  "Too many requests. Try again in 2 min." through the existing `uiState.error` snackbar path
  (agent health refresh and remote session refresh call sites). POST/DELETE are never retried.

## How it works

| Piece | File |
| --- | --- |
| `Retry-After` parser (delay-seconds + all three HTTP-date formats) | `network/RetryAfter.kt` (`RetryAfter`) |
| `RateLimit` Structured-Fields List parser + cooldown rule | `network/RetryAfter.kt` (`RateLimitHeader`, `RateLimitItem`) |
| Typed failure classifier for `ResponseException` / `SSEClientException` | `network/GatewayHttpFailure.kt` |
| `HttpRequestRetry` policy (GET/HEAD, 429/503, wait ≤ 10 s, 2 retries, no `/api/setup/`) | `network/GatewayHttpClientFactory.kt` |
| Per-gateway persisted cooldown (DataStore `awwal_gateway_cooldown`) | `prefs/GatewayCooldownStore.kt` |
| Countdown owner, publishes `ChatUiState.sendCooldown` | `viewmodel/GatewayCooldownCoordinator.kt` |
| Context-free copy for ViewModel messages (resolved from `strings.xml` in production) | `viewmodel/ConnectionMessages.kt` |
| Composer UI | `ui/input/HermesInputBar.kt` (`sendCooldown` parameter), `ui/input/SendCooldownNotice.kt` |
| Worker gate + record + initial delay | `work/AgentRetryWorker.kt` (`cooldownGate`, `enqueue(initialDelayMillis)`) |

### Contracts consumed (gateway T1 §0.1 / §4.3)

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 27
RateLimit: "api"; r=88; t=640
RateLimit: "chat-stream"; r=0; t=27
Content-Type: application/json
{"success":false,"error":"Too many requests. Try again in 27 seconds.","code":"RATE_LIMITED","policy":"chat-stream","retryAfterSeconds":27,"requestId":"…"}
```

```http
HTTP/1.1 503 Service Unavailable
Retry-After: 15
{"success":false,"error":"…","code":"HERMES_RPC_UNAVAILABLE","retryAfterSeconds":15,"requestId":"…"}
```

Wait resolution order: `Retry-After` header → JSON `retryAfterSeconds` → the soonest `t` of an
exhausted (`r == 0`) `RateLimit` item → none (WorkManager backoff only). All waits are capped at
1 hour; past HTTP-dates resolve to 0.

### Flow on a chat send that hits 429

1. `ChatViewModel` pre-acceptance catch: `GatewayHttpFailure.from(e)` → `RateLimited` →
   `GatewayCooldownCoordinator.onChatFailure` records `GatewayCooldown(until, RATE_LIMITED, policy)`
   in the store and starts a 1 Hz ticker that ends at expiry (no timer while idle).
2. The existing `failAgentRunAndRequeue` + `retryScheduler` path runs unchanged; the scheduler in
   `MainActivity` passes `initialDelayMillis = viewModel.sendCooldownRemainingMillis()` to
   `AgentRetryWorker.enqueue` (`setInitialDelay`). `ExistingWorkPolicy.KEEP`, the unique work name
   and `BackoffPolicy.EXPONENTIAL, 30 s` are unchanged.
3. `AgentRetryWorker.doWork` gates before any claim: no cooldown → proceed; ≤ 60 s → wait
   in-worker (inside the 10-minute ListenableWorker limit); > 60 s → `Result.retry()` with no
   claim and no network. A 429 inside the worker records the cooldown and does not post a second
   "retry scheduled" notification.
4. `startAgentTask` refuses sends during a cooldown ("Please wait N s before sending.") for paths
   that bypass the composer (suggestions, shares).

### Accessibility

- The ticking text uses `clearAndSetSemantics {}`; its container has
  `liveRegion = LiveRegionMode.Polite` and a **static** description computed once at start
  ("Too many requests. You can send again in 30 seconds."). When the cooldown ends the same node
  announces "You can send messages again" once (shown for 3 s, then removed). The node stays in
  composition from the start announcement through the end notice, and its description is set
  through `rememberArmedAnnouncement` (`ui/states/LiveRegionAnnouncement.kt`) 500 ms after it is on
  screen: Compose's accessibility delegate reports a property change only for nodes that were in
  its previous semantics snapshot (`sendSemanticsPropertyChangeEvents`), and nodes with empty
  bounds are left out of that snapshot, so a live region created together with its text would not
  be announced.
- The wavy indicator is cleared from semantics; the disabled button's description becomes
  "Send unavailable, rate limited" for a 429 and "Send unavailable, gateway busy" for a 503
  cooldown (`send_button_unavailable_cd`), matching the visible notice. The 48 dp target and
  `Role.Button` of `FilledIconButton` stay.
- Colour is never the only cue (the text line always accompanies the indicator).

## Official references relied on

- RFC 9110 §10.2.3 Retry-After, §5.6.7 Date/Time formats, §9.2.2 Idempotent methods — https://www.rfc-editor.org/rfc/rfc9110.html
- RFC 6585 §4 (429) — https://www.rfc-editor.org/rfc/rfc6585#section-4
- IETF RateLimit header fields draft-11 — https://datatracker.ietf.org/doc/html/draft-ietf-httpapi-ratelimit-headers
- RFC 9651 Structured Field Values (List, Parameters, combining field lines) — https://www.rfc-editor.org/rfc/rfc9651.html
- Ktor client request retry — https://ktor.io/docs/client-request-retry.html and the 3.6.1 source
  https://raw.githubusercontent.com/ktorio/ktor/3.6.1/ktor-client/ktor-client-core/common/src/io/ktor/client/plugins/HttpRequestRetry.kt
- WorkManager "Define work" (retry, backoff, initial delay, constraints) — https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
- ListenableWorker (10-minute limit, run attempt count) — https://developer.android.com/reference/androidx/work/ListenableWorker
- Worker testing — https://developer.android.com/develop/background-work/background-tasks/testing/persistent/worker-impl
- Compose progress indicators — https://developer.android.com/develop/ui/compose/components/progress
- Material 3 1.5.0-beta02 `WavyProgressIndicator.kt` (determinate `CircularWavyProgressIndicator(progress: () -> Float, …)`, no opt-in)
- Compose semantics / live regions — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Compose accessibility delegate `sendSemanticsPropertyChangeEvents` — https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/platform/AndroidComposeViewAccessibilityDelegateCompat.android.kt

## Configuration

No new settings. Constants: auto-retry wait limit 10 s and 2 retries
(`GatewayHttpClientFactory.AUTO_RETRY_MAX_WAIT_MS` / `AUTO_RETRY_MAX_RETRIES`), in-worker wait
limit 60 s (`AgentRetryWorker.MAX_IN_WORKER_COOLDOWN_MILLIS`), honoured cap 1 h
(`RetryAfter.MAX_HONORED_MILLIS`). New test-only dependency `androidx.work:work-testing:2.12.0`
(catalog alias `androidx-work-testing`, shared with T4 — do not add it twice). The cooldown
DataStore is excluded from backup by the existing `data_extraction_rules.xml` (whole `root`
domain excluded) and `allowBackup="false"`.

## Tests

- `network/RetryAfterTest.kt` — seconds, whitespace/sign rejection, clamp, IMF-fixdate future/past,
  rfc850 two-digit year rule, asctime, numeric offset rejected, garbage.
- `network/RateLimitHeaderTest.kt` — verbatim express-rate-limit draft-8 output on one and two
  field lines, `r=0` cooldown, Retry-After precedence, malformed fields ignored, item without `r`
  dropped, token and string names.
- `network/GatewayHttpFailureTest.kt` — 429 header+body, body-only 503, RateLimit fallback,
  500/422 → `Other`, non-HTTP → null.
- `network/GatewayHttpRetryTest.kt` — GET 429 `Retry-After: 1` then 200 (2 calls), long wait not
  retried, POST never retried, `/api/setup/` never replayed, 503×3 stops after 2 retries,
  connection exceptions not retried.
- `prefs/GatewayCooldownStoreTest.kt` (Robolectric) — later deadline kept, expiry, per-gateway
  isolation, prune.
- `viewmodel/GatewayCooldownCoordinatorTest.kt` — 1 Hz ticks, null at end, ticker stops,
  proactive `r=0`, ignored failures, rebind cancels.
- `viewmodel/ChatCooldownViewModelTest.kt` — 429 send publishes the cooldown, requeues once,
  shows the failure-specific copy, and gates the next send.
- `work/AgentRetryWorkerCooldownTest.kt` — gate decisions (proceed / short wait / retry) and the
  official `TestListenableWorkerBuilder` construction.
- `ui/input/SendCooldownNoticeTest.kt` (Robolectric semantics) — ticking text silent, polite
  static announcement applied after the node exists, start and end announcements are changes on
  the same node id, removal after 3 s, disabled send button; a 503 cooldown labels the button
  "Send unavailable, gateway busy".
- `screenshots/ConnectionStatesScreenshotTest.kt` — `composer-cooldown-light`, `composer-cooldown-dark`.

## Manual verification (real device + local gateway)

1. Start the gateway locally with a low `chat-stream` limit (T1 dev config), pair the phone.
2. Send messages until the gateway returns 429: the composer shows the wavy countdown and the
   supporting line; the send button is disabled; the draft is preserved; TalkBack announces the
   start once and the end once.
3. Leave the app: the queued message is delivered by WorkManager no earlier than the deadline
   (`adb shell dumpsys jobscheduler | grep awwal` shows the delayed job).
4. Kill and reopen the app during the cooldown: the countdown resumes from DataStore.

## Known limitations / descoped

- Per-policy UI ("api" vs "chat-stream" quotas) — descoped (T5 diagnostics).
- Client-side token-bucket prediction — the client trusts server signals only.
- `Retry-After` on 3xx — no redirects are followed for the gateway.
- A full `AgentRetryWorker.doWork()` run under Robolectric is not possible: `GatewayPreferences`
  constructs `KeystoreSecretStore`, and Robolectric has no `AndroidKeyStore`. The gate is extracted
  as `cooldownGate(...)` and tested directly (the spec's documented fallback).
- Background GET rate-limit copy is applied to the agent-health and remote-session refresh error
  paths; other GET call sites keep their existing (mostly silent) error handling.

## Deviations from the spec

- `delay-seconds` accepts any number of digits (RFC 9110 `1*DIGIT`) and clamps to 1 h instead of
  rejecting values with more than 10 digits.
- `RateLimit` field lines are combined into one List before parsing (RFC 9651 §4.2), so a
  syntax error in any line ignores the whole field; an item whose `r` is not an integer also
  makes the field malformed (spec test "non-integer r → empty list").
- `GatewayCooldownStore` implements a small `GatewayCooldownSource` interface (with an in-memory
  implementation) so the coordinator and the worker gate are testable without DataStore.
- `GatewayCooldown` gained `startedAtEpochMillis` so the indicator's total survives process death.
- `SendCooldownNotice(cooldown: SendCooldownUi?, …)` takes a nullable value so it can stay
  composed for the one-time end announcement; the end text is also shown visibly for 3 s instead
  of using a zero-size node (zero-size nodes can be pruned from the accessibility tree).
- The announcement text is applied 500 ms after the live-region node is laid out (see
  Accessibility); the spec set it in the same composition that created the node, which Compose
  does not report as a live-region change.
- ViewModel copy comes from a `ConnectionMessages` seam (`AndroidConnectionMessages` resolves
  `strings.xml`; `ConnectionMessages.English` mirrors it for JVM tests) because `ChatViewModel`
  has no `Context`.
- The retry scheduler keeps its existing signature; `MainActivity` reads the remaining cooldown
  through `ChatViewModel.sendCooldownRemainingMillis()`.
- Countdown text uses `m:ss` at or above one minute and `N s` below (the spec's "0:27" example
  conflicts with its own formatting rule; the rule was followed).

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md` — add RFC 9110, RFC 6585, RFC 9651, IETF RateLimit draft-11,
  Ktor request retry, WorkManager define-work and worker-testing links; "Android testing":
  `androidx.work:work-testing 2.12.0`.
- `android-client-shell/README.md` — "Connection resilience" section (cooldown, worker gate) and
  the WorkManager capability bullet ("now honours `Retry-After`").

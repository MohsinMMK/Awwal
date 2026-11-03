# T5-F2 — Pull to refresh on Home and Agents (Android)

Track: T5 manage UI. Component: `android-client-shell/`.

## What it does (user-facing)

- **Home**: pulling down on the conversation list, or on the empty canvas, refreshes the connected
  agents and then synchronizes Hermes stored sessions (the same work the app does on startup). The
  Material 3 Expressive pull-to-refresh `LoadingIndicator` (contained, morphing shape) shows at the
  top of the list until the refresh completes.
- **Agents**: pulling down re-fetches `GET /api/agents` (health, capabilities, `validatedAt`) and
  the active agent's command catalog.
- A visible single-pointer alternative exists on both screens (WCAG 2.5.7): Home's top app bar has
  a **Refresh** icon button (tooltip "Refresh chats", hidden while search is open) and the Agents
  page header has a **Refresh** icon button (tooltip "Refresh agents"). Both are disabled while a
  refresh runs.
- Failure: Home shows a Snackbar "Couldn't refresh chats. <reason>" with **Retry** and a dismiss
  action. Agents shows an inline error under the header with a **Retry** text button. Cached Room
  content stays visible in both cases.
- While a refresh runs, another pull or button press is ignored (single flight).

Failure reasons (never the URL or body): 429 → T6's "Too many requests. Try again in N s / M min."
(same copy as background calls); 503 with a wait → T6's "Gateway is temporarily unavailable. Try
again in N s."; 401/403 → "This phone needs to reconnect"; other 4xx → "Gateway rejected the
request (HTTP n)"; other 5xx → "Gateway is unavailable (HTTP n)"; no response → "No connection to
the Gateway".

## How it works

- `ChatIntent.RefreshInbox : Session` and `ChatIntent.RefreshAgents : Agent`, routed by
  `ChatSessionInteractor` / `ChatAgentInteractor`.
- `ChatState.kt`: `RefreshUiState(refreshing, error, errorSerial, lastSucceededAt)`;
  `ChatUiState.inboxRefresh` / `agentsRefresh`, mirrored in `SessionState` / `AgentState`.
  `errorSerial` increments per failure so the UI shows each failure once.
- `ChatViewModel`:
  - `refreshAgentsNow(revision, gatewayConfigId)` (extracted from `refreshAgentHealth`): list,
    persist, publish agents; throws; all writes guarded by the gateway revision.
  - `syncHermesSessionsNow(revision, gatewayConfigId)` (extracted from `syncHermesSessions`, which
    keeps its fire-and-forget behavior through `runCatching`).
  - `runRefresh(...)`: single flight per slot (in-flight `Job` plus the `refreshing` flag), runs
    under `launchConnectionScoped`, sets/clears `refreshing`, records `lastSucceededAt` or
    `error` + `errorSerial`. Cancellation clears `refreshing` and rethrows.
  - `refreshInbox()` = agents, then Hermes sessions when Hermes is present. `refreshAgents()` =
    agents, then `refreshAgentCommands(activeAgentId)`. `refreshAgentHealth(agentId)` now reports
    through `agentsRefresh` instead of the shared chat `isLoading`/`error`.
  - `refreshFailureMessage(e)`: `GatewayHttpFailure.from(e)` first (T6-F2), then the status-based
    copy above, through new `ConnectionMessages` methods backed by `strings.xml`.
  - The gateway install path resets `inboxRefresh` and `agentsRefresh` with the other per-gateway state.
- UI:
  - `ui/theme/AwwalPullToRefresh.kt`: `AwwalPullToRefreshBox` = official `PullToRefreshBox` with
    `PullToRefreshDefaults.LoadingIndicator` (opt-in `ExperimentalMaterial3ExpressiveApi` local to
    this wrapper) sharing one `rememberPullToRefreshState()`.
  - `HomeInboxScreen`: new params `isRefreshing`, `refreshErrorSerial`, `refreshError`,
    `onRefresh`. Layout: top app bar → update banner → filter bar → T6 `connectionBanner()` →
    `AwwalPullToRefreshBox { list or empty canvas }` (the banner is never inside the pull area).
    The empty canvas now fills the pull area and always scrolls so it is pullable. A
    `SnackbarHost` (bottom, above the FAB clearance) is shared with T5-F1. Test tag `home-pull-refresh`.
  - `AgentsScreen`: `AwwalPullToRefreshBox` around the `LazyColumn` (test tag
    `agents-pull-refresh`; the status-bar inset moved onto the box so the indicator starts below
    the status bar), inline error item with `semantics { error(message) }` and Retry.
  - `AwwalPageHeader` gained an optional end-aligned `actions` slot.

### Data / API contract
No new endpoints, no persistence change: `GET /api/agents` (`agents:read`),
`GET /api/agents/hermes/sessions`, `GET /api/agents/:id/commands`. T6's `HttpRequestRetry`
(GET, ≤ 2 retries, ≤ 10 s wait) still applies to these calls in the app client.

## Official references relied on

- Pull to refresh — https://developer.android.com/develop/ui/compose/components/pull-to-refresh
- `PullToRefreshDefaults` (`LoadingIndicator`, 1.5.0-beta02, Expressive) — https://developer.android.com/reference/kotlin/androidx/compose/material3/pulltorefresh/PullToRefreshDefaults
- WCAG 2.2 SC 2.5.7 Dragging Movements — https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html
- Snackbar — https://developer.android.com/develop/ui/compose/components/snackbar
- Compose semantics (`error`, live regions) — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Ktor response validation (`ClientRequestException` / `ServerResponseException`) — https://ktor.io/docs/client-response-validation.html
- Material 3 1.5.0-beta02 source `pulltorefresh/PullToRefresh.kt` (`PullToRefreshBox`, `LoadingIndicator`)

## Configuration

None.

## Tests

- `viewmodel/ChatRefreshTest.kt` (MockEngine via `createGatewayTestClient`, `FakeChatDao`):
  `refreshInboxSetsAndClearsRefreshing`, `refreshInboxSyncsHermesSessionsWhenHermesPresent`,
  `refreshInboxFailureIncrementsErrorSerialAndKeepsSummaries` (503 → "Gateway is unavailable
  (HTTP 503)", serial 1 then 2), `refreshInboxRateLimitedShowsWait` (429 + `Retry-After: 120` →
  "Too many requests. Try again in 2 min."), `refreshInboxIsSingleFlight` (three intents → one
  `/api/agents`), `refreshAgentsDoesNotToggleChatIsLoading`.
- `ui/shell/PullToRefreshTest.kt` (Robolectric Compose): `swipeDown` on the Home list and the empty
  canvas → one refresh; Refresh button refreshes and is disabled while refreshing; `swipeDown` on
  Agents → `RefreshAgents`; Agents error shows Retry and the button is disabled while refreshing.
- Screenshots: `home-refreshing-dark`, `agents-refresh-error-light`.

- `ChatRefreshTest.refreshInboxNetworkFailureReportsNoConnection` /
  `refreshInboxUnreadableBodyIsNotReportedAsNoConnection` (200 with an HTML body).
- `PullToRefreshTest.homeRefreshFailureSnackbarIsNotReplayedWhenHomeReturns` (shown once, not
  replayed after Home leaves and re-enters composition, shown again after a serial reset).

## Manual verification (real device)

1. Home with a connected Gateway: pull down — the expressive indicator appears and disappears;
   new Hermes sessions created elsewhere (e.g. Telegram) appear.
2. Tap the Refresh icon in the top bar: same behavior; the icon is disabled while it runs.
3. Turn on airplane mode, pull: Snackbar "Couldn't refresh chats. No connection to the Gateway"
   with Retry; rows stay.
4. Agents: pull and tap Refresh; with the Gateway stopped, the inline error + Retry appears.
5. TalkBack: the Refresh buttons are announced with their labels; the Snackbar is announced.

## Known limitations / descoped

- Automatic background refresh/polling; pull to refresh inside Chat.
- Robolectric gesture fidelity differs from devices; tests assert intents, not pixels.

## Deviations from the spec

- Each failure snackbar shows once. `HomeInboxScreen` keeps a plain `remember`ed last-shown
  `errorSerial`, seeded with the current serial when it enters composition. Going back from a
  chat, switching tabs, rotating or changing layout no longer replays the last failure, which the
  ViewModel keeps until the next refresh. When the serial drops (a gateway switch resets it), the
  remembered value follows it down. It is not `rememberSaveable`, because the ViewModel serial
  restarts after process death.
- Failure copy: `No connection to the Gateway` is used only for `IOException`s (socket, DNS, TLS
  and Ktor timeouts) and `UnresolvedAddressException`, including when they appear as a cause.
  A failure with an HTTP response but an unreadable body (serialization errors, Ktor
  `JsonConvertException`, a captive-portal HTML page) shows the new
  `refresh_invalid_response` = "Unexpected response from the Gateway". This matches T5-F5's
  InvalidResponse copy. Agent removal errors and agent-details command errors use the same mapping.

- The Home failure Snackbar text combines the spec's "Couldn't refresh chats" with the specific
  reason (`home_refresh_failed` = "Couldn't refresh chats. %1$s"), so both §3.1 and §3.3 hold.
- 503 **without** `Retry-After` uses "Gateway is unavailable (HTTP 503)" (the spec's test
  expectation); with a wait it uses T6's "temporarily unavailable … Try again in N s" copy.
- The pull box/indicator is wrapped once in `AwwalPullToRefreshBox` (shared by Home, Agents and
  System status) instead of being repeated inline; the experimental opt-in stays local to it.
- Single flight also tracks the in-flight `Job`, because the `refreshing` flag is set inside the
  coroutine and two intents in the same frame would otherwise both start.

## Shared docs to update

- `android-client-shell/README.md` "Current UI": Home and Agents support pull to refresh plus a
  Refresh button.
- `docs/OFFICIAL_DOCUMENTATION.md`: pull-to-refresh guide, `PullToRefreshDefaults` reference,
  WCAG 2.2 SC 2.5.7.

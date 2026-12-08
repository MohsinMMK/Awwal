# T5-F5 — System status screen (Settings > Advanced > System status) (Android)

Track: T5 manage UI. Component: `android-client-shell/`. Consumes T1-F5's `GET /api/system/status`.

## What it does (user-facing)

Settings > Advanced has a new first row, **System status** ("Gateway, store, bridges, webhooks and
plugins", `monitor_heart` icon). It opens a full-screen destination: the navigation suite stays
visible with Settings selected, the shared `AwwalTopAppBar` has an Up arrow and a **Refresh** action, and the
content supports pull to refresh (T5-F2's Expressive indicator). The screen loads on open and again
after a gateway switch.

Content (sections are headings; rows are non-interactive list items; pills always carry text):

1. **Overall**: "All systems operational" (success, check icon), "Degraded" (warning), "Down"
   (error) or "Unknown" (outline), with "Checked 2 min ago" from `checkedAt`. Polite live region +
   `stateDescription`, so TalkBack announces a change after a refresh.
2. **Gateway**: Version (`version · API apiVersion`), Uptime ("3 d 4 h", "5 h 12 m", "48 s",
   "Just started"), Environment, Node.js, Public URL (only when non-blank), and a Draining row with
   a warning pill ("New runs are paused while the Gateway restarts") only when `draining`.
3. **Store**: "File store" / "PostgreSQL", Healthy/Unhealthy pill, "Latency 2 ms".
4. **Bridges**: per bridge, "Hermes"/"OpenClaw", "Native RPC"/"OpenAI-compatible" · latency ·
   "checked … ago" · "(cached)"; an error-colored second line for `errorCode`
   (`RPC_UNAVAILABLE`, `RPC_TIMEOUT`, `UPSTREAM_UNHEALTHY`, `UPSTREAM_UNREACHABLE`,
   `NOT_CONFIGURED`, other → "Error: <code>"); pill Disabled / Healthy / Unhealthy / Unknown.
5. **Agents**: name, "source · n capabilities", status pill (shared T5-F3 status mapping).
6. **Streams**: "Active 1 · Detached 0 · Retained 4", "Buffered 17.8 KB of 32 MB", and Limits
   "Resume window 2 min · Retention 5 min · Retry 3 s".
7. **Webhooks**: "Webhooks are turned off", or endpoints, pending, failed in 24 h (warning pill
   when > 0), and last delivery / "No deliveries yet".
8. **Plugins**: "No plugins loaded", or `name version`, "Hooks: …", "12 invocations · 0 errors"
   (error color plus "last error … ago" when errors > 0), up to four top-level numeric metrics
   ("Redacted messages: 1"; nested objects and keys matching the audit redaction terms skipped),
   Loaded pill (other statuses show the raw value).
9. **Rate limits**: "API · 120 requests per 15 min, per IP" (`principal` → "per device"); the
   row's content description spells the window out ("15 minutes").
10. **Devices**: "Active phones 2".

States: initial loading ("Checking system status…"); refresh with data keeps the data and shows the
pull indicator; error with data shows a Snackbar with Retry and the overall line switches to
"Last checked …"; error without data shows a centered panel with error semantics:
404 "This Gateway doesn't report system status yet" + "Update the Gateway to the latest version."
(the expected state against a gateway without T1-F5), 401 "This phone needs to reconnect" +
**Reconnect** (`ChatIntent.ShowConnectionSettings`), 403 "This phone's access doesn't include
Gateway status", 429 "Too many requests. Try again in N s." (Retry and the top-bar refresh disabled
until `Retry-After` elapses; one delayed recomposition, no ticking), 5xx "Gateway is temporarily
unavailable" (+ wait), no response "No connection to the Gateway", undecodable body "Unexpected
response from the Gateway". Without a configured gateway: "Connect a Gateway first" + **Open setup**.

## How it works

- `network/SystemStatusModels.kt`: `@Serializable` DTOs for every T1 §5.2 field, all defaulted;
  `publicBaseUrl: String?` and `metrics: JsonObject?` accept T1's `null`s (the app Json has no
  `coerceInputValues`). `SystemStatusFailure` (NotSupported, Unauthenticated, Forbidden,
  RateLimited(retryAfterSeconds), Unavailable(httpStatus, retryAfterSeconds), Offline,
  InvalidResponse) and `SystemStatusException`.
- `network/StreamProcessor.fetchSystemStatus()`: `GET {base}/api/system/status` with
  `Accept: application/json` on the authenticated, origin-bound client; maps `ResponseException`
  status codes, reads `Retry-After` through T6's `RetryAfter.fromResponse` (delay-seconds and all
  three HTTP-date forms, RFC 9110), maps no-response errors to Offline and decode errors to
  InvalidResponse, rethrows cancellation, never logs the body.
- `ChatIntent.RefreshSystemStatus : Gateway`; `ChatUiState.systemStatus: SystemStatusUiState`
  (status, loading, failure, failureSerial, fetchedAt, retryNotBefore; mirrored in `GatewayState`).
  `ChatViewModel.refreshSystemStatus()` is single flight, revision guarded, ignores calls before
  `retryNotBefore`, and the gateway install path resets it. The payload is in memory only and is
  not added to the diagnostics report.
- `ui/settings/SystemStatusPresentation.kt` (pure): `overallStatusOf`, `formatUptime`,
  `formatBytes`, `formatWindow`, `bridgeHealthOf`, `bridgeErrorLabel`, `transportLabel`,
  `partitionLabel`, `bridgeTypeLabel`, `pluginMetricLines`, `parseInstantMillis`/`relativeTime`,
  `failureMessage` (returns string resource ids so all copy lives in `strings.xml`).
- `ui/settings/SystemStatusScreen.kt`: `SystemStatusScreen(state, gatewayConfigured, onRefresh,
  onNavigateBack, onReconnect, onOpenSetup, bottomPadding, includeStatusBarsPadding, …)` built from
  `AwwalTopAppBar`, `AwwalPullToRefreshBox`, `AwwalSectionTitle` + `AwwalTonalGroup`, content-slot
  `ListItem`s and `AwwalStatusPill`; relative times use `DateUtils.getRelativeTimeSpanString`.
- Navigation: `@Serializable SystemStatusDestination`, `AwwalAppSection.SystemStatus`
  (`topLevelSectionFor` → Settings, navigation suite shown, `navigateToTopLevel` ignores it,
  `navigate(SystemStatus)` → `launchSingleTop`), a `composable<SystemStatusDestination>`, and
  `SettingsScreen(onOpenSystemStatus)`. Up uses `navigateUp()`; system Back is owned by `NavHost`
  (no `BackHandler`).
- Icons: `monitor_heart`, `warning`, `dns`, `database`, `hub`, `webhook`, `extension`, `speed`
  (existing `error`, `check_circle`, `devices`, `cloud`, `smart_toy`, `info` reused).

Intentionally not displayed (documented in `SystemStatusModels.kt`): `gateway.gatewayId`,
`gateway.packageVersion`, `gateway.startedAt` (uptime is shown), `bridges[].basePath`,
`agents[].capabilities` beyond the count, `streams.limits.maxFramesPerStream` / `maxBytesPerStream`.

### Contract (consumed, T1 §5.2)
`GET /api/system/status`, `Authorization: Bearer <device token>`, scope `gateway:read`,
`200 application/json`, `Cache-Control: no-store`, 200 even when degraded/down; 429/503 carry
`Retry-After`. Unknown enum values render as "Unknown" or the raw value; unknown fields are ignored.

## Official references relied on

- Pull to refresh — https://developer.android.com/develop/ui/compose/components/pull-to-refresh
- Ktor response validation — https://ktor.io/docs/client-response-validation.html
- Compose semantics (`liveRegion`, `heading`, `error`, `stateDescription`) — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Snackbar — https://developer.android.com/develop/ui/compose/components/snackbar
- RFC 9110 §10.2.3 `Retry-After` (via T6's parser) — https://www.rfc-editor.org/rfc/rfc9110#field.retry-after
- Express health checks (status is a diagnostic read model, not a probe; cited by T1) — https://expressjs.com/en/advanced/healthcheck-graceful-shutdown.html
- Type-safe Navigation Compose (`@Serializable` destinations) — https://developer.android.com/guide/navigation/design/type-safety
- Material Symbols Rounded Android XML (icons listed above)

## Configuration

None. The screen reads the currently installed gateway; there are no flags.

## Tests

- `network/SystemStatusClientTest.kt` (MockEngine, `https://gw.example`): `parsesT1ContractFixture`
  (fixture `src/test/resources/system-status-ok.json`; URL, `Accept` and every field),
  `ignoresUnknownFieldsAndDefaultsMissingOnes`, `acceptsNullPluginMetricsAndPublicBaseUrl`,
  `maps404ToNotSupported`, `maps401And403`, `maps429WithRetryAfterSeconds`, `maps503WithRetryAfter`,
  `parsesHttpDateRetryAfter`, `mapsMalformedJsonToInvalidResponse`, `mapsIOExceptionToOffline`,
  `rethrowsCancellation`.
- `ui/settings/SystemStatusPresentationTest.kt`: overall mapping, uptime/bytes/window cases, bridge
  health matrix, every contract error code, metrics filtering
  (`{"redactedMessages":1,"byKind":{…},"apiToken":5}` → `["Redacted messages: 1"]`), invalid ISO,
  failure copy (including the 429 countdown and re-enable).
- `viewmodel/SystemStatusViewModelTest.kt`: `refreshLoadsStatus`, `refreshIsSingleFlight`,
  `failureKeepsStaleData`, `rateLimitedSetsRetryNotBefore`, `gatewaySwitchResetsStatus`.
- `ui/shell/AwwalAppShellNavigationTest.kt`: `systemStatusKeepsNavigationSuiteAndSelectsSettings`.
- `ui/settings/SystemStatusScreenTest.kt` (Robolectric Compose): ok fixture (overall, Hermes,
  Native RPC, Disabled OpenClaw, secret-redaction, metrics, devices), degraded + error label, 404
  copy, 401 Reconnect callback, Refresh action, not-configured state, and navigation from the
  Settings row in `AwwalNavHost` (screen shown, `RefreshSystemStatus` sent).
- Screenshots: `system-status-ok-light`, `system-status-degraded-dark`, `system-status-not-supported-light`.

- `SystemStatusScreenTest.staleFailureSnackbarShowsOnceAndIsNotReplayedOnReopen`,
  `staleRateLimitSnackbarOffersNoRetryDuringTheWait`, `credentialReinstallOnSameUrlReloads`.
- `SystemStatusViewModelTest.sameUrlCredentialChangeBumpsRevision`; `gatewaySwitchResetsStatus`
  also checks that the revision grows.

## Manual verification (real device / server)

1. Against a gateway without T1-F5: Settings > Advanced > System status → "This Gateway doesn't
   report system status yet" + "Update the Gateway…".
2. Against a gateway with T1-F5 (local mock or your own server): the sections render; stop the
   Hermes RPC → pull to refresh → overall "Degraded", Hermes "Unhealthy" + "Hermes RPC is unavailable".
3. Airplane mode → Refresh: Snackbar "Couldn't refresh system status. No connection to the Gateway"
   with Retry; the stale data stays and reads "Last checked …".
4. Revoke the phone's credential → 401 panel → Reconnect opens the connection sheet.
5. Back/Up returns to Settings; the navigation bar keeps Settings selected.

## Known limitations / descoped

- OpenAPI document viewing, webhook administration, historical charts, automatic polling.
- Verification against a real Hermes/production gateway (not reachable here); the T1 gateway
  implementation may land in parallel, so tests use the frozen JSON fixture.
- Relative times use the platform's abbreviated format ("2 min. ago" / "2 hr. ago").

## Deviations from the spec

- Automatic load key: `SystemStatusUiState.gatewayRevision` (the ViewModel's
  `gatewayConfigRevision`, set on every credential install). `AwwalAppShell` passes
  `gatewayKey = "<baseUrl>#<revision>"`. The 401 → Reconnect → re-pair-the-same-URL flow resets
  the state. With the URL alone as the key, the screen then sat on "Checking system status…" with
  no request in flight.
- The stale-data failure snackbar shows each `failureSerial` once. It uses a plain `remember`ed
  last-shown serial, seeded on entry and following resets down, so reopening the screen does not
  replay the last failure. During a server-requested wait (`retryEnabled == false`) the snackbar
  offers only its dismiss action and no Retry, because a Retry would silently do nothing then.
- `InfoRow` supporting text wraps without a line cap. Only the Public URL row uses
  `maxLines = 2` with `TextOverflow.Ellipsis` (spec §6.6), so bridge/plugin/rate-limit details
  are not silently clipped at large font scales.

- The fixture replaces T1's placeholder `"ISO"` values with real ISO-8601 instants (otherwise the
  relative times would always be hidden); everything else is verbatim.
- Presentation helpers return string resource ids (and `relativeTime` returns elapsed millis
  formatted by `DateUtils`) instead of English strings, so all copy is in `strings.xml`.
- Non-HTTP failures (not only `IOException`, e.g. Ktor timeouts or unresolved hosts) map to
  Offline; other 4xx map to InvalidResponse.
- The body is decoded with the app `Json` from `bodyAsText()` (not `body<T>()`), so decode errors
  map to InvalidResponse independent of the content-negotiation wrapper.
- `LaunchedEffect(gatewayKey)` (the gateway URL) loads on open and after a gateway switch, merging
  the spec's `LaunchedEffect(Unit)` and `LaunchedEffect(gatewayBaseUrl)`.
- Rate-limit rows use the policy name as the headline ("API") and the limit as supporting text.
- Final integration: the webhook endpoint count is the `system_status_webhooks_endpoints` plurals resource
  ("1 of 1 endpoint enabled" / "1 of 3 endpoints enabled", quantity = total endpoints) instead of a plain
  string, which fixes the lint `PluralsCandidate` warning.

## Shared docs to update

- `agents.md` Navigation: "Typed routes: Home, Agents, Settings, Vault, **SystemStatus**, Chat";
  Current Mobile Surface: "System status opens from Settings → Advanced and reads
  `GET /api/system/status` (`gateway:read`)".
- `android-client-shell/README.md`: "Current UI" and "Navigation Contract" routes.
- `docs/OFFICIAL_DOCUMENTATION.md` (Android application and UI libraries): swipe-to-dismiss guide,
  pull-to-refresh guide, `PullToRefreshDefaults` reference, Compose semantics guide, dynamic colors
  guide, dark theme guide, `UiModeManager.setApplicationNightMode` reference, WCAG 2.2 SC 2.5.7.

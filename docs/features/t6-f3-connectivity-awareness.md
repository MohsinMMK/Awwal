# T6-F3 — Connectivity awareness (Android)

Track: T6 client connections. Component: `android-client-shell/`.

## What it does (user-facing)

A connection banner at the top of Home (below the top app bar and filter bar) and at the top of
the Chat timeline replaces the dead "Local mock mode" banner:

| State | Symbol | Headline | Supporting text | Action |
| --- | --- | --- | --- | --- |
| Offline (no default network, or blocked for the app) | `wifi_off` | You're offline | Messages you send are queued and go out automatically when you're back online. | – |
| No internet (not `NET_CAPABILITY_VALIDATED`) | `signal_wifi_bad` | No internet on this network | Awwal will reconnect when the network is ready. | – |
| Captive portal | `signal_wifi_bad` | This Wi-Fi needs sign-in | Sign in from the system notification to continue. | – |
| Gateway unreachable (network fine, probe fails) | `cloud_off` | Can't reach your gateway | Your phone is online, but `<host>` isn't responding. | Retry |
| Needs reconnect (probe 401/403) | `key` | This phone needs to reconnect | Sign in again or use local recovery to restore access to your gateway. | Reconnect (opens the setup sheet) |
| Online / Checking / Unknown | – | hidden | | |

Automatic recovery when the default network becomes usable again: the gateway is re-probed, a
persisted `RECONNECTING` run is resumed (`resumePersistedAgentRun`, which returns early when a
stream is active), and queued messages go out through WorkManager's existing
`NetworkType.CONNECTED` constraint. The gateway is also re-probed on app start / return to the
foreground (`LifecycleStartEffect` at the `AwwalAppShell` root); there is no periodic polling.
Accepted-run status polling (`pollAcceptedRun`) waits for a usable network instead of burning its
5-minute window offline (offline time extends the window, absolute cap 15 minutes).

## How it works

- `AndroidManifest.xml`: `ACCESS_NETWORK_STATE` (normal permission, no prompt) — required by
  `registerDefaultNetworkCallback` / `getNetworkCapabilities`; previously only merged from WorkManager.
- `network/ConnectivityObserver.kt`: `NetworkStatus` (`hasDefaultNetwork`, `validated`,
  `captivePortal`, `blocked`, `metered`, `networkHandle`; `isUsable = hasDefaultNetwork && !blocked && validated`),
  the `ConnectivityObserver` interface (`AlwaysOnline` default for tests), and
  `AndroidConnectivityObserver`: a `callbackFlow` around `registerDefaultNetworkCallback`, one
  registration per active subscription, `stateIn(WhileSubscribed(5_000))` so the callback is
  unregistered 5 s after the last collector. `onAvailable` does not emit (API 26+ always follows
  with `onCapabilitiesChanged`); only callback arguments are used. A `RuntimeException` from the
  100-callback limit degrades to the snapshot.
- `AwwalApplication`: `applicationScope`, single `connectivityObserver`, and
  `connectivityObserverOrNull(context)` for workers.
- `viewmodel/ConnectionStatusCoordinator.kt`: combines network status with the latest gateway
  probe, derives `ConnectionBannerUi` (priority: Offline → NoInternet → GatewayUnreachable →
  NeedsReconnect → Hidden), shows Offline/NoInternet only after a 1.5 s debounce, hides at once,
  and calls `onNetworkRegained` once per false→true transition (throttled to one per 5 s).
- `ChatViewModel`: optional `connectivityObserver` parameter (default `AlwaysOnline`), new
  `ChatUiState.connectionBanner`, coordinator started in `init`. The coordinator observes
  `_uiState.map { it.gatewayConnectionStatus }.distinctUntilChanged()`, so every writer of the
  status reaches the banner (device revoke → NeedsReconnect, gateway install → Unknown). A gateway
  `Offline` recorded while the network was not usable is ignored once the network is back, until
  the next probe changes the status, so a probe taken offline does not flash "Can't reach your
  gateway" on regain.
- UI: `ui/states/OfflineModeBanner.kt` now holds `ConnectionStatusBanner(state, onRetry, onReconnect, modifier)`
  composed from official `Surface` + content-slot `ListItem` + `TextButton` inside
  `AnimatedVisibility` (`MaterialTheme.motionScheme.defaultSpatialSpec()/defaultEffectsSpec()`).
  Offline/NoInternet use `secondaryContainer`/`onSecondaryContainer`; gateway problems use
  `errorContainer`/`onErrorContainer`. `HomeInboxScreen` gained a `connectionBanner` slot. In Chat
  the banner is pinned in `ChatShell` between the top app bar and the timeline (its padding is a
  `contentPadding` that collapses with it), so it is visible and announced however far the
  conversation is scrolled. `ChatTimeline` keeps an empty `connection-banner` item at index 0 only
  so `TIMELINE_LEADING_SLOTS` (T3 search) stays stable.
- Accessibility: the banner Surface is the polite live region and carries "headline. detail" as
  its content description (texts cleared, the action button stays its own focus stop). The
  description is set through `rememberArmedAnnouncement` 500 ms after the Surface is on screen,
  and the Surface persists across visible states, so the first appearance and every later change
  are property changes on the same live node (Compose reports none for newly created or
  zero-size nodes).
- `OfflineModeState` and the legacy mock-mode banner were removed (debug previews updated).
- No new gateway API: the reachability probe stays `GET /api/setup/discover`.

## Official references relied on

- Read network state — https://developer.android.com/develop/connectivity/network-ops/reading-network-state
- `ConnectivityManager.registerDefaultNetworkCallback` — https://developer.android.com/reference/android/net/ConnectivityManager#registerDefaultNetworkCallback(android.net.ConnectivityManager.NetworkCallback)
- `ConnectivityManager.NetworkCallback` — https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback
- Kotlin flows on Android (`callbackFlow`, `awaitClose`, `stateIn`) — https://developer.android.com/kotlin/flow
- WorkManager define work (constraints) — https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
- Compose semantics / live regions — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Compose accessibility delegate (live-region change events only for nodes in the previous snapshot) — https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/platform/AndroidComposeViewAccessibilityDelegateCompat.android.kt
- Compose `forEachUncoveredSemanticsNode` (empty-bounds nodes excluded) — https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/semantics/SemanticsOwner.kt
- Snackbar guidance (why a persistent banner is not a snackbar) — https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/Snackbar.md
- Material 3 1.5.0-beta02 sources: `ListItem.kt` (content-slot overload), `ListItemDefaults.colors(...)`, `MotionScheme.kt`
- Lifecycle `LifecycleStartEffect` (lifecycle-runtime-compose 2.11.0)
- Material Symbols Rounded Android XML: `wifi_off`, `cloud_off`, `signal_wifi_bad` from
  https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/<name>/materialsymbolsrounded/<name>_24px.xml

## Configuration

None. Constants: show debounce 1.5 s and regain throttle 5 s (`ConnectionStatusCoordinator`),
callback idle unregister 5 s (`AndroidConnectivityObserver.STOP_TIMEOUT_MILLIS`), accepted-run
absolute polling cap 15 min.

## Tests

- `network/AndroidConnectivityObserverTest.kt` (Robolectric shadows): one callback registered,
  validated / captive / blocked / lost mapping, `onAvailable` alone does not emit, callback
  unregistered after the 5 s idle window.
- `viewmodel/ConnectionStatusCoordinatorTest.kt`: priority table, 1.5 s debounce, immediate hide,
  short blips never show, regain once per transition with 5 s throttle, host-only payload,
  observed NeedsReconnect / Unknown, and no GatewayUnreachable flash for a probe taken offline.
- `viewmodel/ChatConnectivityViewModelTest.kt`: offline → online flips the banner Offline →
  Hidden and triggers exactly one gateway refresh; accepted-run polling makes no
  `/api/chat/runs/` request while offline and starts when the network returns.
- `ui/states/ConnectionStatusBannerTest.kt`: polite live region whose description is applied
  after the node exists and changes on the same node id between states, Retry/Reconnect dispatch,
  Hidden renders no text.
- `ui/theme/AwwalSemanticContrastTest.kt`: `secondaryContainer`/`onSecondaryContainer` ≥ 4.5:1 in
  light and dark (error pair already covered).
- `screenshots/ConnectionStatesScreenshotTest.kt`: `banner-offline-light`, `banner-captive-dark`,
  `banner-gateway-unreachable-light`, `banner-gateway-unreachable-dark-fontscale2`,
  `banner-needs-reconnect-light`, `home-offline-light`, `chat-offline-long-light` (30-message
  conversation scrolled to the end; asserts the banner is displayed).

## Manual verification (physical device)

1. Toggle airplane mode on Home: the Offline banner appears after ~1.5 s; turning it off hides
   it immediately and a single `GET /api/setup/discover` reaches the gateway log.
2. Join a captive-portal Wi-Fi: the banner reads "This Wi-Fi needs sign-in".
3. Stop the local gateway while online: after Retry (or on next foreground) the banner reads
   "Can't reach your gateway" with the host only; Retry re-probes.
4. Revoke the device on the gateway: the banner shows "This phone needs to reconnect";
   Reconnect opens the setup sheet.
5. TalkBack announces each banner state once (polite).

## Known limitations / descoped

- Opening the captive-portal sign-in page from the app (system-dispatched intent) — descoped.
- Metered-network policy — `metered` is captured but not acted on.
- Real handoff / Doze timing — covered by shadows and fakes only.
- When `registerDefaultNetworkCallback` fails (callback limit) the banner relies on the snapshot
  and the gateway probe; it may be stale.

## Deviations from the spec

- `AndroidConnectivityObserver` takes an optional `SharingStarted` (default
  `WhileSubscribed(5_000)`), as the spec allows for testability.
- The regain throttle is a single sequential collector with a timestamp check rather than a
  `Mutex` (equivalent: only one coroutine evaluates the transition).
- The Robolectric tests use `@Config(sdk = [36])` (the only offline Robolectric runtime in this
  environment) instead of `sdk = [34]`; `onBlockedStatusChanged` exists on both.
- The Needs-reconnect supporting text is a new string (`conn_needs_reconnect_detail`) because the
  existing UI had no reusable copy for it; the headline literal moved from `AgentsScreen.kt` to
  `conn_needs_reconnect_title`.
- `ConnectionStatusCoordinator` observes the gateway status from `ChatUiState` (including
  `Checking`, so a stale "Can't reach your gateway" hides while a new probe runs) instead of a
  push-only flow updated from `refreshGatewayConnectionStatus()`, and ignores a gateway `Offline`
  recorded while the network was unusable.
- The Chat banner is pinned above the timeline instead of living in LazyColumn slot 0 (§3): as a
  lazy item it was never composed once the conversation was longer than one screen. Slot 0 stays
  as an empty item.
- Banner texts are cleared from semantics and read through the Surface's armed content
  description (see How it works) so the live region is announced on first appearance.
- The accepted-run network wait was added in this feature (it is listed as a T6-F1 hook in the
  spec) because its test lives in `ChatConnectivityViewModelTest`.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: "Read network state", ConnectivityManager / NetworkCallback
  references, Kotlin flows `callbackFlow`.
- `android-client-shell/README.md`: "Connection resilience" section — banner states, debounce,
  recovery triggers.
- `agents.md` "Required Smoke Checks": "Offline banner on Home/Chat clears on reconnect".

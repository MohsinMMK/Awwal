# Implementation Plan — Awwal Deep Refactor

## Goal
Split both God objects (gateway `server.js` 3142L, Android `ChatViewModel.kt` 1795L), remove dead Google OAuth/Calendar code, deduplicate SSE helpers and network retry loops, unify bridge factories, and backfill critical test gaps — all while preserving gateway route paths and JSON response shapes the Android client depends on.

## Stability Contract (ALL stages)
- Gateway route paths frozen: `/api/chat/stream`, `/api/chat/action`, `/api/agents`, `/api/agents/connect`, `/api/agents/claim`, `/api/audit/events`, `/api/mock-agents/:agentId/*`, `/setup`, `/api/setup/*`, `/admin`, `/`
- SSE frame shape frozen: `data: {"type":"TEXT_FRAME","timestamp":"...","payload":{...}}\n\n`
- Error response shapes frozen per-route: `{ error: "msg" }` for some, `{ success: false, error: "msg" }` for others — do NOT normalize during this refactor
- Android `StreamSourceMode` semantics unchanged: dev=`GATEWAY_WITH_FALLBACK`, staging/prod=`GATEWAY_STRICT`
- Room migrations v2→v6 all preserved intact; `exportSchema=true` stays
- Web console `GET /` stays served (operator-approved it as needed)

---

## Stage 1 — Gateway Dead Code + SSE Dedup (LOW RISK)

### Files to Modify
- `gateway-orchestrator/server.js` — remove dead code, replace duplicate helpers with imports
- `gateway-orchestrator/package.json` — remove `googleapis` dependency

### Files to Create
- `gateway-orchestrator/test/chat-stream.test.js` — tests for `/api/chat/stream` SSE proxy + `/api/chat/action` SDUI routing

### Files to Delete
- None (dead code is inline in server.js, not separate files)

### Ordered Steps

1. **Remove `googleapis` import** (server.js:6)
   - Delete `import { google } from 'googleapis';`
   - Remove from `package.json` dependencies
   - Run `npm install` to update lockfile

2. **Remove dead `db.*` state fields** (server.js:58-62)
   - Delete `bookingConfirmed`, `calendarEventAdded`, `googleCredentials`, `googleDeveloperConfig`, `fetchedEvents` from `db` object
   - Keep: `agents`, `sessions`, `pairingTokens`, `auditEvents`, `setupCodes`

3. **Remove `fetchCalendarEvents` function** (server.js:548-610)
   - Delete entire function body (~70 lines including mock calendar data)

4. **Remove `renderOAuthConsentPage` + `renderOAuthSuccessPage`** (server.js:607-1060)
   - Delete both functions (~420 lines of inline HTML)

5. **Remove Google OAuth routes** (server.js:1221-1296)
   - Delete `app.get('/api/auth/google', ...)`
   - Delete `app.get('/api/auth/google/authorize', ...)`
   - Delete `app.get('/api/auth/google/callback', ...)`

6. **Clean `book_flight` action handler** (server.js:~1989-2090)
   - Remove `db.bookingConfirmed = true` / `db.calendarEventAdded = true` lines
   - Remove `db.googleCredentials` / `db.googleDeveloperConfig` references
   - Remove `google.auth.OAuth2` / `google.calendar` usage
   - Simplify to return only the SDUI card with `detailsStatus = "EVENT_CREATED_SANDBOX"` and `calendarResultText` sandbox string
   - Preserve response JSON shape: `{ success: true, text: "...", updatedUi: { cardId, schema: {...} } }`

7. **Remove `connect_google` action handler** (server.js:~2050-2080)
   - Delete entire `if (action === 'connect_google')` block
   - This action is not referenced by Android client

8. **Remove `[Google Calendar]` and `[Google OAuth]` console.log calls**
   - All tied to removed code above

9. **Dedup SSE helpers** — remove from server.js, import from contract
   - Delete local `sendSSE` (server.js:96) → `import { sendSSE } from './adapters/awwalAgentContract.js'`
   - Delete local `fetchWithTimeout` (server.js:244) → add to same import
   - Delete local `isGreetingPrompt` (server.js:537) → add to same import
   - Also import `sseHeaders` — replace inline header objects at:
     - server.js:1707 (mock agent stream) → `res.writeHead(200, sseHeaders())`
     - server.js:1855 (chat stream) → `res.writeHead(200, sseHeaders())`

10. **Write chat-stream + action tests** (`test/chat-stream.test.js`)
    - Pattern: spawn server like `staging-config.test.js` with `ENABLE_MOCK_AGENTS=true`
    - Test `/api/chat/stream` with `agentId=hermes&prompt=hi` → assert 200, parse SSE frames, assert `TEXT_FRAME` greeting
    - Test `/api/chat/stream` with `prompt=itinerary` → assert `UI_FRAME` with `map_itinerary` schema
    - Test `/api/chat/stream` with unknown agent → assert `THOUGHT_FRAME` with `FAILED` state
    - Test `/api/chat/action` with `action=summarize_email` → assert 200, `success: true`, `updatedUi` present
    - Test `/api/chat/action` with `action=book_flight` → assert 200, `updatedUi.schema.children` contains `status_banner`
    - Test `/api/chat/action` with unknown action → assert 400, `{ error: "Unknown action" }`

### Test Strategy
- **Existing tests that must pass:** `npm test` (all 6 existing files)
- **New tests:** `test/chat-stream.test.js`
- **Verification:** `cd gateway-orchestrator && npm test`
- **Android app check:** Not affected — gateway routes/shapes unchanged

### Risk Callouts
- `book_flight` handler cleanup must preserve exact JSON shape — Android `dispatchAction` parses `updatedUi.schema.children`
- `connect_google` removal: verify Android client never sends `action=connect_google` (scout confirmed it's not in AGENTS.md API surface)
- `sendSSE` in `awwalAgentContract.js:15` is identical to `server.js:96` — verified, safe to dedup

### Commit Message
```
refactor(gateway): remove dead Google OAuth/Calendar, dedup SSE helpers

- Delete fetchCalendarEvents, OAuth routes/pages, googleapis dep (~700 lines)
- Remove dead db.googleCredentials/bookingConfirmed/calendarEventAdded/fetchedEvents
- Simplify book_flight action to sandbox-only (no googleapis calls)
- Remove connect_google action handler (unused by Android client)
- Import sendSSE/fetchWithTimeout/isGreetingPrompt/sseHeaders from awwalAgentContract
- Add chat-stream + chat-action tests
```

### Definition of Done
- `npm test` passes (7 test files)
- `googleapis` removed from `package.json` and lockfile
- `grep -r "googleapis\|google.auth\|google.calendar\|fetchCalendarEvents\|googleCredentials\|googleDeveloperConfig\|bookingConfirmed\|calendarEventAdded\|fetchedEvents" gateway-orchestrator/` returns zero hits
- `grep -r "renderOAuthConsentPage\|renderOAuthSuccessPage\|/api/auth/google" gateway-orchestrator/` returns zero hits
- No duplicate `sendSSE`/`fetchWithTimeout`/`isGreetingPrompt` definitions in server.js

---

## Stage 2 — Gateway Structural Split

### Files to Create
- `gateway-orchestrator/lib/sharedState.js` — exports `db` object, `savePersistentStore`, `loadPersistentStore`, `recordAuditEvent`, `pairingStore` ref
- `gateway-orchestrator/lib/helpers.js` — exports `sanitizeCapabilities`, `sanitizeCommandName`, `sanitizeCommandArgs`, `sanitizeAgentCommands`, `defaultCommandsForAgent`, `redactAuditDetails`, `normalizeBaseUrl`, `buildAbsoluteAgentUrl`, `delay`, `endTextStream`
- `gateway-orchestrator/lib/agentRegistry.js` — exports `seedDevAgents`, `seedBridgeAgents`, `upsertAgent`, `upsertDefaultSession`, `validateAgentManifest`, `sanitizeAgent`, `proxyAgentStream`, `executeLocalCommand`, `createPairingToken`
- `gateway-orchestrator/routes/agents.js` — `export function registerAgentRoutes(app, deps)` — `/api/agents`, `/api/agents/connect`, `/api/agents/:agentId/commands/execute`, `/api/agents/claim`
- `gateway-orchestrator/routes/chat.js` — `export function registerChatRoutes(app, deps)` — `/api/chat/stream`, `/api/chat/action`
- `gateway-orchestrator/routes/vault.js` — `export function registerVaultRoutes(app, deps)` — vault token CRUD
- `gateway-orchestrator/routes/mockAgents.js` — `export function registerMockAgentRoutes(app, deps)` — `/api/mock-agents/:agentId/*` (gated by `config.enableMockAgents`)
- `gateway-orchestrator/routes/webConsole.js` — `export function registerWebConsoleRoute(app, deps)` — `GET /`
- `gateway-orchestrator/views/webConsoleHtml.js` — exports `renderWebConsole()` returning the HTML string
- `gateway-orchestrator/adapters/createOpenAICompatibleBridge.js` — unified bridge factory

### Files to Modify
- `gateway-orchestrator/server.js` — becomes thin bootstrap (~150 lines): app setup, middleware, mount routes, `startGateway()`
- `gateway-orchestrator/adapters/hermesBridge.js` — becomes thin config calling `createOpenAICompatibleBridge`
- `gateway-orchestrator/adapters/openclawBridge.js` — becomes thin config calling `createOpenAICompatibleBridge`
- `gateway-orchestrator/adapters/index.js` — import updated bridge factory
- `gateway-orchestrator/test/agent-bridges.test.js` — update imports if bridge export names change

### Files to Delete
- None (keep hermesBridge.js / openclawBridge.js as thin wrappers for backward compat)

### Ordered Steps

1. **Extract `lib/helpers.js`** — move pure functions from server.js
   - `sanitizeCapabilities`, `sanitizeCommandName`, `sanitizeCommandArgs`, `sanitizeAgentCommands`, `defaultCommandsForAgent`, `redactAuditDetails`, `normalizeBaseUrl`, `buildAbsoluteAgentUrl`, `delay`, `endTextStream`
   - `endTextStream` needs `sendSSE` — import from `awwalAgentContract.js`
   - server.js imports from `./lib/helpers.js`

2. **Extract `lib/sharedState.js`** — move stateful singletons
   - `db` object (after Stage 1 cleanup), `pairingStore`, `savePersistentStore`, `loadPersistentStore`, `recordAuditEvent`
   - `recordAuditEvent` needs `normalizeRemoteAddress` from `requireOperatorPageAccess.js` — import it
   - server.js imports from `./lib/sharedState.js`

3. **Extract `lib/agentRegistry.js`** — move agent management functions
   - `seedDevAgents`, `seedBridgeAgents`, `upsertAgent`, `upsertDefaultSession`, `validateAgentManifest`, `sanitizeAgent` (wrapper), `proxyAgentStream`, `executeLocalCommand`, `createPairingToken`
   - These depend on `db`, `savePersistentStore`, `recordAuditEvent`, helpers — import from `lib/sharedState.js` and `lib/helpers.js`

4. **Extract `routes/agents.js`**
   - `export function registerAgentRoutes(app, deps)` where deps = `{ requireGatewayAuth, requireTrustedOrigin, requireVaultAccess, db, savePersistentStore, recordAuditEvent, seedDevAgents, upsertAgent, upsertDefaultSession, validateAgentManifest, createPairingToken, sanitizeCapabilities, sanitizeAgentCommands, defaultCommandsForAgent, executeLocalCommand, fetchWithTimeout, config }`
   - Move routes: `GET /api/agents`, `POST /api/agents/connect`, `POST /api/agents/claim`, `GET /api/agents/:agentId/commands/execute`, `GET /api/agents/:agentId/commands`
   - **Preserve exact response shapes** — audit each `res.json()` call

5. **Extract `routes/chat.js`**
   - `export function registerChatRoutes(app, deps)` where deps = `{ requireGatewayAuth, chatStreamRateLimiter, db, seedDevAgents, touchSession, proxyAgentStream, sendSSE, endTextStream, fetchWithTimeout, config }`
   - Move routes: `GET /api/chat/stream`, `POST /api/chat/action`
   - **Critical:** `touchSession` helper must be in deps or in `lib/sharedState.js` — currently inline in server.js, move to `lib/sharedState.js`
   - Preserve all action handler response shapes exactly

6. **Extract `routes/vault.js`**
   - `export function registerVaultRoutes(app, deps)` where deps = `{ requireVaultAccess, requireTrustedOrigin, db, savePersistentStore, recordAuditEvent, createPairingToken, sanitizeCapabilities, config }`
   - Move vault token CRUD routes

7. **Extract `routes/mockAgents.js`**
   - `export function registerMockAgentRoutes(app, deps)` where deps = `{ config, db, sendSSE, delay, isGreetingPrompt, endTextStream, executeLocalCommand, defaultCommandsForAgent }`
   - Wrap in `if (config.enableMockAgents) { ... }` inside the function or check before calling
   - Move `mockAgentForRequest` helper into this file
   - Replace inline SSE headers with `sseHeaders()` import

8. **Extract `views/webConsoleHtml.js`**
   - `export function renderWebConsole() { return \`<!DOCTYPE html>...\`; }`
   - Move ~966 lines of inline HTML from server.js
   - `routes/webConsole.js` imports and calls it

9. **Create `adapters/createOpenAICompatibleBridge.js`**
   - Factory function: `export function createOpenAICompatibleBridge(bridgeConfig)`
   - `bridgeConfig` = `{ agentId, name, type, description, capabilities, commands, bridgeKey, upstreamUrl, upstreamKey, requestTimeoutMs, publicBasePath, model, sessionHeaderName, sessionHeaderValuePrefix, parseUpstreamEvent }`
   - `parseUpstreamEvent(eventName, data, sendSSE)` — hook for per-agent SSE parsing
   - Hermes hook: handle `hermes.tool.progress` events → `THOUGHT_FRAME`
   - OpenClaw hook: handle `delta.tool_calls` → `THOUGHT_FRAME`
   - Both: extract `delta.content` → `TEXT_FRAME`
   - Session header: Hermes uses `X-Hermes-Session-Id: session.sessionId`, OpenClaw uses `x-openclaw-session-key: awwal:session.sessionId`
   - Body: Hermes uses `model: 'hermes-agent'`, OpenClaw uses `model: 'openclaw/default'` + `user: 'awwal:session.sessionId'`
   - All other routes (manifest, action, commands/execute, root) are identical — factory handles them

10. **Refactor `hermesBridge.js`** → thin wrapper
    ```js
    import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';
    export function createHermesBridge(config) {
      return createOpenAICompatibleBridge({
        ...config,
        agentId: 'hermes', name: 'Hermes', type: 'hermes',
        description: 'Self-learning Hermes agent connected through the Awwal bridge',
        capabilities: ['chat', 'thoughts', 'tools', 'commands'],
        commands: DEFAULT_COMMANDS, // keep existing
        model: 'hermes-agent',
        sessionHeaderName: 'X-Hermes-Session-Id',
        parseUpstreamEvent(eventName, data, sendSSE) { /* hermes.tool.progress handling */ }
      });
    }
    ```

11. **Refactor `openclawBridge.js`** → thin wrapper (same pattern)
    - `model: 'openclaw/default'`, `sessionHeaderName: 'x-openclaw-session-key'`, `sessionHeaderValuePrefix: 'awwal:'`
    - `parseUpstreamEvent` handles `tool_calls` in delta

12. **Slim down `server.js`** to ~150 lines
    - Imports: express, cors, helmet, config, middleware, route registrars, bridge mount, setup routes
    - App setup + middleware (helmet, cors, json, rate limiter, logging)
    - Mount: `registerAgentRoutes(app, deps)`, `registerChatRoutes(app, deps)`, `registerVaultRoutes(app, deps)`, `registerMockAgentRoutes(app, deps)`, `registerWebConsoleRoute(app, deps)`, `registerMobileSetupRoutes(app, deps)`, `mountAgentBridges(app, config)`
    - `GET /admin` route (keep inline or move to `routes/admin.js`)
    - `startGateway()` bootstrap
    - Build deps object from `lib/sharedState.js` + `lib/agentRegistry.js` + `lib/helpers.js`

13. **Update `test/agent-bridges.test.js`** if export names changed
    - Current imports: `import { createHermesBridge, createOpenclawBridge } from '../adapters/index.js'`
    - Keep these exports — `adapters/index.js` re-exports from thin wrappers

### Test Strategy
- **Existing tests that must pass:** All 7 test files (6 original + chat-stream from Stage 1)
- **No new tests in this stage** — structural refactor, behavior unchanged
- **Verification:** `cd gateway-orchestrator && npm test`
- **Android app check:** `cd android-client-shell && ./gradlew testDevDebug` (unit tests)
- **Manual smoke:** Start gateway, hit `http://localhost:3000/` — web console renders, chat works
- **Route path verification:** `grep -r "app.get\|app.post" gateway-orchestrator/routes/` — verify all paths match original

### Risk Callouts
- **API contract lock:** Every `res.json()` call in extracted routes must produce identical JSON. Before extraction, grep all `res.json(` / `res.status(` calls in server.js and verify post-extraction.
- **`touchSession` function** — currently inline in server.js, must be extracted to `lib/sharedState.js` or passed via deps. Used by both chat routes and mock agent routes.
- **Deps object construction** — `mobileSetupRoutes.js` already uses this pattern with 11 deps. New route modules follow same pattern. Build deps in server.js bootstrap.
- **Bridge SSE parsing** — Hermes handles `event: hermes.tool.progress` (named event), OpenClaw handles `delta.tool_calls` (data field). Factory's `parseUpstreamEvent` hook must receive both `eventName` and `data` params. Test both paths.
- **`requireVaultAccess` middleware** — defined inline in server.js (L131). Must be moved to `middleware/requireVaultAccess.js` or kept in server.js and passed via deps.
- **`requireTrustedOrigin` middleware** — same, inline in server.js. Move to middleware or pass via deps.

### Commit Message
```
refactor(gateway): split server.js into route modules + unified bridge factory

- Extract lib/helpers.js, lib/sharedState.js, lib/agentRegistry.js
- Extract routes/agents.js, routes/chat.js, routes/vault.js, 
  routes/mockAgents.js, routes/webConsole.js
- Move web console HTML to views/webConsoleHtml.js
- Create createOpenAICompatibleBridge factory with per-agent parsing hooks
- Refactor hermesBridge.js + openclawBridge.js to thin config wrappers
- server.js reduced from 3142L to ~150L bootstrap
- All route paths and response shapes preserved
```

### Definition of Done
- `npm test` passes (all 7+ test files)
- `server.js` < 200 lines
- `grep -r "app.get\|app.post" gateway-orchestrator/server.js` shows only `GET /admin` (or none if extracted)
- `hermesBridge.js` + `openclawBridge.js` each < 40 lines
- `createOpenAICompatibleBridge.js` exists and handles both agent configs
- `GET /` still serves web console HTML
- `GET /api/agents` returns same JSON shape
- `GET /api/chat/stream?prompt=hi&agentId=hermes` returns same SSE frames (with mock agents enabled)

---

## Stage 3 — Android Dead Code + Dedup

### Files to Modify
- `android-client-shell/src/main/java/com/universal/messenger/ui/shell/HermesAppShell.kt` — remove `BottomDock`, `WideRail` composables
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt` — remove no-op nav intents, fix `CancellationException` swallow, replace `System.err.println`
- `android-client-shell/src/main/java/com/universal/messenger/MainActivity.kt` — remove `shouldBypassVaultPrompt`, fix dark theme hardcode
- `android-client-shell/src/main/java/com/universal/messenger/network/StreamProcessor.kt` — extract retry helper, remove `useMockStream` param, replace `System.err.println`, remove hardcoded URL
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Theme.kt` — dark theme decision (see below)
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/HermesTokens.kt` — remove `HermesDarkTokens` deprecated redirect

### Files to Create
- `android-client-shell/src/main/java/com/universal/messenger/db/NoOpChatDao.kt` — no-op implementation of `ChatDao` interface
- `android-client-shell/src/test/java/com/universal/messenger/network/StreamProcessorRetryTest.kt` — unit test for retry helper

### Ordered Steps

1. **Remove `BottomDock` + `WideRail`** from `HermesAppShell.kt`
   - Delete `BottomDock` composable (~L1374) and `WideRail` composable (~L1415)
   - Also remove `DockItem` and `RailItem` if only used by those composables
   - Verify no references: `grep -r "BottomDock\|WideRail" android-client-shell/src/`

2. **Remove no-op nav intents** from `ChatViewModel.kt`
   - Delete `ChatIntent.OpenHome`, `OpenAgents`, `OpenVault`, `OpenSettings` from sealed interface (~L147-150)
   - Delete their `when` branches in `handleIntent()` (~L814-817) — they just do `_uiState.update { it.copy() }`
   - **Update `MainActivity.kt`** — the `when (intent)` block after `onIntent` (L91-94) references these intents for navigation. Replace with a separate `onNavigate` callback or keep the `when` but use a different mechanism (e.g., `HermesAppSection` directly from the shell).
   - **Alternative safer approach:** Keep the intent objects but remove them from `ChatIntent` sealed interface. Instead, define a separate `NavigationIntent` sealed interface. `MainActivity` handles navigation via its own `when` on the shell's `onSectionChange` callback (already exists).
   - **Recommended:** Remove from `ChatIntent`, update `MainActivity` to handle navigation via existing `onSectionChange` + `onNavigate` lambda. The shell already has `currentSection` state in `MainActivity`.

3. **Remove `shouldBypassVaultPrompt`** from `MainActivity.kt` (~L258)
   - Delete the function
   - Update `VaultUnlockPolicyTest` to remove override usage — or keep as test-only utility
   - Check: `grep -r "shouldBypassVaultPrompt" android-client-shell/src/`

4. **Dark theme decision: DELETE dark theme code**
   - Rationale: `DarkColorScheme` is defined but `darkTheme = false` is hardcoded. `HermesDarkTokens` is deprecated and redirects to light tokens. Dark theme is not on the roadmap per AGENTS.md. Enabling it would require token work + testing across all screens. Deleting is safer and reduces confusion.
   - Remove `DarkColorScheme` from `Theme.kt` (L10-27)
   - Remove `darkTheme` parameter from `UniversalMessengerTheme` composable
   - Change `MainActivity.kt:82` from `UniversalMessengerTheme(darkTheme = false)` to `UniversalMessengerTheme()`
   - Remove `HermesDarkTokens` from `HermesTokens.kt:114`
   - Update preview composables that pass `darkTheme = false` — just remove the param

5. **Extract `retryGatewayUrls` helper** in `StreamProcessor.kt`
   - Add private suspend function:
     ```kotlin
     private suspend fun <T> retryGatewayUrls(
         urlProvider: () -> List<String>,
         block: suspend (String) -> T
     ): T {
         var lastError: Throwable? = null
         for (url in urlProvider()) {
             try { return block(url) } catch (e: Throwable) {
                 if (e is kotlinx.coroutines.CancellationException) throw e
                 lastError = e
             }
         }
         throw lastError ?: IllegalStateException("All gateway URLs failed.")
     }
     ```
   - Refactor all 13 network methods to use this helper
   - Each method becomes ~5 lines instead of ~15-30
   - Preserve exact exception behavior — `CancellationException` must always rethrow

6. **Remove `useMockStream` param** from `StreamProcessor.kt` (~L155)
   - Currently `selectedMode` checks `useMockStream` first, then `streamMode`
   - Replace with: `streamMode` param only. Callers that need `LOCAL_MOCK` pass `StreamSourceMode.LOCAL_MOCK` directly.
   - Update `ChatViewModel.kt` constructor — remove `usesMockStreamFallback` param if it maps to `useMockStream`
   - Update `ChatViewModelFactory` in `MainActivity.kt` — remove the param
   - **Check:** `grep -r "useMockStream" android-client-shell/src/` for all references
   - **Caution:** `usesMockStreamFallback` in `ChatUiState` is used by UI to show fallback indicators. If it's read by composables, keep the state field but derive it from `streamMode == GATEWAY_WITH_FALLBACK` instead.

7. **Eliminate `chatDao != null` dual paths** — create `NoOpChatDao.kt`
   - Implement `ChatDao` interface with no-op stubs: `getMessages` returns `emptyFlow()`, `getThoughts` returns `emptyFlow()`, `getAgents` returns `emptyFlow()`, `getSessionsForAgent` returns `emptyFlow()`, `getInboxSummaries` returns `emptyFlow()`, all suspend inserts/updates/deletes are no-ops
   - Change `ChatViewModel` constructor: `chatDao: ChatDao? = null` → `chatDao: ChatDao = NoOpChatDao`
   - Replace all 13 `if (chatDao != null) { ... } else { ... }` with direct `chatDao.*` calls
   - In mock/no-persistence mode, operations silently no-op — same behavior as the `else` branches
   - **Verify:** The `else` branches in current code are either no-ops or set error state. NoOpChatDao + flow collection will produce `emptyList()` which UI handles. Check each else branch for non-trivial behavior.

8. **Replace `System.err.println`** with `android.util.Log`
   - `StreamProcessor.kt:223` → `Log.w("StreamProcessor", "Gateway health probe failed: ${lastError.message}")`
   - `StreamProcessor.kt:439` → `Log.e("StreamProcessor", ...)`
   - `StreamProcessor.kt:622` → `Log.e("StreamProcessor", ...)`
   - `ChatViewModel.kt:1152` → `Log.e("ChatViewModel", ...)`

9. **Remove hardcoded `awwal.khanect.com` fallback** (StreamProcessor.kt:260)
   - In `redeemSetupCode()`, remove `add("https://awwal.khanect.com")` from the URL list
   - URLs come from `gatewayBaseHint` + `candidateGatewayUrls()` only
   - If no hint and no candidates → throws, which is correct behavior

10. **Fix `CancellationException` swallow** in `ChatViewModel.kt:~1270`
    - In `executeSlashCommand` catch block: `catch (e: Exception)` → add `if (e is CancellationException) throw e`
    - Pattern: `catch (e: Exception) { if (e is CancellationException) throw e; ... }`

### Test Strategy
- **Existing tests that must pass:** `./gradlew testDevDebug`
- **New tests:** `StreamProcessorRetryTest.kt` — test retry helper with mock URLs, success on first, success on second after failure, all fail → throws last error, `CancellationException` rethrown
- **Verification:** `cd android-client-shell && ./gradlew testDevDebug`
- **Android app check:** `./gradlew assembleDevDebug` — builds successfully, no compile errors from removed references

### Risk Callouts
- **No-op nav intents removal** — `MainActivity.kt:91-94` `when` block references `ChatIntent.OpenHome` etc. Must update simultaneously. If any other file references these intents, compilation fails. Run `grep -r "OpenHome\|OpenAgents\|OpenVault\|OpenSettings" android-client-shell/src/` first.
- **`NoOpChatDao` approach** — some `else` branches may set `_uiState.update { it.copy(error = "...") }` for error feedback. NoOpChatDao silently succeeds. Need to audit each of the 13 sites: if the `else` branch shows an error message, the NoOp approach changes behavior. In that case, keep a check: `if (chatDao is NoOpChatDao) { _uiState.update { it.copy(error = "...") } }` or better, check `usesMockStreamFallback` state.
- **`useMockStream` removal** — `ChatUiState.usesMockStreamFallback` may be read by UI composables. Audit: `grep -r "usesMockStreamFallback" android-client-shell/src/main/java/com/universal/messenger/ui/`
- **Dark theme deletion** — `isSystemInDarkTheme()` import in Theme.kt becomes unused. Remove it. Preview composables may break if they pass `darkTheme` param.
- **`StreamProcessor` constructor change** — `ChatViewModelFactory` in `MainActivity.kt` constructs `StreamProcessor` with `useMockStream` param. Must update simultaneously.

### Commit Message
```
refactor(android): remove dead code, dedup retry loops, eliminate chatDao null checks

- Remove BottomDock, WideRail, no-op nav intents, shouldBypassVaultPrompt
- Delete dead dark theme code (DarkColorScheme, HermesDarkTokens)
- Extract retryGatewayUrls helper (13 copy-paste loops → 1)
- Remove redundant useMockStream param (streamMode only)
- Introduce NoOpChatDao, eliminate 13 chatDao!=null dual paths
- Replace System.err.println with android.util.Log
- Remove hardcoded awwal.khanect.com fallback URL
- Fix CancellationException swallow in slash command catch
```

### Definition of Done
- `./gradlew testDevDebug` passes
- `./gradlew assembleDevDebug` builds
- `grep -r "BottomDock\|WideRail\|shouldBypassVaultPrompt\|HermesDarkTokens\|DarkColorScheme\|useMockStream\b" android-client-shell/src/main/` returns zero hits (test files may still reference for transitional purposes)
- `grep -r "chatDao != null\|chatDao == null" android-client-shell/src/main/java/com/universal/messenger/viewmodel/` returns zero hits
- `grep -r "System.err.println" android-client-shell/src/main/` returns zero hits
- `grep -r "awwal.khanect.com" android-client-shell/src/main/` returns zero hits (except BuildConfig-generated)
- `NoOpChatDao.kt` exists and implements `ChatDao` interface

---

## Stage 4 — Android Structural Split

### Files to Create
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatInteractor.kt` — chat streaming, message persistence, delivery status, mock OCR
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/SessionInteractor.kt` — session CRUD, pin/archive, inbox summaries, collection jobs
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/AgentInteractor.kt` — agent registry, connect/claim, health refresh, Hermes one-tap
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/VaultInteractor.kt` — vault unlock/lock, pairing token CRUD
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/GatewayInteractor.kt` — gateway URL/key updates, connection status, setup discover, connection bundle/link parsing, onboarding
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatStateHolders.kt` — split `ChatUiState` into `ChatStreamState`, `SessionState`, `AgentState`, `VaultState`, `GatewayState`
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatIntents.kt` — split `ChatIntent` into `ChatStreamIntent`, `SessionIntent`, `AgentIntent`, `VaultIntent`, `GatewayIntent` sealed interfaces
- `android-client-shell/src/main/java/com/universal/messenger/ui/shell/HomeInboxScreen.kt` — `HomeInboxScreen`, `SummaryRow`, `HomeChatPlaceholder`, `formatInboxTime`
- `android-client-shell/src/main/java/com/universal/messenger/ui/shell/AgentsScreen.kt` — `AgentsScreen`, `AgentHealthCard`, helper functions (`defaultAgentEndpoint`, `buildClaimCommand`, `buildAwwalConnectionJson`, `escapeJsonValue`, `parseCapabilities`, `toggleCapability`, `formatAgentCheckedAt`, `isLocalGateway`)
- `android-client-shell/src/main/java/com/universal/messenger/ui/shell/VaultScreen.kt` — `VaultScreen`, `TokenDetailCard`
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatOverlays.kt` — extracted overlay composables (session management, action approval, delete session, command palette, agent picker)
- `android-client-shell/src/main/java/com/universal/messenger/network/GatewayAuthStateFlow.kt` — or modify `GatewayAuthProvider.kt` in place
- `android-client-shell/src/androidTest/java/com/universal/messenger/db/Migration4To5Test.kt` — Room migration 4→5 test
- `android-client-shell/src/androidTest/java/com/universal/messenger/db/Migration5To6Test.kt` — Room migration 5→6 test
- `android-client-shell/src/androidTest/java/com/universal/messenger/prefs/KeystoreSecretStoreTest.kt` — instrumented encrypt/decrypt roundtrip
- `android-client-shell/src/test/java/com/universal/messenger/network/GatewaySseStreamSourceTest.kt` — SSE parsing unit test

### Files to Modify
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt` — becomes thin orchestrator (~300 lines): holds interactors, delegates intents
- `android-client-shell/src/main/java/com/universal/messenger/ui/shell/HermesAppShell.kt` — keeps only `HermesAppShell`, `HomeAdaptiveScaffold`; imports extracted screens
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt` — imports overlay composables from `ChatOverlays.kt`
- `android-client-shell/src/main/java/com/universal/messenger/network/GatewayAuthProvider.kt` — `@Volatile var apiKey` → `private val _apiKey = MutableStateFlow(""); val apiKey: StateFlow<String> = _apiKey.asStateFlow(); fun setApiKey(key: String) { _apiKey.value = key }`
- `android-client-shell/src/main/java/com/universal/messenger/network/GatewayHttpClientFactory.kt` — read `apiKey` from `StateFlow` instead of volatile var; use `apiProvider.apiKey.value` in DefaultRequest config
- `android-client-shell/src/main/java/com/universal/messenger/MainActivity.kt` — update `GatewayAuthProvider` usage (`.apiKey =` → `.setApiKey()`)

### Ordered Steps

1. **Split `ChatUiState`** into per-domain state holders
   - `ChatStreamState`: messages, activeThoughts, activeGenerativeUi, streamingText, streamingState, isLoading, error, thoughtDisplayMode, pendingActionApproval
   - `SessionState`: activeAgentId, activeSessionId, availableSessions, inboxSummaries, inboxSearchQuery, inboxFilter, pendingShareText, pendingShareAttachment
   - `AgentState`: availableAgents, activeAgentCommands
   - `VaultState`: vaultUnlocked, vaultPairingTokens, lastGeneratedPairingToken
   - `GatewayState`: gatewayBaseUrl, defaultGatewayBaseUrl, gatewayApiKey, defaultGatewayApiKey, gatewayConnectionStatus, usesMockStreamFallback, showOnboarding, onboardingCompleted, setupHermesReady, setupDiscover, setupDiscoverError, auditEvents, auditLogLoading, auditLogError
   - `ChatUiState` becomes a wrapper: `data class ChatUiState(val stream: ChatStreamState, val session: SessionState, val agent: AgentState, val vault: VaultState, val gateway: GatewayState)`
   - **Backward compat:** Expose property delegates on `ChatUiState` for smooth migration: `val messages get() = stream.messages` etc. This lets existing UI code work during incremental migration.
   - **Risk:** 37 fields across 5 holders. UI reads via `uiState.value.messages` etc. — the delegate approach preserves this.

2. **Split `ChatIntent`** into per-domain sealed interfaces
   - `ChatStreamIntent`: SendMessage, ExecuteSlashCommand, RequestActionApproval, ExecuteUiAction, ApprovePendingAction, RejectPendingAction, RetryMessage, RetryFailedMessages, DeleteMessage, CancelStreaming, SetThoughtDisplayMode, ApplySharedContent, ClearPendingShare
   - `SessionIntent`: SwitchAgent, OpenChat, StartNewSession, RenameSession, DeleteSession, SetInboxSearchQuery, SetInboxFilter, SetSessionPinned, SetSessionArchived
   - `AgentIntent`: RegisterAgent, ConnectAgent, RefreshAgentHealth, RemoveAgent
   - `VaultIntent`: UnlockVault, LockVault, GeneratePairingToken, RevokePairingToken, UpdatePairingToken, RegeneratePairingToken, ClearGeneratedPairingToken
   - `GatewayIntent`: UpdateGatewayBaseUrl, UpdateGatewayApiKey, UpdateGatewayCredentials, ResetGatewayBaseUrl, ResetGatewayApiKey, RefreshGatewayConnectionStatus, RefreshAuditEvents, ConnectHermesOneTap, ApplyConnectionBundle, ApplyConnectionLink, CompleteOnboarding, ShowOnboarding, DismissOnboarding
   - **`ChatIntent` becomes a type alias:** `typealias ChatIntent = Any` or a sealed interface wrapping all: `sealed interface ChatIntent` with sub-interfaces. For backward compat with `handleIntent(intent: ChatIntent)`, use `when` that dispatches to interactor based on type.
   - **Update `MainActivity.kt`** — `onIntent` callback type changes. Shell's `onIntent` lambda must accept the unified type.

3. **Extract `ChatInteractor`**
   - Dependencies: `StreamProcessor`, `ChatDao`, `viewModelScope`, `_uiState`
   - Methods: `startAgentTask()`, `executeSlashCommand()`, `dispatchAction()`, `requestActionApproval()`, `approvePendingAction()`, `rejectPendingAction()`, `retryMessage()`, `retryFailedMessages()`, `deleteMessage()`, `cancelStreaming()`, `applySharedContent()`, `clearPendingShare()`
   - Holds: `streamingJob`, `streamingRunId`
   - Uses `NoOpChatDao` from Stage 3 — no null checks needed

4. **Extract `SessionInteractor`**
   - Dependencies: `ChatDao`, `viewModelScope`, `_uiState`
   - Methods: `switchAgent()`, `startNewSession()`, `renameSession()`, `deleteSession()`, `setSessionPinned()`, `setSessionArchived()`, `observeMessagesAndThoughts()`, `observeInboxSummaries()`, `observeAvailableAgents()`
   - Holds: `messageCollectionJob`, `thoughtCollectionJob`, `sessionCollectionJob`, `inboxCollectionJob`

5. **Extract `AgentInteractor`**
   - Dependencies: `StreamProcessor`, `ChatDao`, `viewModelScope`, `_uiState`
   - Methods: `registerAgent()`, `connectAgent()`, `refreshAgentHealth()`, `removeAgent()`, `connectHermesOneTap()`

6. **Extract `VaultInteractor`**
   - Dependencies: `StreamProcessor`, `viewModelScope`, `_uiState`
   - Methods: `loadPairingTokens()`, `generatePairingToken()`, `revokePairingToken()`, `updatePairingToken()`, `regeneratePairingToken()`

7. **Extract `GatewayInteractor`**
   - Dependencies: `StreamProcessor`, `GatewayAuthProvider`, `GatewayPreferences`, `viewModelScope`, `_uiState`
   - Methods: `updateGatewayBaseUrl()`, `updateGatewayApiKey()`, `updateGatewayCredentials()`, `resetGatewayBaseUrl()`, `resetGatewayApiKey()`, `refreshGatewayConnectionStatus()`, `refreshAuditEvents()`, `refreshSetupDiscover()`, `applyConnectionBundle()`, `applyConnectionLink()`, `completeOnboarding()`, `showOnboarding()`, `dismissOnboarding()`
   - Init logic: preferences collection, gateway auth provider sync

8. **Refactor `ChatViewModel`** to thin orchestrator
   - Constructor: same params (for backward compat with `ChatViewModelFactory`)
   - Creates interactors in `init` block
   - `handleIntent()` becomes ~50 lines: `when (intent) { is ChatStreamIntent -> chatInteractor.handle(intent); is SessionIntent -> sessionInteractor.handle(intent); ... }`
   - Each interactor has a `handle(intent: SealedIntent)` method with its own `when` block

9. **Convert `GatewayAuthProvider`** to `StateFlow`
   - Replace `@Volatile var apiKey` with `MutableStateFlow`
   - Add `val apiKeyFlow: StateFlow<String>` public read
   - Add `fun setApiKey(key: String)` 
   - Keep backward-compat `var apiKey: String` with getter/setter delegating to flow (deprecated) for smooth migration
   - Update `GatewayHttpClientFactory` to install an interceptor that reads `apiKeyFlow.value` on each request
   - Update `ChatViewModel` writes from `gatewayAuthProvider.apiKey =` to `gatewayAuthProvider.setApiKey()`

10. **Split `HermesAppShell.kt`** → separate files
    - `HomeInboxScreen.kt`: `HomeInboxScreen`, `SummaryRow`, `HomeChatPlaceholder`, `formatInboxTime`, inbox filter logic
    - `AgentsScreen.kt`: `AgentsScreen`, `AgentHealthCard`, all agent helper functions
    - `VaultScreen.kt`: `VaultScreen`, `TokenDetailCard`
    - `HermesAppShell.kt` keeps: `HermesAppShell`, `HomeAdaptiveScaffold` + imports the extracted screens

11. **Extract `ChatIntegrationRoute.kt` overlays** → `ChatOverlays.kt`
    - Extract: session management dialog, action approval dialog, delete session confirmation, command palette sheet, agent picker sheet
    - Each becomes a standalone `@Composable` function
    - `ChatIntegrationRoute.kt` imports and calls them in its `overlay` lambda

12. **Add Room migration tests 4→5 and 5→6**
    - `Migration4To5Test.kt`: Create DB at v4, insert chat_messages row, run `MIGRATION_4_5`, verify `deliveryStatus`/`retryCount`/`clientRequestId` columns exist with defaults
    - `Migration5To6Test.kt`: Create DB at v5, insert agent_sessions row, run `MIGRATION_5_6`, verify `pinned`/`archived` columns exist with default 0
    - Pattern: follow existing `UniversalMessengerDatabaseMigrationTest.kt`

13. **Add `GatewaySseStreamSource` test**
    - Unit test using `MockKtor` or fake `HttpClient` that returns SSE data
    - Test: parse `TEXT_FRAME`, `THOUGHT_FRAME`, `UI_FRAME` from gateway SSE
    - Test: fallback to `MockStreamSource` when gateway fails (non-strict mode)
    - Test: strict mode throws on gateway failure

14. **Add `KeystoreSecretStore` instrumented test**
    - Requires `@RunWith(AndroidJUnit4::class)` — uses Android Keystore
    - Test: encrypt → decrypt roundtrip produces original value
    - Test: different keys produce different ciphertexts
    - Test: legacy `EncryptedSharedPreferences` migration path (if testable)

### Test Strategy
- **Existing tests that must pass:** `./gradlew testDevDebug`
- **New unit tests:** `GatewaySseStreamSourceTest.kt`
- **New instrumented tests:** `Migration4To5Test.kt`, `Migration5To6Test.kt`, `KeystoreSecretStoreTest.kt`
- **Existing tests to update:** `ChatViewModelSessionTest.kt` (657 lines) — may need updates if `ChatUiState` field paths change. Use the delegate property approach to minimize breakage.
- **Verification:** `./gradlew testDevDebug && ./gradlew assembleDevDebug`
- **Instrumented tests:** `./gradlew connectedDevDebugAndroidTest` (requires emulator/device)
- **Android app check:** Install on emulator, verify chat streaming, inbox, agents, vault, settings all work

### Risk Callouts
- **`ChatUiState` split is highest risk** — 37 fields, 108 `_uiState.update` calls. Delegate properties on wrapper `ChatUiState` reduce blast radius but add complexity. Alternative: keep `ChatUiState` flat but have interactors update specific fields. This is less clean but safer. **Recommend: keep flat `ChatUiState`, have interactors receive `_uiState` reference and update fields directly. Split state holders deferred to future PR if needed.**
- **`ChatIntent` split** — `MainActivity.kt` `when` block and `HermesAppShell` `onIntent` callback reference specific intent types. All sealed sub-interfaces must be importable from the same package for smooth migration.
- **Interactor extraction order** — `ChatInteractor` depends on `SessionInteractor` (session switching before streaming). Define interactors as inner classes of `ChatViewModel` initially to share `_uiState` and `viewModelScope` access. Extract to separate files but keep as inner classes or pass `_uiState` + `viewModelScope` via constructor.
- **`GatewayAuthProvider` StateFlow** — `GatewayHttpClientFactory` reads `apiKey` in DefaultRequest config which runs once at client creation. Must switch to per-request interceptor reading `apiKeyFlow.value`. Test with credential change mid-session.
- **`ChatViewModelSessionTest.kt`** — 657 lines testing session logic. If `ChatUiState` stays flat with delegate properties, tests should pass unchanged. If state is split, tests need `uiState.value.session.activeAgentId` instead of `uiState.value.activeAgentId` — many changes.
- **Room migration tests** — require `MigrationTestHelper` + instrumented test runner. Must run on emulator/device.
- **`ChatIntegrationRoute.kt` overlay extraction** — overlays reference `uiState` fields and dispatch intents. Extracted composables must receive these via params.

### Commit Message
```
refactor(android): split ChatViewModel into interactors, split HermesAppShell, fix auth race

- Extract ChatInteractor, SessionInteractor, AgentInteractor, VaultInteractor, GatewayInteractor
- Split ChatIntent into per-domain sealed interfaces
- Split HermesAppShell.kt → HomeInboxScreen.kt, AgentsScreen.kt, VaultScreen.kt
- Extract ChatIntegrationRoute overlays → ChatOverlays.kt
- Convert GatewayAuthProvider volatile var → StateFlow
- ChatViewModel reduced from 1795L to ~300L orchestrator
- Add Room migration tests 4→5, 5→6
- Add GatewaySseStreamSource SSE parsing test
- Add KeystoreSecretStore instrumented test
```

### Definition of Done
- `./gradlew testDevDebug` passes
- `./gradlew assembleDevDebug` builds
- `ChatViewModel.kt` < 400 lines
- `HermesAppShell.kt` < 400 lines
- 5 interactor files exist in `viewmodel/` package
- 3 extracted screen files exist in `ui/shell/`
- `ChatOverlays.kt` exists in `ui/chat/`
- `GatewayAuthProvider` uses `StateFlow`, no `@Volatile var`
- Migration test files exist in `src/androidTest/`
- `GatewaySseStreamSourceTest.kt` exists in `src/test/`
- Chat streaming works on emulator (manual smoke)
- Inbox, agents, vault, settings screens all render (manual smoke)

---

## Dependencies Between Stages

```
Stage 1 (gateway dead code + dedup)
  └─→ Stage 2 (gateway structural split) — depends on cleaned server.js
        └─→ Stage 3 (android dead code + dedup) — independent of gateway, but run after Stage 2 for clean separation
              └─→ Stage 4 (android structural split) — depends on NoOpChatDao + retry helper from Stage 3
```

Stage 3 can technically run in parallel with Stage 2 (different codebases). But sequential is safer for review.

---

## Resolved Decisions (operator-approved 2026-07-02)

1. **Dark theme: ENABLE.** Operator chose to turn dark mode ON for users. Stage 3 scope expands: design dark color tokens for every screen, test all screens in dark mode, update preview composables to render both. Remove `darkTheme = false` hardcode in `MainActivity.kt:82`. Keep `DarkColorScheme` + build out `HermesDarkTokens` properly.

2. **`NoOpChatDao` behavior:** Interactors check `streamMode` to decide error feedback (not the DAO). DAO silently no-ops; interactor surfaces errors when in mock/no-persistence mode where the old `else` branches did.

3. **Migrations:** Keep all migrations v2→v6 for all flavors. No `fallbackToDestructiveMigration`.

4. **Min SDK 26:** Do NOT raise. Keep `@Suppress("DEPRECATION")` annotations for parcelable extras + legacy `EncryptedSharedPreferences` migration code.

5. **Postgres store: NOT used in production.** VPS confirmed: `DATABASE_URL` not set in `/etc/awwal/gateway.env`, no awwal postgres container, fileStore is the production store. **Postgres parity tests deferred.** Stage 2 does not add store interface tests.

6. **`ChatUiState` split: FULL split.** Operator chose to split the 37-field state into 5 per-domain state holders (`ChatStreamState`, `SessionState`, `AgentState`, `VaultState`, `GatewayState`). Accept higher blast radius on `ChatViewModelSessionTest.kt` (657 lines) — update field paths to `uiState.value.session.activeAgentId` etc.

7. **Bridge factory: future-proof.** Design `createOpenAICompatibleBridge(config)` to support future agent types (Aether etc.) via config + parsing hooks. Only wire Hermes + OpenClaw now, but factory must not need redesign to add a third.
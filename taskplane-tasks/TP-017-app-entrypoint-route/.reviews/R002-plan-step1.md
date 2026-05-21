# Plan Review R002 — Step 1: Wire app entrypoint

Verdict: **Approved with small guardrails**

## Findings

1. **Prior blockers addressed.**
   STATUS now names local `ViewModelProvider.Factory`, `chatDao = null`, `UniversalMessengerTheme`, `collectAsState()`, preview preservation, no backend requirement. Good minimal scope.

2. **StreamProcessor construction still needs exact mode.**
   Implementation should pass `streamMode = StreamSourceMode.LOCAL_MOCK` or `useMockStream = true`. Do not rely on gateway URL or strict mode.

3. **Keep factory outside recomposition churn.**
   Prefer `by viewModels { factory }` in `ComponentActivity`, or `remember { factory }` if using composable `viewModel()`. Avoid creating `HttpClient` / `Json` each recomposition.

4. **Manifest must be minimal launcher only.**
   Need `.MainActivity`, `MAIN`/`LAUNCHER`, `android:exported="true"`, package/namespace `com.universal.messenger`. No permissions, services, providers, `Application`, or Hilt annotations.

5. **Preview path should remain untouched unless compile forces import fix.**
   `ChatIntegrationRoute` already owns local mock attachment state and fallback agents, so runtime can call it directly. Do not move preview fixtures into runtime.

## Required implementation shape

- Add `MainActivity : ComponentActivity`.
- Root content:
  - `UniversalMessengerTheme { ... }`
  - `val uiState by viewModel.uiState.collectAsState()`
  - `ChatIntegrationRoute(uiState, viewModel::handleIntent, Modifier.fillMaxSize())`
- Factory creates:
  - `StreamProcessor(HttpClient(OkHttp) { install(SSE); install(ContentNegotiation) { json(json) } }, json, streamMode = StreamSourceMode.LOCAL_MOCK)`
  - `ChatViewModel(streamProcessor, chatDao = null)`
- Add launcher manifest.

## Step 1 approval conditions

Proceed to code. Reject implementation if it adds Hilt app setup, Room bootstrap, auth/OCR permissions, gateway dependency, or lifecycle-compose dependency solely for this step.

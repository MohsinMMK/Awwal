# Plan Review R001 — Step 1: Wire app entrypoint

Verdict: **Needs plan tightening before code**

## Findings

1. **No concrete wiring design in STATUS.**
   Step says add MainActivity/manifest, but omits how `ChatViewModel` dependencies are created. Risk: no-arg `viewModel()` compile fail because `ChatViewModel(StreamProcessor, ChatDao?)` has required constructor.

2. **Avoid Hilt path unless full app setup added.**
   Gradle has Hilt plugin, but no `Application`/manifest/Hilt module in scope. `@AndroidEntryPoint` plan would expand blast radius. Use local `ViewModelProvider.Factory` or manual factory.

3. **Dependency trap: `collectAsStateWithLifecycle`.**
   Build file lacks `androidx.lifecycle:lifecycle-runtime-compose`. Plan should use `collectAsState()` or add dependency intentionally. Minimal scope favors `collectAsState()`.

4. **Backend must stay optional.**
   Entrypoint should construct `StreamProcessor` in `LOCAL_MOCK` default mode. Do not require gateway, auth, OCR, permissions, or Room bootstrap for launch.

5. **Manifest details needed.**
   Add `android-client-shell/src/main/AndroidManifest.xml` with `.MainActivity`, `MAIN`/`LAUNCHER`, `android:exported="true"`. Keep namespace package consistent: `com.universal.messenger`.

6. **Preview preservation explicit.**
   Prefer no changes to `ChatScreenPreview.kt` unless needed. `MainActivity` should import/use `ChatIntegrationRoute` directly, not move preview-only fixtures into runtime.

## Recommended Step 1 plan

- Create `MainActivity : ComponentActivity`.
- In `setContent`, wrap root in `UniversalMessengerTheme`.
- Create `Json` and `HttpClient(OkHttp)` with SSE/content-negotiation only if needed by `StreamProcessor` constructor.
- Provide `ChatViewModel` through small `ViewModelProvider.Factory`, with `chatDao = null` and default mock stream mode.
- Collect `uiState` via `collectAsState()`.
- Render:
  `ChatIntegrationRoute(uiState = uiState, onIntent = viewModel::handleIntent, modifier = Modifier.fillMaxSize())`
- Add minimal manifest launcher activity.
- Do not introduce Hilt/Application/Room/auth/OCR permissions in this step.

## Required after code

- Update `taskplane-tasks/CONTEXT.md` with entrypoint status.
- Run `./test.sh`; Android build only if scaffold exists.

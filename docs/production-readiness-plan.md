# Awwal Production Readiness

Current status for the Android app and gateway.

## Ready In The App

| Area | Current state |
| --- | --- |
| Single Android package | `com.universal.messenger` |
| Gateway setup | QR, paste link, deep link, manual Settings fallback |
| Gateway secrets | User-entered `GATEWAY_API_KEY` stored with Android Keystore; baked keys are trusted-operator APKs only |
| Hermes connection | Gateway-managed Add Hermes flow |
| Home | Search, filters, pin/archive rows, centered empty state |
| Navigation | Material 3 Expressive dock on compact top-level windows, `NavigationSuiteScaffold` on larger windows, adaptive inbox/detail Chat; dock hidden in Chat |
| Theme and motion | Root branded `MaterialExpressiveTheme`, semantic light/dark roles, standard `MotionScheme`, app-owned expressive wrappers |
| Chat | SSE streaming, command palette, tap/long-press message actions, actionable prompt suggestions |
| Attachments | Photo Picker, SAF, Sharesheet, voice UI; connected uploads are capability-gated through the gateway (see attachment contract); unsupported paths fail visibly without mock OCR success |
| Persistence | Room timelines, sessions, delivery status, inbox summaries |
| Retry | WorkManager retry for failed messages |
| Notifications | Local notification channels |
| QR scanner | CameraX + ML Kit |
| Settings | Gateway health, diagnostics export, audit events, Production Readiness Hub |
| Gateway | Setup APIs, audit API, admin console, agent registry, Hermes bridge; setup codes are in-memory only in staging/production |
| Release signing pipeline | Tag `v*` → signed `assembleRelease` APK → GitHub Release (`android-release.yml`). Configure Actions secrets once (see APK release flow) |

## Not Present Yet

| Area | Required before shipping broadly |
| --- | --- |
| Durable audit retention | Database-backed retention policy |
| Push notifications | FCM project, device token store, backend send policy |
| Crash reporting | Firebase/Crashlytics config and secrets |
| Accessibility device pass | TalkBack, switch access, 200% font scale, light/dark contrast, and runtime-resize verification on representative phones/tablets |
| Store distribution | Play track/app listing/release process |

## Verification Commands

```bash
cd gateway-orchestrator && npm test
```

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug --no-daemon
./gradlew assembleRelease --no-daemon
# Production CI path (requires keystore.properties or AWWAL_RELEASE_* env):
./gradlew assembleRelease -Pawwal.gateway.url=https://awwal.khanect.com -Pawwal.requireReleaseSigning=true --no-daemon
```

```bash
export GATEWAY_API_KEY=your-local-or-vps-key
./test.sh
```

## Official References

- Android app signing: https://developer.android.com/studio/publish/app-signing
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- CameraX: https://developer.android.com/media/camera/camerax
- ML Kit barcode scanning: https://developers.google.com/ml-kit/vision/barcode-scanning/android
- WorkManager: https://developer.android.com/topic/libraries/architecture/workmanager
- Android notifications: https://developer.android.com/training/notify-user/build-notification
- Photo Picker: https://developer.android.com/training/data-storage/shared/photopicker
- Storage Access Framework: https://developer.android.com/training/data-storage/shared/documents-files
- Sharesheet: https://developer.android.com/training/sharing/send
- Room migrations: https://developer.android.com/training/data-storage/room/migrating-db-versions
- Compose Material 3: https://developer.android.com/develop/ui/compose/designsystems/material3
- MaterialExpressiveTheme API: https://developer.android.com/reference/kotlin/androidx/compose/material3/MaterialExpressiveTheme.composable
- Adaptive navigation: https://developer.android.com/develop/adaptive-apps/guides/build-adaptive-navigation
- Compose accessibility defaults: https://developer.android.com/develop/ui/compose/accessibility/api-defaults
- Compose testing: https://developer.android.com/develop/ui/compose/testing
- Express security: https://expressjs.com/en/advanced/best-practice-security.html
- GitHub Actions Gradle: https://docs.github.com/en/actions/use-cases-and-examples/building-and-testing/building-and-testing-java-with-gradle

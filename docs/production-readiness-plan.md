# Awwal Production Readiness

Current status for the Android app and gateway.

## Ready In The App

| Area | Current state |
| --- | --- |
| Single Android package | `com.universal.messenger` |
| Gateway setup | Account sign-in, one-command VPS installation and automatic pairing; QR/paste/manual are Advanced local recovery |
| Gateway secrets | Per-phone device token stored with Android Keystore; `GATEWAY_API_KEY` is operator/recovery and temporary 1.0.25 compatibility only |
| Hermes connection | Gateway-managed Add Hermes flow |
| Home | Search, filters, pin/archive rows, centered empty state |
| Navigation | One `NavigationSuiteScaffold` (short navigation bar on compact, rail on larger windows) around the `NavHost`, adaptive inbox/detail Chat; navigation hidden in Chat |
| Theme and motion | Root branded `MaterialExpressiveTheme` with expressive default shapes/type, semantic light/dark color roles, expressive `MotionScheme`, Material Symbols icons |
| Chat | SSE streaming (POST JSON body), agent command sheet, tap/long-press message actions, actionable prompt suggestions |
| Attachments | Photo Picker, SAF, Sharesheet, voice UI; connected uploads are capability-gated through the gateway (see attachment contract); unsupported paths fail visibly without mock OCR success |
| Persistence | Room timelines, sessions, delivery status, inbox summaries |
| Retry | WorkManager retry for failed messages |
| Notifications | Local notification channels |
| QR scanner | CameraX + ML Kit |
| Settings | Gateway and connection check, connected phones, notifications, widget previews, voice, appearance (theme, dynamic color), Advanced (System status, diagnostics export, gateway activity/audit, Vault pairing), About and update check |
| Gateway | Scoped-device setup APIs, audit API, admin console, agent registry and Hermes bridge; local recovery codes are hashed and single-use |
| Release signing pipeline | Tag `v*` → signed `assembleRelease` APK → GitHub Release (`android-release.yml`). Configure Actions secrets once (see APK release flow) |

## Not Present Yet

| Area | Required before shipping broadly |
| --- | --- |
| Durable audit retention | Database-backed retention policy |
| Push notifications | FCM project, device token store, backend send policy |
| Crash reporting | Firebase/Crashlytics config and secrets |
| Accessibility device pass | TalkBack, switch access, 200% font scale, light/dark contrast, and runtime-resize verification on representative phones/tablets |
| Store distribution | Play track/app listing/release process |
| In-app update distribution | Public `awwal-releases` release, Pages feed, `updates.awwal.khanect.com` DNS and enforced HTTPS |
| Container signature enforcement | Canonical `khanect-vps-infra` deploy must resolve image tags to digests and verify Cosign GitHub Actions identity before pull/deploy |

## Verification Commands

```bash
cd gateway-orchestrator && npm test
```

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug --no-daemon
./gradlew assembleRelease --no-daemon
# Production CI path (requires keystore.properties or AWWAL_RELEASE_* env):
./gradlew assembleRelease \
  -Pawwal.gateway.url=https://awwal.khanect.com \
  -Pawwal.cloud.url=https://cloud.awwal.khanect.com \
  -Pawwal.cloud.googleWebClientId="$AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID" \
  -Pawwal.requireReleaseSigning=true \
  --no-daemon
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

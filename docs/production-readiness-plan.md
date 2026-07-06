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
| Navigation | Material 3 Expressive floating dock on Home/Agents/Settings; hidden in Chat |
| Chat | SSE streaming, command palette, long-press message actions |
| Attachments | Photo Picker, SAF, Sharesheet, voice UI; OCR/file previews are local/mock only and no backend upload route exists yet |
| Persistence | Room timelines, sessions, delivery status, inbox summaries |
| Retry | WorkManager retry for failed messages |
| Notifications | Local notification channels |
| QR scanner | CameraX + ML Kit |
| Settings | Gateway health, diagnostics export, audit events, Production Readiness Hub |
| Gateway | Setup APIs, audit API, admin console, agent registry, Hermes bridge; setup codes are in-memory only in staging/production |

## Not Present Yet

| Area | Required before shipping broadly |
| --- | --- |
| Release signing | Real keystore, CI secrets, and signed release APK output |
| Durable audit retention | Database-backed retention policy |
| Push notifications | FCM project, device token store, backend send policy |
| Crash reporting | Firebase/Crashlytics config and secrets |
| Store distribution | Play track/app listing/release process |

## Verification Commands

```bash
cd gateway-orchestrator && npm test
```

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug --no-daemon
./gradlew assembleRelease --no-daemon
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
- Compose testing: https://developer.android.com/develop/ui/compose/testing
- Express security: https://expressjs.com/en/advanced/best-practice-security.html
- GitHub Actions Gradle: https://docs.github.com/en/actions/use-cases-and-examples/building-and-testing/building-and-testing-java-with-gradle

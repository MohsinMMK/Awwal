# Awwal Production Readiness Plan

Forward-looking roadmap. For operator workflows and architecture, see [`agents.md`](../agents.md).

## Implementation status (2026-07)

| Item | Status |
| --- | --- |
| QR setup scanner (CameraX + ML Kit) | Done |
| Message delivery status + WorkManager retry | Done |
| Action approval sheet | Done |
| Session rename / delete | Done |
| Diagnostics export (Settings) | Done |
| Gateway audit API + Settings list + `/admin` console | Done (250-event cap) |
| Production Readiness Hub (26-feature map in Settings) | Done |
| Gateway discover health card (Settings + onboarding step 2) | Done |
| Keystore / biometric gateway key encryption | Done |
| Photo Picker, SAF, Sharesheet | Done |
| Local notifications | Done |
| FCM / Crashlytics | Skipped (free-only profile) |
| Long-press message menu (copy/retry/delete) | Done |
| Inbox search, pin, archive | Done |
| Command palette (manifest args) | Done |
| Adaptive tablet width polish | Done |
| Pin/archive/search/export (conversation export) | Done (share conversation) |
| Durable audit retention, push registration, release signing | Not started |

Official docs consulted/indexed before implementation:

- Android CameraX: https://developer.android.com/media/camera/camerax
- ML Kit barcode scanning: https://developers.google.com/ml-kit/vision/barcode-scanning/android
- Android biometric auth: https://developer.android.com/identity/sign-in/biometric-auth
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- AndroidX Security: https://developer.android.com/jetpack/androidx/releases/security
- DataStore: https://developer.android.com/topic/libraries/architecture/datastore
- WorkManager: https://developer.android.com/topic/libraries/architecture/workmanager
- Android notifications: https://developer.android.com/training/notify-user/build-notification
- FCM Android: https://firebase.google.com/docs/cloud-messaging/android/client
- Crashlytics Android: https://firebase.google.com/docs/crashlytics/get-started?platform=android
- Compose accessibility: https://developer.android.com/develop/ui/compose/accessibility
- Compose adaptive layouts: https://developer.android.com/develop/ui/compose/layouts/adaptive
- Activity Result APIs: https://developer.android.com/training/basics/intents/result
- Photo Picker: https://developer.android.com/training/data-storage/shared/photopicker
- Storage Access Framework: https://developer.android.com/training/data-storage/shared/documents-files
- Android Sharesheet: https://developer.android.com/training/sharing/send
- Room migrations: https://developer.android.com/training/data-storage/room/migrating-db-versions
- Compose navigation/testing/Material 3: https://developer.android.com/develop/ui/compose/navigation, https://developer.android.com/develop/ui/compose/testing, https://developer.android.com/develop/ui/compose/designsystems/material3
- Runtime permissions: https://developer.android.com/training/permissions/requesting
- Express security best practices: https://expressjs.com/en/advanced/best-practice-security.html
- GitHub Actions Gradle: https://docs.github.com/en/actions/use-cases-and-examples/building-and-testing/building-and-testing-java-with-gradle

## Phasing

### Phase 0 — local, safe, no external secrets
1. Add an in-app Production Readiness Hub in Settings. It maps all 26 production features to current app state, shows what is ready, what needs setup, and routes user to the correct guided view.
2. Add message/action/session scaffolding that does not require Firebase, Google services, or a release keystore.
3. Add backend audit/health scaffolding behind gateway auth.
4. Keep staging/prod strict: no mock data, no hardcoded Hermes-only copy except bridge labels.

### Phase 1 — Android platform integrations
- QR scanner: Activity Result + Camera permission + CameraX/ML Kit.
- Secure secrets: Android Keystore/biometric-backed encryption for gateway and per-agent keys.
- Offline queue: Room message status + WorkManager retry.
- Attachments/share: Photo Picker, SAF, Android Sharesheet receive/send.
- Notifications: local channels first; FCM after Firebase project config exists.
- Crash reports: Crashlytics after `google-services.json` and Gradle plugin/secrets exist.

### Phase 2 — product interactions
- Agent health/details screen.
- Conversation rename/pin/archive/delete/search/export.
- Long-press message menu.
- Action approval sheet with per-agent permission scopes.
- Command palette with manifest-driven command args.
- Adaptive tablet/foldable layout and accessibility polish.

### Phase 3 — backend and ops
- Durable audit log with retention.
- Rate limit/quota responses surfaced in Android.
- Push notification registration and approval/completion events.
- Admin console parity.
- Stable staging/prod signing, release tracks, and CI emulator smoke.

## Boundaries

- Do not commit or publish APK unless explicitly requested.
- Firebase/Crashlytics/FCM cannot be fully enabled without Firebase project files and secrets.
- Stable signing cannot be completed without release keystore/CI secrets.
- Production push notifications require backend device-token storage and operator policy decisions.

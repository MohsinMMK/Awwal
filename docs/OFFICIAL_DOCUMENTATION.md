# Official Documentation Index

## Platform, languages, and builds

- [Android SDK — min 26, compile/target 37](https://developer.android.com/tools/releases/platforms)
- [Android API reference](https://developer.android.com/reference)
- [Android app architecture](https://developer.android.com/topic/architecture)
- [Android App Links and Digital Asset Links](https://developer.android.com/training/app-links/configure-assetlinks)
- [Test and troubleshoot Android App Links](https://developer.android.com/training/app-links/troubleshoot)
- [Unsafe deep-link handling](https://developer.android.com/privacy-and-security/risks/unsafe-use-of-deeplinks)
- [`PackageInstaller.SessionParams`](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams)
- [Kotlin 2.4.21 documentation](https://kotlinlang.org/docs/home.html)
- [Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html)
- [Java 17 documentation](https://docs.oracle.com/en/java/javase/17/)
- [Gradle 9.8.2 user manual](https://docs.gradle.org/9.8.2/userguide/userguide.html)
- [Gradle dependency-management best practices](https://docs.gradle.org/current/userguide/best_practices_dependencies.html)
- [Gradle version catalogs](https://docs.gradle.org/current/userguide/version_catalogs.html)
- [Android Gradle Plugin 9.5.0](https://developer.android.com/build/releases/agp-9-5-0-release-notes)
- [Android Gradle Plugin and Gradle compatibility](https://developer.android.com/build/releases/about-agp)
- [Kotlin Symbol Processing 2.3.13](https://github.com/google/ksp/releases/tag/2.3.13)
- [Kotlin Symbol Processing overview](https://kotlinlang.org/docs/ksp-overview.html)
- [Kotlin Compose compiler plugin](https://kotlinlang.org/docs/compose-compiler-migration-guide.html)
- [Kotlin serialization plugin](https://kotlinlang.org/docs/serialization.html)
- [Gradle configuration cache](https://docs.gradle.org/current/userguide/configuration_cache.html) and [build cache](https://docs.gradle.org/current/userguide/build_cache.html) — enabled in `gradle.properties`
- [Optimize your Android build speed](https://developer.android.com/build/optimize-your-build)
- [Android R8 optimization and keep rules](https://developer.android.com/topic/performance/app-optimization/keep-rules-overview)

## Android application and UI libraries

- [Jetpack Compose BOM 2026.09.00 mapping](https://developer.android.com/develop/ui/compose/bom/bom-mapping)
- [Jetpack Compose documentation](https://developer.android.com/develop/ui/compose/documentation)
- [Jetpack Compose architecture](https://developer.android.com/develop/ui/compose/architecture)
- [Jetpack Compose performance](https://developer.android.com/develop/ui/compose/performance/bestpractices)
- [Jetpack Compose accessibility](https://developer.android.com/develop/ui/compose/accessibility)
- [AndroidX Core 1.19.1](https://developer.android.com/jetpack/androidx/releases/core)
- [AndroidX Lifecycle 2.11.0](https://developer.android.com/jetpack/androidx/releases/lifecycle)
- [AndroidX Activity 1.13.0](https://developer.android.com/jetpack/androidx/releases/activity)
- [AndroidX Navigation 2.10.2](https://developer.android.com/jetpack/androidx/releases/navigation)
- [Navigation with Compose](https://developer.android.com/develop/ui/compose/navigation)
- [AndroidX Fragment 1.9.1](https://developer.android.com/jetpack/androidx/releases/fragment)
- [AndroidX Biometric 1.1.0](https://developer.android.com/jetpack/androidx/releases/biometric)
- [Biometric authentication](https://developer.android.com/identity/sign-in/biometric-auth)
- [AndroidX DataStore 1.3.0](https://developer.android.com/jetpack/androidx/releases/datastore)
- [Preferences DataStore guide](https://developer.android.com/topic/libraries/architecture/datastore)
- [AndroidX Security Crypto 1.1.0 — deprecated APIs retained only for legacy migration](https://developer.android.com/reference/androidx/security/crypto/package-summary)
- [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [AndroidX Credentials 1.7.0-alpha03](https://developer.android.com/jetpack/androidx/releases/credentials)
- [Credential Manager with Sign in with Google](https://developer.android.com/identity/sign-in/credential-manager-siwg)
- [Google ID library 1.2.1](https://developers.google.com/identity/android-credential-manager/android/reference/com/google/android/libraries/identity/googleid/package-summary)
- [CameraX 1.6.2](https://developer.android.com/jetpack/androidx/releases/camera)
- [CameraX guide](https://developer.android.com/media/camera/camerax)
- [ML Kit barcode scanning 17.3.0](https://developers.google.com/ml-kit/vision/barcode-scanning/android)
- [Material 3 1.5.0-beta02](https://developer.android.com/jetpack/androidx/releases/compose-material3) — `material3` and `material3-adaptive-navigation-suite` are pinned together in `gradle/libs.versions.toml`
- [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3)
- Awwal's surface-by-surface application of these references: [`material3-expressive-ui-guide.md`](material3-expressive-ui-guide.md)
- [Material 3 components in Compose](https://developer.android.com/develop/ui/compose/components)
- [Material Design 3 component guidelines](https://m3.material.io/components)
- [Material 3 Expressive API index and `MaterialExpressiveTheme`](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary)
- [`MotionScheme`](https://developer.android.com/reference/kotlin/androidx/compose/material3/MotionScheme)
- [`SegmentedListItem` and `ListItemDefaults.segmentedShapes`](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) — grouped inbox and command lists
- [`ShortNavigationBar`](https://developer.android.com/reference/kotlin/androidx/compose/material3/ShortNavigationBar.composable) — selected by `NavigationSuiteScaffold` on compact windows
- [Material Symbols (Rounded) vector drawables](https://fonts.google.com/icons) — replaces the unmaintained `material-icons-extended` artifact ([Compose icons guidance](https://developer.android.com/develop/ui/compose/graphics/images/material))
- [`LoadingIndicator`](https://developer.android.com/reference/kotlin/androidx/compose/material3/LoadingIndicator.composable)
- [Buttons](https://developer.android.com/develop/ui/compose/components/button)
- [Floating action buttons](https://developer.android.com/develop/ui/compose/components/fab)
- [Icon buttons](https://developer.android.com/develop/ui/compose/components/icon-button)
- [Segmented buttons](https://developer.android.com/develop/ui/compose/components/segmented-button)
- [Badges](https://developer.android.com/develop/ui/compose/components/badges)
- [Tooltips](https://developer.android.com/develop/ui/compose/components/tooltip)
- [Cards](https://developer.android.com/develop/ui/compose/components/card)
- [Carousels](https://developer.android.com/develop/ui/compose/components/carousel)
- [Chips](https://developer.android.com/develop/ui/compose/components/chip)
- [App bars](https://developer.android.com/develop/ui/compose/components/app-bars)
- [Navigation bars](https://developer.android.com/develop/ui/compose/components/navigation-bar)
- [Navigation drawers](https://developer.android.com/develop/ui/compose/components/drawer)
- [Navigation rails](https://developer.android.com/develop/ui/compose/components/navigation-rail)
- [Tabs](https://developer.android.com/develop/ui/compose/components/tabs)
- [Menus](https://developer.android.com/develop/ui/compose/components/menu)
- [Dialogs](https://developer.android.com/develop/ui/compose/components/dialog)
- [Bottom sheets](https://developer.android.com/develop/ui/compose/components/bottom-sheets)
- [Progress indicators](https://developer.android.com/develop/ui/compose/components/progress)
- [Snackbars](https://developer.android.com/develop/ui/compose/components/snackbar)
- [Dividers](https://developer.android.com/develop/ui/compose/components/divider)
- [Scaffold](https://developer.android.com/develop/ui/compose/components/scaffold)
- [Text fields and user input](https://developer.android.com/develop/ui/compose/text/user-input)
- [Text and typography](https://developer.android.com/develop/ui/compose/text/style-text)
- [Search bars](https://developer.android.com/develop/ui/compose/components/search-bar)
- [Checkboxes](https://developer.android.com/develop/ui/compose/components/checkbox)
- [Radio buttons](https://developer.android.com/develop/ui/compose/components/radio-button)
- [Sliders](https://developer.android.com/develop/ui/compose/components/slider)
- [Switches](https://developer.android.com/develop/ui/compose/components/switch)
- [Date pickers](https://developer.android.com/develop/ui/compose/components/datepickers)
- [Time pickers](https://developer.android.com/develop/ui/compose/components/time-pickers)
- [Button groups](https://developer.android.com/develop/ui/compose/components/button-group) — connected `ToggleButton` groups, the Expressive successor to segmented buttons
- [Loading indicator](https://developer.android.com/develop/ui/compose/components/loading-indicator)
- [Pull to refresh](https://developer.android.com/develop/ui/compose/components/pull-to-refresh) — `AwwalPullToRefreshBox`
- [Floating toolbar](https://developer.android.com/develop/ui/compose/components/floating-toolbar)
- [FAB menu](https://developer.android.com/develop/ui/compose/components/fab-menu)
- [Material insets (edge-to-edge)](https://developer.android.com/develop/ui/compose/system/material-insets) — inset ownership map in [`material3-expressive-ui-guide.md`](material3-expressive-ui-guide.md)
- [Compose accessibility API defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults) — 48dp targets, heading semantics
- [Lists and grids](https://developer.android.com/develop/ui/compose/lists)
- [`ListItem`](https://developer.android.com/reference/kotlin/androidx/compose/material3/ListItem.composable)
- [Material 3 adaptive 1.3.0](https://developer.android.com/jetpack/androidx/releases/compose-material3-adaptive)
- [Adaptive layouts](https://developer.android.com/develop/ui/compose/layouts/adaptive)
- [`NavigationSuiteScaffold`](https://developer.android.com/develop/adaptive-apps/guides/build-adaptive-navigation) — one scaffold wraps the app `NavHost`; `NavigationSuiteScaffoldState` hides it in Chat
- [`ListDetailPaneScaffold` and `AnimatedPane`](https://developer.android.com/develop/adaptive-apps/guides/list-detail)

### Compose UI used by the 1.2.0 features

- State-based text fields (`TextField(state)`, `TextFieldState`, `InputTransformation`; see "Text fields and user input" above) and [migrating to state-based text fields](https://developer.android.com/develop/ui/compose/text/migrate-state-based): the composer and Markdown toolbar edits (T2-F3)
- [`HorizontalFloatingToolbar`](https://developer.android.com/reference/kotlin/androidx/compose/material3/HorizontalFloatingToolbar.composable) and [MDC Floating toolbar guidance](https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/FloatingToolbar.md): the formatting toolbar (T2-F3)
- [`AnnotatedString.Builder`](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/AnnotatedString.Builder) (`withBulletList`, `LinkAnnotation`), [paragraph styling](https://developer.android.com/develop/ui/compose/text/style-paragraph) and [text user interactions (`SelectionContainer`, links)](https://developer.android.com/develop/ui/compose/text/user-interactions): Markdown rendering (T3-F1)
- [`AppBarWithSearch`](https://developer.android.com/reference/kotlin/androidx/compose/material3/AppBarWithSearch.composable): in-conversation search (T3-F3)
- [Pull to refresh](https://developer.android.com/develop/ui/compose/components/pull-to-refresh) and [`PullToRefreshDefaults` (Expressive `LoadingIndicator`)](https://developer.android.com/reference/kotlin/androidx/compose/material3/pulltorefresh/PullToRefreshDefaults): Home, Agents and System status (T5-F2, T5-F5)
- [Swipe to dismiss (`SwipeToDismissBox`)](https://developer.android.com/develop/ui/compose/touch-input/user-interactions/swipe-to-dismiss): inbox swipe actions (T5-F1)
- [Compose semantics (custom actions, `stateDescription`, live regions, `paneTitle`, `heading`, traversal)](https://developer.android.com/develop/ui/compose/accessibility/semantics): accessibility of every 1.2.0 surface
- [Compose accessibility delegate source](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/platform/AndroidComposeViewAccessibilityDelegateCompat.android.kt) and [`SemanticsOwner` source](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/semantics/SemanticsOwner.kt): when live-region events fire (T6-F2, T6-F3)
- [`Modifier.contentReceiver`](https://developer.android.com/reference/kotlin/androidx/compose/foundation/content/contentReceiver.modifier), [Compose copy and paste](https://developer.android.com/develop/ui/compose/touch-input/copy-and-paste) and [Receive rich content](https://developer.android.com/develop/ui/views/receive-rich-content): keyboard images, paste and drag-and-drop (T2-F4)
- [Dynamic colors](https://developer.android.com/develop/ui/views/theming/dynamic-colors), [Dark theme (in-app theme change)](https://developer.android.com/develop/ui/views/theming/darktheme), [`UiModeManager.setApplicationNightMode`](https://developer.android.com/reference/android/app/UiModeManager#setApplicationNightMode(int)), [`SystemBarStyle`](https://developer.android.com/reference/androidx/activity/SystemBarStyle) and [edge-to-edge](https://developer.android.com/develop/ui/views/layout/edge-to-edge): Appearance settings (T5-F4)
- [ViewModel overview](https://developer.android.com/topic/libraries/architecture/viewmodel): no Activity/Context references in ViewModels (T5-F4)
- [Type-safe Navigation Compose](https://developer.android.com/guide/navigation/design/type-safety): the `SystemStatus` route (T5-F5)
- [Navigation deep links (back stack, `singleTop` + `onNewIntent`)](https://developer.android.com/guide/navigation/design/deep-link): notification, shortcut and widget launch routing (T4)
- [MDC Loading indicator guidance](https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/LoadingIndicator.md): the reconnecting run row (T6-F1)
- [MDC Snackbar guidance](https://github.com/material-components/material-components-android/blob/master/docs/components/Snackbar.md): one Snackbar at a time, Undo, and why the connection banner is not a Snackbar (T5-F1, T6-F3)
- [Material Symbols Android XML source](https://github.com/google/material-design-icons/tree/master/symbols/android) (`symbols/android/<name>/materialsymbolsrounded/<name>_24px.xml`): source of the `res/drawable/ic_*.xml` icons
- [AndroidX Glance 1.2.0 release notes](https://developer.android.com/jetpack/androidx/releases/glance) — `glance-appwidget` and `glance-material3`, pinned in `gradle/libs.versions.toml` (T4-F3)
- Glance guides: [create an app widget](https://developer.android.com/develop/ui/compose/glance/create-app-widget), [manage and update `GlanceAppWidget`](https://developer.android.com/develop/ui/compose/glance/glance-app-widget), [user interaction](https://developer.android.com/develop/ui/compose/glance/user-interaction), [theme](https://developer.android.com/develop/ui/compose/glance/theme), [build UI](https://developer.android.com/develop/ui/compose/glance/build-ui), [error handling](https://developer.android.com/develop/ui/compose/glance/error-handling) and [widget quality guidelines](https://developer.android.com/design/ui/mobile/guides/widgets/widget_quality_guide)

## Android platform integrations

- [About conversations](https://developer.android.com/develop/ui/views/notifications/conversations), [Create a notification (`MessagingStyle`, direct reply)](https://developer.android.com/develop/ui/views/notifications/build-notification), [Notification channels](https://developer.android.com/develop/ui/views/notifications/channels), [Notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission) and [notification design guidance](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications): conversation notifications (T4-F1)
- [Android 12 behavior changes (PendingIntent mutability, notification trampolines, `exported`)](https://developer.android.com/about/versions/12/behavior-changes-12) and [Broadcasts (`exported="false"`, `goAsync`)](https://developer.android.com/develop/background-work/background-tasks/broadcasts): `ConversationActionReceiver` (T4-F1)
- [Create shortcuts](https://developer.android.com/develop/ui/views/launch/shortcuts/creating-shortcuts), [shortcut best practices](https://developer.android.com/develop/ui/views/launch/shortcuts/best-practices) and [Direct Share targets](https://developer.android.com/develop/ui/compose/sharing/direct-share-targets): launcher, pinned and sharing shortcuts (T4-F2)
- [`SpeechRecognizer`](https://developer.android.com/reference/android/speech/SpeechRecognizer) and [`RecognizerIntent`](https://developer.android.com/reference/android/speech/RecognizerIntent): voice dictation (T2-F1)
- [`TextToSpeech`](https://developer.android.com/reference/android/speech/tts/TextToSpeech), [`UtteranceProgressListener`](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener), [Audio focus](https://developer.android.com/media/optimize/audio-focus) and [`AudioAttributes`](https://developer.android.com/reference/android/media/AudioAttributes): Read aloud and voice mode (T2-F2)
- [Request runtime permissions](https://developer.android.com/training/permissions/requesting), [Explain access to more sensitive information](https://developer.android.com/training/permissions/explaining-access) and [`<uses-feature>`](https://developer.android.com/guide/topics/manifest/uses-feature-element): in-context `RECORD_AUDIO` request; microphone not required (T2-F1)
- [Read network state](https://developer.android.com/develop/connectivity/network-ops/reading-network-state), [`ConnectivityManager.registerDefaultNetworkCallback`](https://developer.android.com/reference/android/net/ConnectivityManager#registerDefaultNetworkCallback(android.net.ConnectivityManager.NetworkCallback)) and [`ConnectivityManager.NetworkCallback`](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback): connectivity banner and stream reconnect on network change (T6-F1, T6-F3)
- [Kotlin flows on Android (`callbackFlow`, `stateIn`)](https://developer.android.com/kotlin/flow): the connectivity observer (T6-F3)

## Android networking, concurrency, persistence, and background work

- [Ktor Client 3.6.1](https://ktor.io/docs/client-create-and-configure.html)
- [Ktor Client engines and OkHttp](https://ktor.io/docs/client-engines.html)
- [Ktor Client content negotiation and JSON serialization](https://ktor.io/docs/client-serialization.html)
- [Ktor Client server-sent events](https://ktor.io/docs/client-server-sent-events.html) and the [Ktor 3.6.1 SSE plugin sources](https://raw.githubusercontent.com/ktorio/ktor/3.6.1/ktor-client/ktor-client-core/common/src/io/ktor/client/plugins/sse/): `Last-Event-ID` reconnect behavior (T6-F1)
- [Ktor Client request retry](https://ktor.io/docs/client-request-retry.html) and the [3.6.1 `HttpRequestRetry` source](https://raw.githubusercontent.com/ktorio/ktor/3.6.1/ktor-client/ktor-client-core/common/src/io/ktor/client/plugins/HttpRequestRetry.kt): automatic GET retry on short `Retry-After` waits (T6-F2)
- [Ktor Client response validation](https://ktor.io/docs/client-response-validation.html): `expectSuccess` and `ResponseException.response` error mapping (T3-F2, T5)
- [Kotlinx Serialization JSON 1.12.0](https://github.com/Kotlin/kotlinx.serialization/blob/v1.12.0/docs/serialization-guide.md)
- [Kotlinx Coroutines 1.11.0](https://kotlinlang.org/docs/coroutines-guide.html)
- [AndroidX WorkManager 2.12.0](https://developer.android.com/jetpack/androidx/releases/work)
- [WorkManager guide](https://developer.android.com/topic/libraries/architecture/workmanager)
- [WorkManager: define work (retry, backoff, initial delay, constraints)](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) and [`ListenableWorker`](https://developer.android.com/reference/androidx/work/ListenableWorker): the `AgentRetryWorker` cooldown gate (T6-F2, T6-F3)
- [Room: accessing data (`@Query` UPDATE/DELETE, `@Transaction`)](https://developer.android.com/training/data-storage/room/accessing-data): rewind truncation (T3-F2)
- [AndroidX Room 2.8.5](https://developer.android.com/jetpack/androidx/releases/room)
- [Room guide](https://developer.android.com/training/data-storage/room)
- [Room migrations](https://developer.android.com/training/data-storage/room/migrating-db-versions)
- [SQLite documentation](https://www.sqlite.org/docs.html)
- [Android app data and file storage](https://developer.android.com/training/data-storage)
- [Android Storage Access Framework](https://developer.android.com/guide/topics/providers/document-provider)

## Android testing and performance

- [JUnit 4.13.2](https://junit.org/junit4/)
- [Kotlin Coroutines Test 1.11.0](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-test/)
- [AndroidX Test](https://developer.android.com/jetpack/androidx/releases/test)
- [AndroidX Test Core 1.7.0, Runner 1.7.0, and JUnit 1.3.0](https://developer.android.com/jetpack/androidx/releases/test)
- [Espresso 3.7.0](https://developer.android.com/training/testing/espresso)
- [UI Automator 2.4.0](https://developer.android.com/training/testing/other-components/ui-automator)
- [Compose UI testing](https://developer.android.com/develop/ui/compose/testing)
- [Robolectric 4.17](https://robolectric.org/) — JVM unit, Compose and screenshot tests (`src/test/`)
- AndroidX WorkManager testing 2.12.0 (`work-testing`, same release line as WorkManager above): [worker implementation tests](https://developer.android.com/develop/background-work/background-tasks/testing/persistent/worker-impl) and [integration tests](https://developer.android.com/develop/background-work/background-tasks/testing/persistent/integration-testing) (T4-F1, T6-F2)
- [Test Glance UI (`glance-appwidget-testing` 1.2.0)](https://developer.android.com/develop/ui/compose/glance/testing) (T4-F3)
- [Navigation testing 2.10.2](https://developer.android.com/guide/navigation/testing)
- [Baseline Profile Gradle plugin 1.5.0](https://developer.android.com/topic/performance/baselineprofiles/configure-baselineprofiles)
- [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview)
- [Macrobenchmark 1.5.0](https://developer.android.com/jetpack/androidx/releases/benchmark)
- [Macrobenchmark guide](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)

## Node.js services and direct libraries

- [Node.js 26 API](https://nodejs.org/docs/latest-v26.x/api/)
- [Node.js ECMAScript modules](https://nodejs.org/docs/latest-v26.x/api/esm.html)
- [Node.js file system API](https://nodejs.org/docs/latest-v26.x/api/fs.html)
- [Node.js Fetch API](https://nodejs.org/docs/latest-v26.x/api/globals.html#fetch)
- [Node.js test runner](https://nodejs.org/docs/latest-v26.x/api/test.html)
- [Node.js `node:events`](https://nodejs.org/docs/latest-v26.x/api/events.html): the gateway event bus (stream frames, run completion, audit) shared by webhooks and plugins (T1-F1, T1-F2, T1-F3)
- [Node.js `node:net` (`BlockList`)](https://nodejs.org/docs/latest-v26.x/api/net.html), [`node:dns` (`lookup` with `all:true`)](https://nodejs.org/docs/latest-v26.x/api/dns.html) and [`node:http` request options (`lookup`, `agent`, `signal`)](https://nodejs.org/docs/latest-v26.x/api/http.html): SSRF-guarded webhook egress (T1-F2)
- [Node.js `node:process`](https://nodejs.org/docs/latest-v26.x/api/process.html): `process.version` in system status (T1-F5)
- [npm CLI](https://docs.npmjs.com/cli/)
- [Express 5.3.0](https://expressjs.com/en/5x/api.html)
- [Express 5 migration](https://expressjs.com/en/guide/migrating-5.html)
- [Express production security](https://expressjs.com/en/advanced/best-practice-security.html)
- [Express production reliability and performance](https://expressjs.com/en/advanced/best-practice-performance.html)
- [Express graceful shutdown](https://expressjs.com/en/advanced/healthcheck-graceful-shutdown.html) — probes stay separate from the `/api/system/status` read model (T1-F5)
- [Express writing middleware](https://expressjs.com/en/guide/writing-middleware.html): plugin order equals load order (T1-F3)
- [Express error handling](https://expressjs.com/en/guide/error-handling.html): rewind route status mapping (T3-F2)
- [Fastify Hooks](https://fastify.dev/docs/latest/Reference/Hooks/) and [Fastify Plugins](https://fastify.dev/docs/latest/Reference/Plugins/) — design precedent only for the plugin lifecycle hooks; Fastify is **not** a dependency (T1-F3)
- [CORS 2.8.6](https://expressjs.com/en/resources/middleware/cors.html) — `exposedHeaders` for `Retry-After`, `RateLimit*`, `Awwal-Stream-Id`, `Awwal-Resume-Status`
- [Cookie Parser 1.4.7](https://expressjs.com/en/resources/middleware/cookie-parser.html)
- [Express Rate Limit 8.7.3](https://express-rate-limit.mintlify.app/overview) and its [configuration reference](https://express-rate-limit.mintlify.app/reference/configuration) (`standardHeaders: 'draft-8'`, `identifier`, `ipKeyGenerator`, `handler`) (T1-F4)
- [Helmet 8.3.0](https://helmetjs.github.io/)
- [node-postgres 8.23.1](https://node-postgres.com/)
- [node-postgres pooling](https://node-postgres.com/features/pooling)
- [ws 8.23.1](https://github.com/websockets/ws/blob/8.23.1/README.md)
- [Google Auth Library for Node.js 11.3.2](https://cloud.google.com/nodejs/docs/reference/google-auth-library/latest)
- [Google ID-token verification](https://developers.google.com/identity/sign-in/android/backend-auth)
- [jose 6.2.15](https://github.com/panva/jose/blob/v6.2.15/docs/README.md)
- [Nodemailer 10.3.1](https://nodemailer.com/)
- [Nodemailer SMTP](https://nodemailer.com/smtp)
- [QRCode 1.5.4](https://github.com/soldair/node-qrcode/tree/v1.5.4)

## Storage and host file systems

- [PostgreSQL 17 documentation — Gateway CI](https://www.postgresql.org/docs/17/)
- [PostgreSQL 16 documentation — production-aligned Cloud CI](https://www.postgresql.org/docs/16/)
- [PostgreSQL JSON types](https://www.postgresql.org/docs/17/datatype-json.html)
- [PostgreSQL transactions](https://www.postgresql.org/docs/17/tutorial-transactions.html)
- [Docker volumes](https://docs.docker.com/engine/storage/volumes/)
- [Docker bind mounts](https://docs.docker.com/engine/storage/bind-mounts/)
- [Filesystem Hierarchy Standard](https://refspecs.linuxfoundation.org/fhs.shtml)
- [Alpine Linux documentation](https://docs.alpinelinux.org/)
- [systemd service units](https://www.freedesktop.org/software/systemd/man/latest/systemd.service.html)

## Protocols and security formats

- [HTTP semantics — RFC 9110](https://www.rfc-editor.org/rfc/rfc9110) — including [§10.2.3 `Retry-After`](https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3), [§15.6.4 503](https://www.rfc-editor.org/rfc/rfc9110#section-15.6.4), §15.5.10 409 and §9.2.2 idempotent methods
- [Additional HTTP status codes — RFC 6585 §4 (429)](https://www.rfc-editor.org/rfc/rfc6585#section-4)
- [IETF RateLimit header fields draft](https://datatracker.ietf.org/doc/draft-ietf-httpapi-ratelimit-headers/) — gateway sends draft-8 fields via express-rate-limit; the Android parser follows draft-11 (T1-F4, T6-F2)
- [Structured Field Values — RFC 9651](https://www.rfc-editor.org/rfc/rfc9651.html): `RateLimit` list and parameter parsing (T6-F2)
- [IETF Idempotency-Key header draft](https://datatracker.ietf.org/doc/html/draft-ietf-httpapi-idempotency-key-header): `clientRequestId` reuse rules and `422` on a changed payload (T1-F1)
- [Server-sent events — HTML standard](https://html.spec.whatwg.org/multipage/server-sent-events.html) — `id:`, `retry:`, `Last-Event-ID`, `204` stops reconnection, keepalive comments (T1-F1, T6-F1)
- [MDN: Using server-sent events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events/Using_server-sent_events)
- [Standard Webhooks](https://www.standardwebhooks.com/), its [specification](https://github.com/standard-webhooks/standard-webhooks/blob/main/spec/standard-webhooks.md) and the [reference JavaScript library](https://github.com/standard-webhooks/standard-webhooks/blob/main/libraries/javascript/src/index.ts) (secret decoding, signing, known-answer test vector) (T1-F2)
- [OWASP Server-Side Request Forgery Prevention Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html): webhook egress rules (T1-F2)
- [OpenAPI Specification 3.2.0](https://spec.openapis.org/oas/v3.2.0.html) (`itemSchema` for `text/event-stream`, root `webhooks`) with [3.1.1](https://spec.openapis.org/oas/v3.1.1.html) as the baseline: `/api/openapi.json` (T1-F5)
- [PEM encoding — RFC 7468](https://www.rfc-editor.org/rfc/rfc7468), [GitHub token formats](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/about-authentication-to-github#githubs-token-formats) and [AWS IAM identifier prefixes](https://docs.aws.amazon.com/IAM/latest/UserGuide/reference_identifiers.html#identifiers-prefixes): `secret-redaction` detectors (T1-F3)
- [CommonMark 0.31.2](https://spec.commonmark.org/0.31.2/): the Markdown subset rendered in bubbles and produced by the composer toolbar (T2-F3, T3-F1)
- [WCAG 2.2 SC 2.5.7 Dragging Movements](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html): every swipe and pull gesture has a single-pointer alternative (T5-F1, T5-F2)
- [WebSocket protocol — RFC 6455](https://www.rfc-editor.org/rfc/rfc6455)
- [JSON-RPC 2.0 specification](https://www.jsonrpc.org/specification)
- [JSON Web Token — RFC 7519](https://www.rfc-editor.org/rfc/rfc7519)
- [JSON Web Key — RFC 7517](https://www.rfc-editor.org/rfc/rfc7517)
- [OAuth 2.0 authorization framework — RFC 6749](https://www.rfc-editor.org/rfc/rfc6749)
- [SMTP — RFC 5321](https://www.rfc-editor.org/rfc/rfc5321)

## Agent bridges

- [Hermes Agent documentation](https://hermes-agent.nousresearch.com/docs/)
- [Hermes v2026.8.3 programmatic integration and TUI Gateway JSON-RPC](https://github.com/NousResearch/hermes-agent/blob/v2026.8.3/website/docs/developer-guide/programmatic-integration.md)
- [Hermes v2026.8.3 Docker deployment](https://github.com/NousResearch/hermes-agent/blob/v2026.8.3/website/docs/user-guide/docker.md)
- [Hermes TUI Gateway and shared sessions](https://hermes-agent.nousresearch.com/docs/user-guide/tui)
- [Hermes slash commands](https://hermes-agent.nousresearch.com/docs/reference/slash-commands) — `/undo` (destructive, removes the last exchange) backs rewind; `/retry` is not used (T3-F2)
- [Hermes hooks](https://hermes-agent.nousresearch.com/docs/user-guide/features/hooks) — Hermes' own hooks are separate from Awwal Gateway webhooks and plugins; used as the fail-closed/fail-open precedent (T1-F2, T1-F3)
- [OpenClaw documentation](https://docs.openclaw.ai/)
- [OpenClaw Gateway](https://docs.openclaw.ai/cli/gateway)
- [OpenClaw Gateway WebSocket protocol](https://github.com/openclaw/openclaw/blob/main/docs/gateway/protocol.md)

## Containers, reverse proxy, signing, and delivery

- [Docker Engine](https://docs.docker.com/engine/)
- [Dockerfile reference](https://docs.docker.com/reference/dockerfile/)
- [Docker Compose](https://docs.docker.com/compose/)
- [Docker Compose services](https://docs.docker.com/reference/compose-file/services/)
- [Docker Buildx](https://docs.docker.com/reference/cli/docker/buildx/)
- [Node.js 26 Alpine container image](https://hub.docker.com/_/node)
- [su-exec](https://github.com/ncopa/su-exec)
- [Caddy 2.10.2 documentation](https://caddyserver.com/docs/)
- [Caddy reverse_proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy)
- [Caddy automatic HTTPS](https://caddyserver.com/docs/automatic-https)
- [GitHub Actions](https://docs.github.com/en/actions)
- [GitHub Actions for Node.js](https://docs.github.com/en/actions/tutorials/build-and-test-code/nodejs)
- [GitHub Container Registry](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry)
- [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)
- [GitHub artifact attestations](https://docs.github.com/en/actions/security-for-github-actions/using-artifact-attestations)
- [GitHub Actions OpenID Connect](https://docs.github.com/en/actions/concepts/security/openid-connect)
- [GitHub Actions secure use and immutable action pins](https://docs.github.com/en/actions/reference/security/secure-use)
- [Sigstore Cosign 2.6.5](https://docs.sigstore.dev/cosign/)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)

## Repository scripts and host tooling

- [Bash manual](https://www.gnu.org/software/bash/manual/)
- [GNU Coreutils manual](https://www.gnu.org/software/coreutils/manual/coreutils.html)
- [curl documentation](https://curl.se/docs/)
- [jq manual](https://jqlang.org/manual/)
- [OpenSSL documentation](https://docs.openssl.org/)
- [Git documentation](https://git-scm.com/doc)
- [OpenSSH manual pages](https://www.openssh.com/manual.html)
- [GitHub CLI manual](https://cli.github.com/manual/)
- [Android SDK command-line tools](https://developer.android.com/tools)
- [apksigner](https://developer.android.com/tools/apksigner)
- [aapt2](https://developer.android.com/tools/aapt2)

## GitHub Actions used by workflows

- [actions/checkout 7.0.1](https://github.com/actions/checkout)
- [actions/setup-java 6.0.1](https://github.com/actions/setup-java)
- [actions/setup-node 7.1.0](https://github.com/actions/setup-node)
- [android-actions/setup-android 4.0.4](https://github.com/android-actions/setup-android)
- [actions/upload-artifact 7.0.2](https://github.com/actions/upload-artifact)
- [actions/download-artifact 8.0.2](https://github.com/actions/download-artifact)
- [softprops/action-gh-release 3.0.3](https://github.com/softprops/action-gh-release)
- [docker/setup-buildx-action 4.4.1](https://github.com/docker/setup-buildx-action)
- [docker/login-action 4.6.0](https://github.com/docker/login-action)
- [docker/build-push-action 7.4.0](https://github.com/docker/build-push-action)
- [sigstore/cosign-installer 3.10.1 — pinned commit 7e8b541 (Cosign 2.6.5)](https://github.com/sigstore/cosign-installer/tree/7e8b541eb2e61bf99390e1afd4be13a184e9ebc5)

- [ESLint 10.14.0 flat configuration](https://eslint.org/docs/latest/use/configure/configuration-files) — service correctness lint and CI.

## November 2026 verification notes

- [Express 5.3.0 security and performance changes](https://github.com/expressjs/express/releases/tag/v5.3.0)
- [Google Auth 11 migration and changelog](https://github.com/googleapis/google-cloud-node/blob/main/core/packages/google-auth-library-nodejs/CHANGELOG.md) — CI and containers use Node 26 (active LTS since 2026-10-28).
- [Nodemailer 10.3.1 release](https://github.com/nodemailer/nodemailer/releases/tag/v10.3.1)
- [Ktor 3.6.1 release](https://github.com/ktorio/ktor/releases/tag/3.6.1)
- [Coroutine 1.11.0 release](https://github.com/Kotlin/kotlinx.coroutines/releases/tag/1.11.0)
- [Android PackageManager signature flags](https://developer.android.com/reference/android/content/pm/PackageManager#GET_SIGNING_CERTIFICATES) — modern signer metadata requires this flag on API 28 and newer.
- [Ktor bearer refresh and concurrent requests](https://ktor.io/docs/client-bearer-auth.html)

- [Cosign 2.6.5 compatibility and security backport](https://github.com/sigstore/cosign/releases/tag/v2.6.5) — explicitly selected for existing v2 signing and installer verification contracts.
- Node image: Node 26.13.0 / Alpine 3.24, immutable multi-platform digest `sha256:c6ad9e9c1d80f6eb607c26b4b0a132ff7a2344fad1c78ea3baa2a7d4c8de6d94`.

- [Hermes 0.21.6 server-to-client request contract](https://github.com/NousResearch/hermes-agent/blob/v0.21.6/website/docs/developer-guide/programmatic-integration.md) — reviewed, but not adopted: it requires a tested approval/RPC migration. The installer retains its existing Hermes 0.20 image digest and contract.

- [RFC 3339 timestamps](https://www.rfc-editor.org/rfc/rfc3339) and [Node 26 crypto signing](https://nodejs.org/docs/latest-v26.x/api/crypto.html) — signed update manifest generation and verification. Generator timestamps use the Android `Instant.parse` subset (no leap seconds, offsets up to 18 hours, at most nine fractional digits).

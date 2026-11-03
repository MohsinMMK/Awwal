# T4-F3 — Home-screen widget with Jetpack Glance ("Awwal chats") (Android)

Track: T4 system integrations. Component: `android-client-shell/`. No gateway or cloud change.
Builds on [T4-F1](t4-f1-conversation-notifications.md) (launch intents, unread counts) and
[T4-F2](t4-f2-conversation-shortcuts.md) (surface sync).

## What it does (user-facing)

- Widget picker entry **Awwal chats** — "Recent agent conversations with a quick New chat button."
- Default 3×2, resizable both ways (minimum about 2×2, no maximum: taller shows more rows).
- Header: Awwal `forum` icon, "Awwal chats", and a **New chat** icon button.
- Body: up to 10 recent non-archived conversations of the active gateway (pinned first, then most
  recent). Each row: title, "agent · relative time", an optional one-line preview, and an unread
  dot + count. Tap a row → that conversation; tap New chat → a new chat (both through the T4 launch
  routing, so cross-gateway or deleted conversations land on Home with a message).
- States: **Not connected** ("Connect Awwal to see your conversations" + "Open Awwal"),
  **Empty** ("No conversations yet" + "New chat"), **Error** ("Can't load conversations" +
  "Open Awwal"), **Content**. The host shows Glance's default loading layout until the first
  composition.
- Settings → Chat → **Show message previews in widget** (default on). Off → rows show title and
  agent/time only. Narrow (2-cell wide) widgets always drop the preview line to keep rows visible.
- Updates: within about 1 s of inbox changes in the app, after worker / notification-reply writes,
  when the preview setting changes, and hourly (`updatePeriodMillis`) for relative times.
- Colors: wallpaper (dynamic) colors on Android 12+, Awwal brand colors below; follows the system
  dark theme; system widget corner radius.

## How it works

| File | Role |
| --- | --- |
| `widget/AwwalConversationsWidget.kt` | `GlanceAppWidget`, `SizeMode.Responsive({110×110, 250×110, 250×250} dp)`. `provideGlance` resolves `AwwalApplication.conversationSurfaces.widgetRepository` on `Dispatchers.IO`, then `provideContent { GlanceTheme(awwalGlanceColors()) { repository.widgetState().collectAsState(Loading) … } }`. `onCompositionError` posts the text-only `R.layout.widget_error` with `AppWidgetManager.updateAppWidget`. |
| `widget/AwwalConversationsWidgetReceiver.kt` | `GlanceAppWidgetReceiver` (manifest: `exported="true"`, `APPWIDGET_UPDATE` filter, `android.appwidget.provider` meta-data). |
| `widget/ConversationsWidgetContent.kt` | Stateless UI: `Scaffold(titleBar = TitleBar(startIcon, title, iconColor, actions = CircleIconButton(…, actionStartActivity(newChat))), backgroundColor = widgetBackground, cornerRadius(android.R.dimen.system_app_widget_background_radius))`; `LazyColumn` + `items(rows, itemId = shortcutId.hashCode())`; rows are `Column`s with `secondaryContainer`/`surfaceVariant` backgrounds, 12 dp corners, `clickable(actionStartActivity(openConversation(…, WIDGET)))`, `semantics { contentDescription; testTag }`; state messages use `FilledButton(text, actionStartActivity(…))`. |
| `widget/AwwalGlanceColors.kt` | `AwwalGlanceColorScheme.colors = androidx.glance.material3.ColorProviders(LightColorScheme, DarkColorScheme)` and `@Composable awwalGlanceColors()` = `GlanceTheme.colors` on API 31+, brand colors below (official conditional pattern). |
| `conversations/ConversationSurfaceRepository.kt` | `widgetState(): Flow<WidgetState>` = `ActiveGatewayResolver.observe()` `flatMapLatest` → `combine(chatDao.getAgents, chatDao.getInboxSummaries)` + the preview setting → `NotConnected` (no gateway or no agents) / `Empty` / `Content(rows ≤ 10, showPreviews)`; `catch { emit(Error) }`. Previews: first prose line (code fences skipped), ≤ 120 chars. |
| `conversations/WidgetUpdater.kt` | `WidgetUpdater` seam (`GlanceAppWidgetManager.getGlanceIds(...)`, `AwwalConversationsWidget().updateAll(context)`) and `widgetSyncFlow(states)` = `debounce(1 s)` → `distinctUntilChanged()` → `updateAll` only when a widget is placed. |
| `conversations/ConversationSurfaces.kt` | `widgetRepository`; `ensureSyncStarted()` also runs `widgetSyncFlow`; `refreshSurfaces()` (worker, notification receiver) updates placed widgets once. |
| `prefs/SystemSurfacePreferences.kt` | DataStore `awwal_system_surfaces`, key `show_widget_previews` (Boolean, default `true`). |
| `ui/settings/SettingsScreen.kt` | Toggleable `ListItem` with a decorative `Switch` (one focus stop) under Notifications; wired `MainActivity` → `AwwalNavHost(showWidgetPreviews, onShowWidgetPreviewsChange)` → `SystemSurfaceBindings` → `SettingsScreen`. |
| `res/xml/awwal_conversations_widget_info.xml` | `minWidth 180dp`, `minHeight 110dp`, `targetCellWidth 3`, `targetCellHeight 2`, `minResizeWidth/Height 110dp`, `resizeMode horizontal|vertical`, `updatePeriodMillis 3600000`, `initialLayout @layout/glance_default_loading_layout`, `previewLayout`, `previewImage`, `description`, `widgetCategory home_screen`; no `configure`. |
| `res/layout/widget_conversations_preview.xml`, `res/drawable/widget_conversations_preview.xml` | RemoteViews-safe picker preview (12+) and vector preview (≤ 11). RemoteViews cannot use `app:tint`, so the preview uses pre-colored copies `widget_static_forum` / `widget_static_add_comment`. |
| `res/layout/widget_error.xml` | Text-only fallback. Static layouts use `@color/widget_static_*` with `values-night` variants. |
| `res/drawable/ic_forum.xml` | Material Symbols Rounded `forum` (header icon, tinted with `GlanceTheme.colors.primary`); New chat reuses `ic_add_comment`. |

Data contract:

```kotlin
sealed interface WidgetState { Loading; NotConnected; Empty; Error; Content(rows: List<WidgetRow>, showPreviews: Boolean) }
data class WidgetRow(key: ConversationKey, title, agentName, preview, lastActivityAt, unreadCount, pinned)
```

No new Room tables; `unreadCount` comes from T4-F1's `lastReadAt`. `agentName` (and the title
fallback) use the T5-F3 local alias when set: `ConversationSurfaceRepository` combines the inbox
with `AgentPreferencesStore.observe(configId)` aliases, the same resolution as notifications and
shortcuts.

Dependencies (stable): `androidx.glance:glance-appwidget:1.2.0`, `androidx.glance:glance-material3:1.2.0`,
`testImplementation androidx.glance:glance-appwidget-testing:1.2.0` (catalog `glance = "1.2.0"`).
Their lower transitive pins (Compose runtime, WorkManager, DataStore) resolve up to the app's.

## Official references relied on

- Create an app widget with Glance — https://developer.android.com/develop/ui/compose/glance/create-app-widget
- Manage and update GlanceAppWidget — https://developer.android.com/develop/ui/compose/glance/glance-app-widget
- Handle user interaction — https://developer.android.com/develop/ui/compose/glance/user-interaction
- Glance theme — https://developer.android.com/develop/ui/compose/glance/theme
- Build UI with Glance — https://developer.android.com/develop/ui/compose/glance/build-ui
- Handle errors with Glance — https://developer.android.com/develop/ui/compose/glance/error-handling
- Test Glance UI — https://developer.android.com/develop/ui/compose/glance/testing
- Widget quality guidelines — https://developer.android.com/design/ui/mobile/guides/widgets/widget_quality_guide
- Glance release notes — https://developer.android.com/jetpack/androidx/releases/glance

## Configuration

Settings → Chat → Show message previews in widget (DataStore `awwal_system_surfaces` /
`show_widget_previews`, default on). No server configuration.

## Tests

- `src/test/.../widget/ConversationsWidgetContentTest.kt` (`runGlanceAppWidgetUnitTest`,
  Robolectric `setContext`, `setAppWidgetSize`): Content rows with explicit
  `hasStartActivityClickAction(openConversation(…, WIDGET))`, title/meta/preview/unread texts and
  the TalkBack descriptions ("Deploy plan, Hermes, 5 minutes ago, 2 unread"); New chat action;
  previews hidden when off; 110×110 keeps header and rows but drops previews; NotConnected / Empty /
  Error messages and actions.
- `.../conversations/ConversationSurfaceRepositoryTest.kt` (Robolectric + in-memory Room):
  NotConnected → Empty → Content, pinned first, archived excluded, cap 10, preview setting, re-key on
  gateway change, Error on failure, preview sanitising.
- `.../conversations/ConversationSurfacesSyncTest.kt` (virtual time): a burst collapses into one
  `updateAll`, identical states are skipped, no update without placed widgets.
- `.../prefs/SystemSurfacePreferencesTest.kt`: default on and round trip.
- `.../screenshots/WidgetPreviewScreenshotTest.kt` (`@GraphicsMode(NATIVE)`): inflates the picker
  preview and the error layout → `build/outputs/renders/widget_preview_{light,dark}.png`,
  `widget_error_{light,dark}.png` (reviewed visually). Glance composables are not Compose UI, so the
  live widget is not screenshotted.
- `.../screenshots/AppScreensScreenshotTest.kt`: `settingsWidgetPreviewsDark` →
  `settings-widget-previews-dark.png`.
- Lint: 0 errors. Remaining T4-F3 warnings are by design: `UnusedAttribute` for
  `previewLayout`/`targetCellWidth`/`targetCellHeight` (API 31+ attributes that the create-app-widget
  guide sets together with `minWidth`/`minHeight` and `previewImage` for older launchers). The
  exported widget receiver follows the guide's manifest sample.

## Manual verification (real device)

1. Install; long-press the home screen → Widgets → Awwal → "Awwal chats" (preview shows sample rows).
2. Place it before connecting → "Connect Awwal to see your conversations" → Open Awwal.
3. Connect and chat → within ~1 s the widget lists the conversation; unread replies show a dot and
   count; Mark as read (T4-F1) clears it.
4. Tap a row → that conversation; tap New chat → a fresh chat.
5. Resize to 2×2 and to 4×4 → fewer/more rows, no clipped text; set font size to 200% → rows grow.
6. Settings → Chat → turn off "Show message previews in widget" → previews disappear.
7. Switch wallpaper on Android 12+ → colors follow; toggle dark theme → dark colors.
8. Switch gateway → rows of the old gateway disappear.

## Known limitations / descoped

- Generated previews (`providePreview` / `setWidgetPreviews`, Android 15+) — static
  `previewLayout` + `previewImage` instead (not verifiable without a device).
- Snap scrolling (1.3.0-alpha only), configuration activity, per-widget agent filter.
- On-device launcher rendering could not be verified here (no emulator).
- The widget lists only conversations already in Room (no network fetch from the widget).

## Deviations from the spec

- Not connected also covers "gateway configured but no agents yet" (the inbox query joins agents,
  so there is nothing to show); Empty means agents exist but no non-archived conversations.
- Preview sanitising skips fenced code entirely and falls back to the first code line when a
  message is only code.
- Narrow widgets (< 180 dp wide) hide previews even when the setting is on (keeps two rows visible at
  110×110; widget quality WL-4: more content when larger instead of scaling text).
- The sync seam is a `WidgetUpdater` interface (`hasWidgets`/`updateAll`) rather than a
  `GlanceIdsProvider`, and the debounce policy lives in `widgetSyncFlow` so it is tested on virtual
  time.
- The `CircleIconButton` in the title bar uses a transparent background with `primary` content
  color (standard title-bar action look).
- `cornerRadius(android.R.dimen.system_app_widget_background_radius)` is applied on API 31+ only
  (the resource does not exist earlier; launchers before 12 draw their own frame).
- The settings toggle sits in Settings → Chat directly under Notifications (the spec's
  "notifications/privacy group").

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: Glance release notes and the Glance guide links above.
- `android-client-shell/README.md`: Capabilities ("Awwal chats" home-screen widget), Glance 1.2.0
  in the stack, manual widget smoke steps.
- `agents.md` Required Smoke Checks: widget tap (row and New chat).

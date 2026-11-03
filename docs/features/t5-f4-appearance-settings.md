# T5-F4 — Appearance settings: theme mode and dynamic color (Android)

Track: T5 manage UI. Component: `android-client-shell/`.

## What it does (user-facing)

Settings gains an **Appearance** section between Chat and Advanced:

- **Theme**: a single-choice segmented button row with **System** (default, "the recommended
  default option"), **Light** and **Dark**. Each segment has the full name as its content
  description ("Theme: System default", "Theme: Light", "Theme: Dark").
- **Dynamic color**: a toggle list item with a trailing `Switch`, "Use colors from your wallpaper
  (Android 12+)". Off by default so the Awwal brand palette is kept. On Android 8–11 the row is
  disabled and explains "Requires Android 12 or newer".

Changes apply immediately to the whole app, including status and navigation bar icon appearance.
On Android 12+ a theme change is also handed to the platform (`UiModeManager.setApplicationNightMode`)
so the launch/splash window matches the next time the app starts. Success and warning semantic
colors (`LocalAwwalTokens`) stay branded in every mode; error colors come from the active scheme.

## How it works

- `prefs/AppearancePreferences.kt`: `ThemeMode { System, Light, Dark }`,
  `AppearanceSettings(themeMode = System, dynamicColor = false)`, and `AppearancePreferences`
  backed by a top-level `preferencesDataStore(name = "awwal_appearance")` delegate (one instance
  per process). Keys `theme_mode` (enum name) and `dynamic_color` (boolean). `IOException` while
  reading emits defaults; an unknown enum name (future version) maps to `System`.
- `viewmodel/AppearanceViewModel.kt`: `settings: StateFlow<AppearanceSettings?>`
  (`stateIn(Eagerly, null)`; null = not loaded yet). `setThemeMode` persists **then** calls the
  injected `nightModeApplier`; `setDynamicColor` persists. `AppearanceViewModelFactory`.
- `ui/theme/ThemeResolution.kt` (pure): `resolveDarkTheme(mode, systemDark)`,
  `supportsDynamicColor(sdkInt)` (`>= S`), `applicationNightModeFor(mode)` (System →
  `MODE_NIGHT_AUTO` which AOSP maps to "follow the system", Light → `MODE_NIGHT_NO`, Dark →
  `MODE_NIGHT_YES`) and `selectColorScheme(...)`, which mirrors the official snippet's order:
  dynamic+dark → `dynamicDarkColorScheme`, dynamic+light → `dynamicLightColorScheme`, dark →
  brand dark, else brand light.
- `ui/theme/Theme.kt`: `UniversalMessengerTheme(darkTheme, dynamicColor = false, content)`. The
  API 31 calls live in a `@RequiresApi(S) private object DynamicSchemes` and the lambdas are built
  inside an `if (SDK_INT >= S)` branch, so lint `NewApi` is satisfied without `@SuppressLint`.
  `LightColorScheme`/`DarkColorScheme` (read by T4's Glance widget) are unchanged.
- `ui/theme/SystemBars.kt`: `applyApplicationNightMode(context, mode)` calls
  `UiModeManager.setApplicationNightMode` on API 31+ through `context.applicationContext` only.
  `ComponentActivity.applyAwwalSystemBars(darkTheme)` calls `enableEdgeToEdge` again with
  `SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { darkTheme }` (status bar) and
  `SystemBarStyle.auto(lightScrim, darkScrim) { darkTheme }` (navigation bar, the activity
  library's default scrims), so the scrim *and* the bar icon appearance follow the resolved app
  theme instead of the platform `uiMode`.
- `MainActivity.kt`: creates `AppearanceViewModel` with an applier lambda that captures only
  `applicationContext` (the ViewModel survives recreation, and `setApplicationNightMode` itself
  recreates the activity, so capturing the activity would leak the first instance). The applier
  runs only from a user change (each call causes a `uiMode` configuration change). In
  `setContent`, while `settings` is null nothing is rendered (avoids a brand → dynamic or
  light → dark flash); then `darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())`
  feeds `DisposableEffect(darkTheme) { applyAwwalSystemBars(darkTheme) }` and
  `UniversalMessengerTheme(darkTheme, dynamicColor)`. `onCreate` still calls the default
  `enableEdgeToEdge()` first so the window is edge-to-edge before the first frame.
- Plumbing: `AwwalNavHost` → `AwwalAppShell` → `SettingsScreen` gained `appearance`,
  `dynamicColorSupported`, `onThemeModeChange`, `onDynamicColorChange` (all defaulted).
- `ui/settings/AppearanceSettings.kt`: `AppearanceSettingsRows` — non-interactive `ListItem`
  with a `SingleChoiceSegmentedButtonRow` (`SegmentedButtonDefaults.itemShape`, test tags
  `theme-mode-<Mode>`) and a toggleable `ListItem(checked, onCheckedChange, enabled)` with
  `Switch(checked, onCheckedChange = null)` so the semantics merge into one toggle node
  (`dynamic-color-toggle`). Icons: `dark_mode`, `palette` (Material Symbols Rounded).

### Data contract
DataStore file `files/datastore/awwal_appearance.preferences_pb` with
`theme_mode ∈ {System, Light, Dark}` and `dynamic_color: Boolean`. On API 31+ the platform also
persists the app night mode. Backup is disabled app-wide; uninstall/clear data resets both.

## Official references relied on

- Material 3 in Compose (dynamic color snippet and fallback, `isSystemInDarkTheme`) — https://developer.android.com/develop/ui/compose/designsystems/material3
- Dynamic colors (Android 12+, keeping brand colors) — https://developer.android.com/develop/ui/views/theming/dynamic-colors
- Dark theme ("Change themes in-app", `setApplicationNightMode` on API 31+) — https://developer.android.com/develop/ui/views/theming/darktheme
- `UiModeManager.setApplicationNightMode(int)` — https://developer.android.com/reference/android/app/UiModeManager#setApplicationNightMode(int)
- DataStore (single instance, `data` flow, `edit`, expose through a ViewModel) — https://developer.android.com/topic/libraries/architecture/datastore
- `SystemBarStyle` (`auto(lightScrim, darkScrim, detectDarkMode)`) — https://developer.android.com/reference/androidx/activity/SystemBarStyle
- Display content edge-to-edge (call `enableEdgeToEdge` again when the app theme differs from the system) — https://developer.android.com/develop/ui/views/layout/edge-to-edge
- ViewModel overview ("A ViewModel must never reference a view, Lifecycle, or any class that may hold a reference to the activity context") — https://developer.android.com/topic/libraries/architecture/viewmodel
- activity 1.13.0 `EdgeToEdge.kt` (javap: API 26-28 `Window.setNavigationBarColor(style.getScrim(isDark))`, API 29+ `getScrimWithEnforcedContrast` and `setNavigationBarContrastEnforced`)
- Material 3 1.5.0-beta02 sources: `DynamicTonalPalette.android.kt` (`dynamicLight/DarkColorScheme`, `@RequiresApi(S)`), `ListItem.kt` (toggle overload), `MaterialTheme.kt` (`MaterialExpressiveTheme`)
- Material Symbols Rounded Android XML: https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/{palette,dark_mode}/materialsymbolsrounded/*_24px.xml

## Configuration

None. Defaults: theme System, dynamic color off.

## Tests

- `ui/theme/ThemeResolutionTest.kt` (JVM): `resolveDarkTheme` truth table, night-mode values
  0/1/2, `supportsDynamicColor`, brand schemes with dynamic off, brand schemes with dynamic on at
  SDK 30 (dynamic lambdas `fail()`), dynamic lambdas used at SDK 31 and 36.
- `prefs/AppearancePreferencesTest.kt` (temp-file `PreferenceDataStoreFactory`): defaults, round
  trip, unknown enum → System.
- `viewmodel/AppearanceViewModelTest.kt`: settings null before the first read, then defaults;
  `setThemeMode` persists before the applier runs (recording DataStore); dynamic toggle persists.
- `ui/theme/DynamicColorThemeTest.kt` (Robolectric SDK 36): `dynamicColor = true` equals
  `dynamicLightColorScheme(context)`; `false` keeps `AwwalPrimary`.
- `ui/theme/AwwalSemanticContrastTest.kt` `brandedSuccessWarningReadableOnDynamicSurfaces`:
  branded success/warning ≥ 3:1 on the dynamic light and dark `surfaceContainer` (passes, so the
  branded accents are kept).
- `ui/settings/AppearanceSettingsTest.kt` (Robolectric Compose): Dark segment → callback,
  toggle → `true`, disabled with explanation when unsupported.
- `ui/theme/SystemBarsTest.kt` (Robolectric SDK 36, `ComponentActivity`): in-app Dark on the
  light system theme gives light status/navigation bar icons, switching back restores dark
  icons; `applyApplicationNightMode` works with the application context alone.
- Screenshots (`AppScreensScreenshotTest`): `settings-appearance-light`, `home-dynamic-color-light`.

## Manual verification (real device)

1. Android 12+: Settings > Appearance > Dark. The app turns dark immediately, bar icons become
   light. Force-stop and relaunch: the splash window is dark too.
2. Choose System, then toggle the system dark theme: the app follows.
2a. Android 8–9 (API 26–28) emulator with three-button navigation, system theme Light: choose
   Dark. The navigation bar turns into the dark translucent scrim with light Back/Home/Recents
   buttons (not white on white). System Dark + in-app Light: light scrim, dark buttons. (The
   offline Robolectric set only has the API 36 jar, so this scrim colour is checked by hand.)
2b. Android 12+: change the theme twice, then open Android Studio's Memory Profiler / LeakCanary
   heap dump: only one `MainActivity` instance is retained.
3. Turn on Dynamic color: colors follow the wallpaper; change the wallpaper and return — the app
   picks the new palette. Success/warning pills keep their brand colors.
4. Android 8–11 device or emulator: Dynamic color is disabled with "Requires Android 12 or newer".

## Known limitations / descoped

- API 26–30: an in-app Dark choice does not change the launch window (no AppCompat
  `setDefaultNightMode`; adding AppCompat for this is not justified).
- Contrast levels (`UiModeManager.getContrast`), custom accent picker, per-app language.
- The contrast check covers Robolectric's default system palette only, not every wallpaper.

## Deviations from the spec

- The spec kept the default `enableEdgeToEdge()` plus a manual `WindowCompat` icon override. That
  left the API 26–28 navigation-bar scrim on the system theme when the in-app choice differed
  (white buttons on a white scrim). `enableEdgeToEdge` is now re-applied with
  `SystemBarStyle.auto(...) { darkTheme }` whenever the resolved theme changes, and the manual
  icon override is gone (`enableEdgeToEdge` sets the icon appearance itself).

- The theme segments are text-only (the spec mentions icons but `brightness_auto` is not bundled
  and the spec settles on text labels); `dark_mode` is used as the leading icon of the Theme row.
- `MainActivity` waits for the first DataStore read with an early `return@setContent` (Compose
  supports early returns in composable lambdas); `ReportDrawnWhen` stays after it.

## Shared docs to update

- `android-client-shell/README.md` Material 3 contract: "branded schemes by default. The optional
  Material You dynamic scheme on Android 12+ is chosen in Settings > Appearance. Success and
  warning tokens stay branded."
- `agents.md` "Material 3 Expressive UI": "branded color scheme only" → "branded color scheme, or
  the user-enabled dynamic scheme on API 31+".
- `docs/OFFICIAL_DOCUMENTATION.md`: dynamic colors guide, dark theme guide,
  `UiModeManager.setApplicationNightMode` reference.

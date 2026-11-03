# T2-F1 — Voice dictation in the composer (Android)

Track: T2 composer and voice. Component: `android-client-shell/`.

## What it does (user-facing)

- A **mic toggle button** sits left of Send whenever in-app speech recognition exists
  (`SpeechRecognizer.isRecognitionAvailable`) or a system voice-input activity resolves
  (`ACTION_RECOGNIZE_SPEECH`). It is hidden if neither exists, and when the composer is disabled.
- Tapping the mic:
  1. `RECORD_AUDIO` granted → listening starts immediately.
  2. `shouldShowRequestPermissionRationale` → dialog "Use your microphone for voice typing?":
     "Awwal records audio only while the mic button is active. Your device's speech service
     (which may process audio online) turns it into text; audio is not sent to your agent."
     with **Not now** / **Continue** (Continue opens the system permission dialog).
  3. Otherwise → the system permission dialog directly.
  4. Denied → supporting text under the composer: "Microphone access is off, so voice typing is
     unavailable. You can keep typing or use your keyboard's voice input." The mic shows
     `mic_off`, stays tappable (it re-checks the permission), never deep-links to Settings and
     never re-prompts in the same session after a denial.
- While listening, the field is read-only, the mic is **checked** and shows a determinate
  Material 3 Expressive `LoadingIndicator` that morphs with the voice level, "Listening…" is
  announced politely, and **partial results stream into the field at the caret**. At end of
  speech it shows "Processing…". The final result replaces the partial and the caret moves after
  it. Tapping the checked mic stops early (`stopListening()`; the final result still arrives).
- Errors: "Didn't catch that. Try again." (no match / speech timeout; after two silent misses in a
  row: "Didn't catch that. Check that microphone access is on in Quick Settings."), "Voice typing
  needs a connection right now", "Speech service is busy. Try again in a moment", "Voice typing
  isn't available for <language> on this device", "Voice typing stopped unexpectedly", and
  permission denied as above.
- With no in-app recogniser but a voice activity, the mic launches the system voice UI
  (`StartActivityForResult`, no `RECORD_AUDIO` needed) and inserts the first result at the caret.
- **Chat options → Voice → "Prefer on-device speech recognition"** (shown only on API 31+ when an
  on-device recogniser exists) uses `createOnDeviceSpeechRecognizer`. A missing language model
  reports "Voice typing isn't available for <language>…" instead of silently using the online
  recogniser.
- Leaving Chat, backgrounding the app (`ON_STOP`), switching agent/session (also discarding the
  uncommitted partial) and sending all cancel recognition. The recogniser is `destroy()`ed when
  the chat route leaves composition.

## How it works

| Piece | File |
| --- | --- |
| Models: `DictationState`, `DictationError.from(code)`, `MicPermissionStep`, `VoiceInputUiState`, `DictationAvailability`, `DictationPhase` | `voice/DictationModels.kt` |
| `SpeechRecognizer` wrapper (main thread, intent extras, listener → state, throttled level, destroy) | `voice/SpeechDictationController.kt` |
| Partial/final span replacement, separators, cap, discard | `voice/DictationInsertion.kt` (`DictationInsertion`, `TextFieldState.applyDictation`) |
| Compose owner: permission flow, rationale dialog, launchers, lifecycle | `ui/voice/ComposerDictation.kt` (`rememberComposerDictation`, `ComposerDictationHandle`) |
| Voice settings group (toggleable `ListItem` + `Switch`) | `ui/voice/VoiceSettingsGroup.kt` |
| Preferences (`prefer_on_device_recognition`, plus T2-F2 keys) | `prefs/VoicePreferences.kt` (DataStore `awwal_voice_settings`) |
| Mic toggle + status line | `ui/input/HermesInputBar.kt` (`voiceInput`, `onMicClick`; `onVoiceMockClick` removed) |
| Threading | `ui/chat/ChatInputAnchor.kt`, `ui/chat/ChatShell.kt`, `ui/chat/ChatIntegrationRoute.kt` |
| Manifest | `RECORD_AUDIO`, `uses-feature android.hardware.microphone required=false`, `<queries>` for `RecognitionService`, `RECOGNIZE_SPEECH`, `TTS_SERVICE` |
| Icons / tags | `ic_mic_off.xml` (`AwwalIcons.MicOff`); `ChatTestTags.MicButton = "chat_mic_button"`, `VoiceStatus = "chat_voice_status"` |

Recogniser intent (`SpeechDictationController.buildRecognizerIntent`):
`EXTRA_LANGUAGE_MODEL = LANGUAGE_MODEL_FREE_FORM`, `EXTRA_PARTIAL_RESULTS = true`,
`EXTRA_MAX_RESULTS = 1`, `EXTRA_LANGUAGE = locale.toLanguageTag()` (from `LocalLocale`), and on
API 33+ `EXTRA_ENABLE_FORMATTING = FORMATTING_OPTIMIZE_QUALITY` (index 0 is the formatted
hypothesis). `EXTRA_CALLING_PACKAGE` is never set.

Listener mapping: `onReadyForSpeech` → `Listening`; `onRmsChanged(rmsdB)` →
`level = ((rmsdB + 2) / 12).coerceIn(0, 1)`, published only when it moves by ≥ 0.05;
`onPartialResults` → partial; `onEndOfSpeech` → `Processing`; `onResults` → `Final(text)`
(blank → no match); `onError(code)` → `Error(DictationError.from(code))`. Taps are ignored while
`Starting`/`Processing`, so a new `startListening` never races the previous session's
`onResults`/`onError`.

No network or Gateway contract: audio never reaches the Gateway or Hermes. Only recognised text
is placed in the draft and is sent when the user taps Send (T2-F2 hands-free auto-send is the
only automatic path).

## Official references

- https://developer.android.com/training/permissions/requesting — in-context request, rationale
  with cancel, graceful degradation, no Settings nagging, "promote full usability of text functionality".
- https://developer.android.com/training/permissions/explaining-access — wait for the grant; mic indicator.
- https://developer.android.com/guide/topics/manifest/uses-feature-element — `android.hardware.microphone` `required="false"`.
- https://developer.android.com/reference/android/speech/SpeechRecognizer — main thread, `destroy()`,
  `<queries>` on API 30+, not for continuous recognition, stop → wait for results, error codes,
  `createOnDeviceSpeechRecognizer`.
- https://developer.android.com/reference/android/speech/RecognizerIntent — extras above.
- https://developer.android.com/reference/kotlin/androidx/compose/material3/LoadingIndicator.composable — determinate `LoadingIndicator(progress)`.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — `stateDescription`,
  polite live region not used for frequently changing content.
- https://developer.android.com/develop/ui/compose/components/icon-button — toggle icon buttons.

## Configuration

- Chat options → Voice → "Prefer on-device speech recognition" (default off; API 31+ only).
- The system speech service and language are the user's device settings.

## Accessibility

- Mic toggle: content description "Voice typing", `stateDescription` "Listening" / "Off";
  48 dp target; tooltip.
- The level `LoadingIndicator` uses `clearAndSetSemantics {}`, so TalkBack never reads changing percentages.
- The status line is a polite live region with only status changes (Listening, Processing, errors,
  permission). Partial transcripts are not announced.
- "Listening…" appears only after `onReadyForSpeech`.

## Tests

- `src/test/java/com/universal/messenger/voice/DictationInsertionTest.kt` (8): separators, successive
  partials, final commit and caret, mid-text anchor, cap clamp, empty partial, discard safety.
- `src/test/java/com/universal/messenger/voice/DictationErrorMappingTest.kt` (3): codes 1–13 → error,
  messages, retryability, unknown → generic.
- `src/test/java/com/universal/messenger/voice/MicPermissionStepTest.kt` (1): decision tree.
- `src/test/java/com/universal/messenger/voice/SpeechDictationControllerTest.kt` (10, Robolectric
  `ShadowSpeechRecognizer`): availability (service / activity / none), intent extras incl.
  formatting on SDK 36 and not on 32, Listening/level 0.5 for 4 dB/partial/Processing/Final, level
  throttling, error mapping + silent-mic hint, debounce, cancel + `isDestroyed`, on-device recogniser
  when preferred, default recogniser otherwise, blank final.
- `src/test/java/com/universal/messenger/ui/voice/ComposerDictationTest.kt` (7, Robolectric Compose):
  granted tap streams partials into `TextFieldState` and commits the final at the caret;
  cancel-with-discard removes the partial; an error keeps the committed partial with the network
  message; `startIfPermitted` needs an existing grant; recogniser destroyed on dispose;
  `deniedExplanationSurvivesRecreation` (`StateRestorationTester`: after a permission denial and
  recreation, the mic is still "off" and the explanation text is still shown);
  `draftSwitchRemovesPartialFromTheDraftBeingLeft` (a partial "there" is synced into draft A, the
  draft key switches to B, and draft A is published back as "Hi" with no partial).
- `src/test/java/com/universal/messenger/ui/input/HermesInputBarVoiceTest.kt` (6): mic hidden when
  unavailable; content and state descriptions; checked when listening; read-only field (no
  `SetText`); polite live region status; toolbar hidden while dictating.
- `src/test/java/com/universal/messenger/prefs/VoicePreferencesTest.kt` (2): defaults and dependency rules.
- Screenshots (`ComposerScreenshotTest`): `composer-dictating-light`, `composer-dictating-dark`,
  `composer-mic-denied-light`.

## Manual verification (device)

1. Fresh install, open a chat, tap the mic: the system permission dialog appears. Deny: the
   supporting text appears and typing still works.
2. Tap the mic again: the rationale dialog appears; "Not now" does nothing; "Continue" re-requests.
   Deny again (permanent): later taps only show the supporting text.
3. Grant ("Only this time" on Android 11+): speak; partials appear live; the status bar mic
   indicator (Android 12+) is visible only while listening; stop early by tapping the mic.
4. Send a message while listening, switch conversation while listening, press Home while
   listening: recognition stops each time; on switch, the partial is removed.
5. Airplane mode with an online recogniser: "Voice typing needs a connection right now".
6. API 31+ with on-device recognition: enable the setting; airplane mode dictation works, or
   reports the missing language model.
7. Device without Google speech services but with a voice-input app: the system voice UI opens.
8. TalkBack: the mic announces "Voice typing, Off/Listening"; "Listening…" is announced once.

## Known limitations / descoped

- `triggerModelDownload` for on-device language packs (API 33/34): only messaged.
- Continuous / long-form dictation (`EXTRA_SEGMENTED_SESSION`).
- Real microphone capture, recogniser accuracy, privacy indicator and TalkBack echo behaviour: device only.
- Server-side speech-to-text through Gateway/Hermes.

## Deviations from the spec

- Review fix: session switch while listening. The partial was discarded from a buffer that was
  already detached, because its `snapshotFlow` sync was cancelled when the draft key changed, so
  the previous conversation's saved draft kept the partial. `DiscardDictationOnDraftSwitch`
  (in `ComposerDictation.kt`) replaces the route's `LaunchedEffect(activeDraftKey)`. A
  `DisposableEffect(draftKey, textFieldState)` captures the buffer and the `updateActiveDraft`
  lambda of the draft being left. In `onDispose` it cancels with `discardPartial = true` and,
  when the text changed, publishes the cleaned text for that draft, then stops speech. It also
  runs when the chat leaves composition (navigating away while listening).
- Review fix: the "microphone access is off" explanation is derived from the saveable
  `permissionDenied` (`statusMessage ?: deniedText.takeIf { permissionDenied }`), so it survives
  rotation and recreation together with the mic-off icon.

- `DictationError` carries `@StringRes messageRes` instead of a literal `message`, so all copy
  lives in `strings.xml`. Codes outside 1–13 map to a separate `Unknown` entry with the generic
  "stopped unexpectedly" text.
- `DictationState.Error` adds `micMayBeOff` for the "two silent no-match errors" hint.
- `DictationInsertion` also adds a trailing space when dictating into the middle of a word, and
  places the caret after the recognised words.
- `SpeechDictationController` adds `acknowledge()` (consume Final/Error → Idle) and
  `isOnDeviceRecognitionAvailable()`. `ComposerDictationHandle` adds `startIfPermitted()` and
  `cancel(discardPartial)` for T2-F2 and session switches.
- `VoicePreferences` (owned by T2-F2 in the spec) is created here with all four keys, because F1
  ships first and reads `preferOnDeviceRecognition`. The Voice group in Chat options starts with
  only the on-device row; T2-F2 adds its rows.
- The locale comes from `LocalLocale.current.platformLocale` (Compose lint `NonObservableLocale`)
  and status strings from `LocalResources` (lint `LocalContextGetResourceValueCall`).
- `DictationError.from` carries `@SuppressLint("InlinedApi")` and `buildRecognizerIntent` carries
  `@SuppressLint("InlinedApi")`, both with comments. The API 31/33 constants are compile-time
  constants; the formatting extra is guarded by the `sdkInt` parameter.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: SpeechRecognizer, RecognizerIntent, permissions requesting /
  explaining-access, uses-feature, LoadingIndicator links.
- `android-client-shell/README.md`: voice typing section and the device checklist above; the
  `RECORD_AUDIO` permission and `<queries>` block in the manifest summary.
- `agents.md` "Current Mobile Surface": "voice typing".
- Privacy notes (if any): audio is handled by the device speech service; Awwal stores no audio.

# T2-F2 — Voice mode (hands-free) and per-message "Read aloud" (Android)

Track: T2 composer and voice. Component: `android-client-shell/`.

## What it does (user-facing)

- **Read aloud**: long-press an agent message → "Read aloud" (or "Stop reading" while that
  message is speaking). The same action is a TalkBack custom action next to Copy / Retry /
  Delete. While speaking, a voice status bar above the composer shows an animated
  `LoadingIndicator`, "Reading Hermes's reply" and a **Stop** button. Read aloud appears only
  after the text-to-speech engine has initialised with a usable language.
- **Chat options → Voice** (toggleable list rows with switches):
  - *Voice mode*: each new agent reply is read aloud when its stream completes.
  - *Listen after replies* (needs Voice mode): after speaking, voice typing (T2-F1) starts
    automatically, but only if microphone access is already granted. Otherwise the bar shows
    "Microphone access is off, so voice mode can't listen after replies" once and nothing starts.
  - *Send dictated messages automatically* (needs Listen after replies, default off): the
    hands-free dictation is sent without tapping Send, **except** empty text, `/commands`, or
    when the composer could not submit (streaming, T6 send cooldown, attachments, disabled). Then
    the text stays in the composer and the bar shows "Dictated text is ready to send".
  - *Prefer on-device speech recognition* (T2-F1).
- With voice mode on, the bar shows "Voice mode on", "Speaking…" or "Listening…", a **Stop**
  button (ends the current speak/listen cycle) and a **Close** button ("Turn off voice mode").
- **Stops on interaction**: any touch on the chat screen, typing in the composer, tapping the mic,
  sending, switching conversation, leaving Chat or backgrounding the app stops speech at once
  and cancels that cycle's auto-listen.
- If audio focus is refused (phone call, or the app is not in the foreground on Android 15+),
  nothing is spoken and the bar shows "Can't play audio right now" for that reply.
- No TTS engine or language: Read aloud is hidden and the Voice mode switch is disabled with
  "Text-to-speech isn't available on this device" or "Text-to-speech isn't available for
  <language>; install voice data in system settings" (informational, no deep link).

## How it works

| Piece | File |
| --- | --- |
| TTS + audio focus | `voice/SpeechPlaybackController.kt` (`SpeechPlaybackController`, `PlaybackState`) |
| Markdown → speech text, chunking | `voice/SpeakableText.kt` (`speakableText`, `chunkForSpeech`) |
| Preferences | `prefs/VoicePreferences.kt` (DataStore `awwal_voice_settings`, created with T2-F1) |
| Voice mode logic (auto-read, auto-listen, auto-send, stops) | `ui/voice/VoiceModeController.kt` (`rememberVoiceMode`, `VoiceModeHandle`, `AutoReadTracker`, `VoiceBarStatus`) |
| Status bar | `ui/voice/VoiceStatusBar.kt` |
| Settings rows | `ui/voice/VoiceSettingsGroup.kt` |
| Context menu / a11y action | `ui/chat/MessageContextMenu.kt` (`onReadAloud`, `isSpeaking`, `onStopReading`) |
| Threading | `ui/chat/ChatBubble.kt`, `ui/chat/ChatTimeline.kt`, `ui/chat/ChatShell.kt` (`voiceStatus` slot, `onUserInteraction` observer) |
| Wiring | `ui/chat/ChatIntegrationRoute.kt` |
| Dictation hook | `ui/voice/ComposerDictation.kt` (`ComposerDictationHandle.finalResults`, `DictationResult.autoStarted`) |
| Icons / tags | `ic_volume_up.xml`, `ic_record_voice_over.xml` (`AwwalIcons.VolumeUp`, `RecordVoiceOver`); `ChatTestTags.VoiceStatusBar = "chat_voice_status_bar"` |

### Playback

- `TextToSpeech(context, onInit)`. On `SUCCESS`: `setAudioAttributes(USAGE_ASSISTANT,
  CONTENT_TYPE_SPEECH)`, `setOnUtteranceProgressListener`, `setLanguage(locale)`
  (`LANG_MISSING_DATA` / `LANG_NOT_SUPPORTED` → `Unavailable(Language)`); failure →
  `Unavailable(Engine)`.
- One `AudioFocusRequest(AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)` with the same attributes,
  `setWillPauseWhenDucked(true)`, `setAcceptsDelayedFocusGain(false)` and a main-thread
  `OnAudioFocusChangeListener`. That same instance is used to request focus right before speaking
  and to abandon it on completion, stop, error or focus loss.
- `speak(key, text)`: `stop()` the previous reply (latest wins) → request focus (anything but
  `GRANTED` → `FocusDenied`, nothing spoken) → `chunkForSpeech(text, getMaxSpeechInputLength())` →
  `speak(chunk, QUEUE_FLUSH | QUEUE_ADD, null, "$key#$generation#$i")`.
- `UtteranceProgressListener` callbacks are posted to the main handler. `onDone` of the last
  chunk abandons focus and emits `completed(key)`. `onError` / `onStop` on *any* chunk first call
  `tts.stop()`, which flushes the chunks still queued in the engine, and then abandon focus
  without `completed`. A `tts.speak` that returns `ERROR` mid-queue does the same. No audio
  keeps playing without focus or out of reach of Stop. Focus `LOSS`, `LOSS_TRANSIENT` or `LOSS_TRANSIENT_CAN_DUCK` → `stop()`, with no
  auto-resume.
- `shutdown()` on dispose of the chat route. `stop()` on `ON_STOP`.

### Voice mode

- **Auto-read** (`AutoReadTracker`): speaks only on an observed `Loading/Streaming → Done(text)`
  transition with non-blank text, where the run was observed starting in the same
  `conversationDraftKey(agent, session)`. Restored history (`Idle → Done`), `Stopped`/`Error`
  runs and runs that finish after a conversation switch are never spoken. Key:
  `auto:<agent:session>:<last AgentText index>`.
- **Auto-listen**: on `completed(key)` for an `auto:` key, when Listen after replies is on →
  `dictation.startIfPermitted()` (never requests a permission).
- **Auto-send**: on `DictationResult(autoStarted = true)` with Send automatically on → if the
  composer text is non-empty, not a `/command`, and `canSubmit()` (composer enabled, not
  streaming, no `sendCooldown`, no attachments) → the route's normal submit path
  (`ChatIntent.SendMessage` via `sendFromComposer`) and `clearText()`. Otherwise the text stays
  (critic fix: never clear text the ViewModel would reject).
- **Stops**: `ChatShell` observes every touch-down with
  `pointerInput { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = Initial) } }`
  without consuming it. The route stops speech on composer text changes (`snapshotFlow`), in
  `sendFromComposer`, and on `activeDraftKey` change.
- Bottom bar order (agreed with T3): edit banner (T3) → `voiceStatus` slot → composer.

No Room, Gateway or ViewModel change. Auto-read observes `ChatUiState.streamingState`; the voice
layer persists no reply text.

## Official references

- https://developer.android.com/reference/android/speech/tts/TextToSpeech — init listener,
  `shutdown()`, `<queries>` `TTS_SERVICE`, async `speak` with utterance IDs,
  `getMaxSpeechInputLength()`, `QUEUE_FLUSH`/`QUEUE_ADD`, `setAudioAttributes`, `setLanguage` results.
- https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener — callbacks on
  multiple threads, `onStop`.
- https://developer.android.com/media/optimize/audio-focus — request immediately before playing,
  same request to abandon, pause (not duck) spoken content, no auto-resume after loss, API 35+
  foreground requirement, `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`.
- https://developer.android.com/reference/android/media/AudioAttributes — `USAGE_ASSISTANT`, `CONTENT_TYPE_SPEECH`.
- https://developer.android.com/training/permissions/requesting — auto-listen only with an existing grant.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — custom actions,
  polite live region, cleared indicator semantics.
- https://developer.android.com/reference/kotlin/androidx/compose/material3/LoadingIndicator.composable — indeterminate indicator.
- Material 3 1.5.0-beta02 sources: `ListItem(checked, onCheckedChange, …)` toggleable overload.

## Configuration

Chat options → Voice: Voice mode, Listen after replies, Send dictated messages automatically
(all default off, dependent rows disabled until their parent is on), Prefer on-device speech
recognition. They are stored in `awwal_voice_settings.preferences_pb` and not backed up
(`allowBackup=false`). Voice, rate and pitch come from the system TTS settings.

## Accessibility

- "Read aloud" / "Stop reading" `CustomAccessibilityAction` on assistant bubbles only.
- Status text is a polite live region with infrequent changes ("Listening…" is not, because the
  composer already announces it). `LoadingIndicator` semantics are cleared.
- Toggle rows use `ListItem(checked)` (toggleable semantics, role checkbox). The `Switch` has
  `onCheckedChange = null`, so there is no duplicate focus stop.
- The Voice mode row explains that TTS uses `USAGE_ASSISTANT` and may overlap with TalkBack.
- Stop (`FilledTonalIconButton`) and Close (`IconButton`) are 48 dp, one swipe from the composer.

## Tests

- `src/test/java/com/universal/messenger/voice/SpeakableTextTest.kt` (8): code fence omission
  (also code-only replies), link labels / bare URLs / autolinks, emphasis, inline code, heading,
  quote and list stripping, whitespace collapse, `chunkForSpeech` sentence / whitespace / hard
  splits and max-length invariants.
- `src/test/java/com/universal/messenger/voice/SpeechPlaybackControllerTest.kt` (10, Robolectric
  `ShadowTextToSpeech` / `ShadowAudioManager`): unusable before init and `Unavailable` on
  failure; missing language; focus request (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`,
  `USAGE_ASSISTANT`, `CONTENT_TYPE_SPEECH`, pause-when-ducked, no delayed gain, same instance);
  spoken text and `QUEUE_FLUSH`; chunking with `QUEUE_ADD`; `FocusDenied` speaks nothing;
  `AUDIOFOCUS_LOSS_TRANSIENT` → stopped + same request abandoned; last `onDone` → abandon +
  `completed`; stop emits nothing; `shutdown()` → `isShutdown`;
  `midQueueChunkErrorFlushesQueueAndAbandonsFocus` (`onError` on chunk 0 of N → `isStopped`, same
  request abandoned, `Ready`, nothing completed).
- `src/test/java/com/universal/messenger/ui/voice/AutoReadTrackerTest.kt` (3): transition rules.
- `src/test/java/com/universal/messenger/ui/voice/VoiceModeAutoReadTest.kt` (14, Robolectric
  Compose, NATIVE graphics): `Streaming → Done` spoken (sanitised); restore not spoken; session
  switch not spoken; voice mode off not spoken; stop stops the engine. End to end with `ChatShell`
  wired like the route (`onUserInteraction = voiceMode::stop`):
  `touchOnTimelineStopsSpeechAndAbandonsFocus` (`readAloud` → speaking, then
  `performTouchInput { down(center); up() }` → `isStopped`, the controller's own `focusRequest`
  is abandoned, and `speakingKey == null`); `longPressOnSpeakingBubbleOffersStopReading`;
  `longPressOnSilentBubbleOffersReadAloud`. Also: hands-free dictation auto-sent and cleared;
  **cooldown → nothing sent and text kept** with "ready to send"; **update gate
  (`newRunsBlocked`) → nothing sent and text kept**; `voiceAutoSendAllowed` gate table; slash
  commands never auto-sent; auto-listen without permission shows the hint. To keep speech "in
  progress", the tests detach the utterance listener after init, because Robolectric's TTS shadow
  otherwise completes every utterance on the next looper idle.
- `src/test/java/com/universal/messenger/ui/chat/MessageContextMenuReadAloudTest.kt` (4): assistant
  bubble exposes "Read aloud", speaking bubble "Stop reading", user bubble neither, and the action
  invokes the callback.
- `src/test/java/com/universal/messenger/prefs/VoicePreferencesTest.kt` (2, from T2-F1): defaults and dependency enforcement.
- Screenshots (`ComposerScreenshotTest`): `voice-status-speaking-light`,
  `voice-status-listening-dark`, `chat-options-voice-light` (the Voice group rendered directly,
  because `ModalBottomSheet` windows are not captured by `onRoot`).

Run: `./gradlew testDebugUnitTest lintDebug assembleDebug compileDebugAndroidTestKotlin assembleRelease`.

## Manual verification (device)

1. Long-press an agent reply → Read aloud: speech plays, music from another app pauses or
   ducks, and the bar shows "Reading Hermes's reply". Stop ends it. Long-pressing the bubble being
   read stops speech (any touch does) and the menu offers "Stop reading".
2. Chat options → Voice → Voice mode on; send a message: the reply is read when its stream
   completes. Reopening the chat does not read old replies.
3. Touch the timeline, start typing, or press Home while speaking: speech stops immediately.
4. Enable Listen after replies with the mic permission granted: dictation starts after the
   reply (status bar mic indicator on Android 12+). Without the permission, the hint appears once.
5. Enable Send automatically: speak a sentence → it is sent. Say "slash reset", or dictate while a
   T6 cooldown is active or while a required app update blocks new runs → the text stays in the
   composer.
6. Receive a phone call while speaking: speech stops and does not resume.
7. Remove TTS voice data for the device language: the Voice mode switch is disabled with the explanation.
8. TalkBack: assistant bubbles list "Read aloud" in actions; the toggle rows read as one stop each.

## Known limitations / descoped

- Voice picker, speech rate and pitch (use the system TTS settings).
- Background playback, media notification or foreground service: Android 15 focus rules make
  background speech fail by design.
- Word highlighting through `onRangeStart`.
- Real audio output, focus interplay with other apps and TalkBack overlap: device only.
- Activity recreation (rotation) shuts down and recreates TTS, so speech stops.
- Auto-read keys use the last `AgentText` index until T3 provides `ChatMessage.AgentText.messageId`.
  `speakableText` can delegate to T3's `parseChatMarkdown(...).visibleText()` once T3 lands.

## Deviations from the spec

- `SpeechPlaybackController.speak(key, text)` takes text that is already sanitised.
  `rememberVoiceMode` calls `speakableText(markdown, codeBlockPlaceholder, linkPlaceholder)` with
  the placeholders from `strings.xml`. The constructor also takes a `locale` provider (testability).
- `rememberVoiceMode` takes explicit inputs (`settings`, `streamingState`, `sessionKey`,
  `latestAgentIndex`, the dictation handle, the composer state, `canSubmit`, `onAutoSend`)
  instead of collecting `VoicePreferences` itself. The route collects the settings once with
  `collectAsStateWithLifecycle` and shares them with the options sheet.
- Auto-listen follows only auto-read (voice-mode) replies, not a manual Read aloud. Auto-send
  applies only to auto-started (hands-free) dictation cycles. This matches the spec's "F2
  hands-free is the only auto-send path".
- The bar's Stop calls `stopCycle()` (speech + voice-mode listening). Interaction stops call
  `stop()` (speech only), because dictation itself writes into the composer.
- `FilledTonalIconButton` uses `surfaceContainerHighest` as its container: the default tonal
  container equals the bar's `secondaryContainer` and would be invisible.
- Toggle rows add leading icons (`AwwalIconContainer`) and keep the same text colours when
  checked, so they match the other Chat options groups.
- Long-press menu and "stop on any touch": `ChatShell` stops speech on the first touch-down, so a
  long-press on the speaking bubble always stopped it before the menu opened, and the menu could
  only say "Read aloud". `MessageContextMenuHost` now records the bubble's speaking state in
  `detectTapGestures(onPress)`. While the down event is dispatched, that is still the last
  composed value. The touch menu then shows "Stop reading" for the bubble that was speaking, and
  choosing it keeps speech stopped. The touch has already stopped speech, as the
  any-touch-stops rule requires. TalkBack custom actions still use the live `isSpeaking`.
- Auto-send gate: `canSubmit` for voice mode is `voiceAutoSendAllowed(...)` in
  `ChatIntegrationRoute`. Besides the composer gate (enabled, not streaming, no cooldown, no
  attachments), it also requires `!newRunsBlocked`. When an update blocks new runs,
  `MainActivity` drops `SendMessage`, so hands-free text now stays in the composer with "ready to
  send" instead of being cleared and lost.
- The "Listening…" text in the bar is not a live region (the composer status line already
  announces it), to avoid double announcements.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: TextToSpeech, UtteranceProgressListener, audio focus,
  AudioAttributes links.
- `android-client-shell/README.md`: "Voice mode and Read aloud" section, the device checklist
  above, and the rotation note (speech stops on activity recreation).
- `agents.md` "Current Mobile Surface": "read aloud / voice mode".

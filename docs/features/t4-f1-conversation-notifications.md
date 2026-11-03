# T4-F1 — Conversation notifications (MessagingStyle, direct reply, mark as read) (Android)

Track: T4 system integrations. Component: `android-client-shell/`. No gateway or cloud change.

This change also lands the T4 shared foundation (spec section 0): conversation keys, explicit
launch intents, launch routing, the active-gateway resolver, the visible-conversation tracker and
the `ConversationSurfaceEvents` coordinator that T4-F2 (shortcuts) and T4-F3 (widget) extend.

## What it does (user-facing)

- When an agent run that was **started on this device** finishes with text while you are not
  looking at that conversation (app in the background, or open on another screen), Android shows
  a conversation notification: agent avatar (initials on the agent colour) and name, conversation
  title, the unread agent messages and up to two earlier messages as history. Sources:
  - the in-app stream (`ChatViewModel`) when it completes after you left or backgrounded the app;
  - `AgentRetryWorker` completions (offline/queued retries, recovered runs, notification replies).
- When a run pauses for **approval**, the same conversation notification is re-posted on the
  **Approval requests** channel with "Needs your approval: <title>". Tapping opens the
  conversation, where the existing approval UI is shown (no inline Approve/Deny).
- Actions (two, none duplicating the tap):
  1. **Reply** (inline text field, "Message <agent>"). The reply is stored and sent through the
     app's normal retry path. The notification stays and shows your message appended. Not offered
     on approval notifications.
  2. **Mark as read** — marks the conversation read, removes the notification and the Home badge.
- Tapping the notification opens that exact conversation. Opening the conversation in the app also
  removes its notification and marks it read.
- Lock screen: content hidden; the public version says "New reply from <agent>" ("Approval request
  from <agent>" for approvals).
- Home unread badges are now real: they count agent messages newer than the last time you had the
  conversation open (or used Mark as read). Existing conversations start read after the upgrade.
- Settings → Chat → **Notifications** (renamed from "Delivery notifications"): "Agent replies,
  approvals and delivery alerts". The row still asks for `POST_NOTIFICATIONS` in context, or
  opens system notification settings.
- Reply failures keep the notification with an Awwal line instead of the reply:
  "Gateway changed. Open Awwal to review." (nothing stored), "Finish the Awwal update to send.",
  "This conversation is no longer available.", or "Couldn't send: the message is empty or longer
  than 8,000 characters. Open Awwal to retry."

## How it works

### Foundation (spec 0)

| File | Role |
| --- | --- |
| `conversations/ConversationKey.kt` | `(gatewayConfigId, agentId, sessionId)`; `shortcutId = "c_" + sha256("gw\0agent\0session").hex.take(40)`, also the notification tag and `LocusIdCompat`; `requestCode = shortcutId.hashCode()`. Validation: 64 lowercase hex gateway id; ids non-blank, ≤ 256 chars, no ISO control characters. `orNull()` for untrusted input. |
| `conversations/ConversationLaunch.kt` | `ConversationLaunchRequest { OpenConversation(key, source), NewChat(source) }`, `LaunchSource`, `ConversationLaunchValidation`, `ConversationLaunchIntents` (build / parse / `keyFrom`). |
| `conversations/ActiveGatewayResolver.kt` | The former `AgentRetryWorker.currentGatewayConfig()` logic (base URL override or build default, credential selection, `GatewayConnectionIdentity.id/legacyId`). `current()` / `observe()`. `from(context)` creates `GatewayPreferences` lazily (Keystore) on first collection. |
| `conversations/ConversationVisibility.kt` | `ConversationVisibility.visible: StateFlow<ConversationKey?>` (set on the main thread by `MainActivity`) and `ConversationLaunchState` (a `ViewModel` that keeps a launch until it is consumed, so rotation never re-delivers it). |
| `conversations/ConversationSurfaces.kt` | `ConversationSurfaceEvents` (cross-track contract) and the app-scoped coordinator `ConversationSurfaces` (`AwwalApplication.conversationSurfaces`, lazy; nothing starts in `onCreate`). Runs on `CoroutineScope(SupervisorJob() + Dispatchers.Default)` and never throws into callers. |

Launch intent contract (explicit only; no intent-filter is added):

```
component : com.universal.messenger/.MainActivity
action    : com.universal.messenger.action.OPEN_CONVERSATION | com.universal.messenger.action.NEW_CHAT
data      : awwal-internal://conversation/<shortcutId>       (OPEN only; distinct under filterEquals)
extras    : com.universal.messenger.extra.GATEWAY_CONFIG_ID (64 hex), .AGENT_ID, .SESSION_ID,
            .LAUNCH_SOURCE (NOTIFICATION | SHORTCUT | WIDGET | SHARE_TARGET)
flags     : FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP (MainActivity is singleTop → onNewIntent)
```

`parse()` accepts only explicit intents to `MainActivity` with these actions, requires the data
URI to name the same conversation as the extras, and never reads text extras (a launch can never
prefill or send).

Routing (`ui/navigation/AwwalNavigation.kt`): `AwwalNavHost(pendingLaunch, onLaunchConsumed,
onVisibleConversationChanged, launchValidator)`. A `LaunchedEffect(pendingLaunch,
initialContentLoaded)` waits for the first Room inbox emission, then `routeConversationLaunch()`:

- `OpenConversation` → `launchValidator(key)` (in `MainActivity`: resolver config id must equal
  the key's, and Room must have the `agent_sessions` row) → `navigateToChat(agentId, sessionId)`;
  otherwise pop to Home + `ChatIntent.ShowInlineMessage(…)`.
- `NewChat` → no agent: Home + `ChatIntent.ShowOnboarding`; else `navigateToChat(default, null)`
  then `ChatIntent.StartNewSession(default)` (active agent if connected, else `hermes`, else the
  first agent).
- `onLaunchConsumed()` clears `ConversationLaunchState`.

`navigateToChat` pops an open Chat entry, so a launch never nests Chat history; on cold start the
stack is Home → Chat. `navDeepLink`/`handleDeepLink` are deliberately not used (they would push
on top of the current stack).

Visibility: the Chat destination reports the applied conversation (keyed by back stack entry id,
so a replaced Chat's late dispose never clears its successor); leaving Chat reports
`(null, null)`. `MainActivity` feeds it into `ConversationVisibilityReporter`
(`conversations/ConversationVisibility.kt`) together with a `DefaultLifecycleObserver`
registered in `onCreate` (`onResume` / `onPause`). The reporter runs outside composition: on
ON_PAUSE it reports `null` synchronously from the lifecycle callback, on ON_RESUME it re-applies
the last navigation pair. This matters because Compose pauses the window recomposer's frame clock
at ON_STOP; a composition-driven signal (`collectAsState` + `LaunchedEffect`) could stay "visible"
in the background when ON_PAUSE and ON_STOP arrive without a frame in between (screen off), and a
background reply would then be marked read silently. On each change the activity sends
`ChatIntent.ConversationVisibilityChanged`, sets `ConversationVisibility`, and on API 30+
(`Activity.setLocusContext` is API 30; only `LocusId` is API 29) calls
`Activity.setLocusContext(LocusIdCompat(shortcutId).toLocusId(), null)` (or `null`).

### Data (Room 10 → 11)

- `AgentSessionEntity.lastReadAt: Long = 0`. `MIGRATION_10_11`:
  `ALTER TABLE agent_sessions ADD COLUMN lastReadAt INTEGER NOT NULL DEFAULT 0` then
  `UPDATE agent_sessions SET lastReadAt = lastActivityAt`. Exported `schemas/…/11.json`.
- `ChatDao.getInboxSummaries.unreadCount` = count of `senderType = 'AGENT'` rows with
  `timestamp > s.lastReadAt` (existing `(gatewayConfigId, agentId, sessionId, timestamp)` index).
- New `markSessionRead(gw, agent, session, readAt)` (`lastReadAt = MAX(lastReadAt, :readAt)`,
  monotonic) and `getRecentTextMessages(gw, agent, session, limit)` (USER/AGENT text, newest first).
- Every `upsertSession` in `ChatViewModel` keeps the marker: new sessions start read (`now`),
  Hermes session sync and the connected-agent default session keep the existing value.
- No DataStore keys, no network/API change.

### ViewModel (`viewmodel/ChatViewModel.kt`)

- New constructor parameter `surfaceEvents: ConversationSurfaceEvents? = null` (wired in
  `ChatViewModelFactory` to `AwwalApplication.conversationSurfaces`).
- `ChatIntent.ConversationVisibilityChanged(agentId, sessionId)`: marks the newly visible and the
  previously visible conversation read, emits `onConversationRead` and `onConversationOpened`.
- After `completeMessageWithResponse` returns `true` with a response (stream completion, recovered
  run, and a stop that turned out `COMPLETED`) and on the no-ledger `insertMessage(response)`
  path: visible → `markSessionRead(timestamp)`, otherwise `onAgentReply(...)`.
- Approval `ACTION_FRAME` (shared predicate `ActionFramePayload.isApprovalRequest()` /
  `APPROVAL_REQUEST_KIND`, also used by the worker) → `onApprovalRequested` when not visible.
- User message persisted → `onUserMessageSent`; `deleteSession` → `onConversationDeleted`;
  gateway configuration change → `onGatewayChanged(previousId)` (cancels all conversation
  notifications).
- Agent names use the T5-F3 local alias when set.

### Worker (`work/AgentRetryWorker.kt`)

Uses `ActiveGatewayResolver` for its gateway checks (behaviour unchanged). After a successful
completion with text: visible → `markSessionRead`, else `ConversationSurfaces.onAgentReply`; after
persisting an approval step: `onApprovalRequested` unless visible; `refreshSurfaces()` in
`finally`. Surface errors never change the work result.

### Notifications

- `notifications/AwwalNotifications.kt`: channels `awwal_agent_replies` ("Agent replies") and
  `awwal_agent_approvals` ("Approval requests"), both `IMPORTANCE_HIGH`; the never-posted legacy
  `awwal_agent_activity` channel is deleted once (only while it still exists).
  `postConversation(content)` (permission + `areNotificationsEnabled()` check, `SecurityException`
  caught), `cancelConversation(key)`, `cancelAllConversations()` (active notifications with id
  4200). Delivery/update notifications are unchanged.
- `notifications/ConversationNotificationBuilder.kt` (pure; unit tested):

```
tag = key.shortcutId, id = 4200; channel = awwal_agent_replies | awwal_agent_approvals
setSmallIcon(R.drawable.ic_stat_awwal)                     // untinted forum symbol
MessagingStyle(Person "You", key "awwal:user")
  .setConversationTitle(title.take(60)).setGroupConversation(false)
  .addHistoricMessage(≤ 2 rows at/before lastReadAt)
  .addMessage(rows after lastReadAt, newest last, ≤ 5, each text.take(1000))
setShortcutId(shortcutId) + setLocusId(LocusIdCompat(shortcutId)), CATEGORY_MESSAGE,
addPerson(agent Person: name, key "awwal:agent:<id>", bot, adaptive-bitmap avatar)
contentIntent = PendingIntent.getActivity(requestCode, openConversation(NOTIFICATION), UPDATE_CURRENT|IMMUTABLE)
setAutoCancel(true), setOnlyAlertOnce(content.silentUpdate), VISIBILITY_PRIVATE + public version, setWhen, PRIORITY_HIGH
Reply      = Action(ic_reply, "Reply", getBroadcast(UPDATE_CURRENT|MUTABLE on API 31+))
             + RemoteInput("com.universal.messenger.extra.TEXT_REPLY", label "Message <agent>")
             + SEMANTIC_ACTION_REPLY, showsUserInterface=false, allowGeneratedReplies=true
Mark read  = Action(ic_mark_chat_read, "Mark as read", getBroadcast(UPDATE_CURRENT|IMMUTABLE))
             + SEMANTIC_ACTION_MARK_AS_READ, showsUserInterface=false
```

  Action intents are explicit (`ConversationActionReceiver`), carry the key extras and the
  conversation data URI (distinct per conversation and per action). Avatars
  (`ConversationAvatars`) are 108 dp bitmaps with initials inside the 72 dp safe zone, cached per
  agent, generated locally.
- Alerting: new agent replies and approvals alert (`setOnlyAlertOnce(false)`), also when the
  conversation's notification is still in the shade. Only app-side re-posts over a notification
  that is already showing (the notification-reply echo and its failure line) set
  `ConversationNotificationContent.silentUpdate = true` → `setOnlyAlertOnce(true)` (the guide's
  "`setOnlyAlertOnce()` on updates").
- Agent names on every surface use the T5-F3 local alias first:
  `ConversationSurfaces.labels()` (worker and receiver posts) reads `AgentPreferencesStore`, the
  same order as `ChatViewModel.surfaceAgentName`, so a conversation's sender name does not switch
  between notifications.
- `ConversationSurfaces.postConversationNow()` always rebuilds content from Room
  (`getRecentTextMessages(limit = 8)` + `lastReadAt`), skips a visible conversation, and only
  terminal events post (never per token).

### Direct reply (`notifications/ConversationActionReceiver.kt`, `conversations/ConversationReplySender.kt`)

1. Manifest: `<receiver .notifications.ConversationActionReceiver exported="false" />`, actions
   `com.universal.messenger.action.CONVERSATION_REPLY` / `…CONVERSATION_MARK_READ`.
2. `onReceive` → `goAsync()`; work on `Dispatchers.IO` within an 8 s budget: `withTimeout(6_500)`
   for the action, then, if it threw or timed out, `withTimeout(1_500)` for
   `ConversationActionHandler.reportFailure()`; `finish()` in `finally`. The body is
   `ConversationActionHandler` (testable).
3. Reply: `RemoteInput.getResultsFromIntent()`; `ConversationReplySender.send()` validates
   (trimmed, non-blank, ≤ 8 000 chars = gateway `MAX_STRING_LENGTH`; key valid and data URI
   matching; `ActiveGatewayResolver.current().configId == key.gatewayConfigId`;
   `UpdatePreferences.blocksNewRuns(VERSION_CODE)` false; session row exists), inserts a `USER`
   row `deliveryStatus = "queued"` with `clientRequestId = "<agent>_<session>_<UUID>"`, updates the
   session summary, and calls `AgentRetryWorker.enqueue(…, initialDelayMillis = T6 cooldown
   remaining)`. The worker's T6 `cooldownGate` and claim/lease logic apply unchanged (unique work
   `awwal_retry_message_<id>`, `KEEP`, `NetworkType.CONNECTED`, exponential backoff; not expedited
   because the worker has no `getForegroundInfo()`).
   If `updateSessionSummary` or the enqueue throws after the row was inserted, the row is marked
   `failed` (so the timeline offers Retry) and the error propagates to the failure re-post.
4. The notification is re-posted quietly (same tag/id, `silentUpdate`) from Room, so the reply
   appears appended; on a rejected reply an "Awwal" line explains why (Reply is removed when the
   gateway changed or the conversation is gone). When the action throws or times out (Keystore,
   DataStore, Room or WorkManager error, slow cold start), `reportFailure` re-posts with
   "Couldn't send: something went wrong. Open Awwal to retry." and Reply kept, so the system's
   "sending" state never stays up. When nothing can be posted (the conversation is on screen, or
   notifications are off) the notification is cancelled instead of being left in that state.
5. `onUserMessageSent` (shortcut usage in T4-F2).
6. Mark as read: `markSessionRead(now)`, cancel, `refreshSurfaces()`.

## Official references relied on

- About conversations — https://developer.android.com/develop/ui/views/notifications/conversations
- Create a notification (direct reply, MessagingStyle, lock screen, update) — https://developer.android.com/develop/ui/views/notifications/build-notification
- Notification runtime permission — https://developer.android.com/develop/ui/views/notifications/notification-permission
- Notification channels — https://developer.android.com/develop/ui/views/notifications/channels
- Notifications design guidance — https://developer.android.com/design/ui/mobile/guides/home-screen/notifications
- Android 12 behavior changes (PendingIntent mutability, trampolines, exported) — https://developer.android.com/about/versions/12/behavior-changes-12
- Broadcasts (`exported="false"`, `goAsync`) — https://developer.android.com/develop/background-work/background-tasks/broadcasts
- Room migrations and testing — https://developer.android.com/training/data-storage/room/migrating-db-versions
- Navigation deep links (back stack, `singleTop` + `onNewIntent`) — https://developer.android.com/guide/navigation/design/deep-link
- WorkManager integration testing — https://developer.android.com/develop/background-work/background-tasks/testing/persistent/integration-testing

## Configuration

None. Channels are created in `AwwalApplication.onCreate` (`ensureChannels`). Users control the
channels in system settings (Settings → Notifications opens app notification settings once the
permission is granted).

## Tests

- `src/test/.../notifications/ConversationNotificationBuilderTest.kt` (Robolectric, sdk 36):
  title (60 chars), historic vs new split and order, persons, `shortcutId`, locus id,
  `CATEGORY_MESSAGE`, channel, private visibility + public text, auto-cancel, new replies and
  approvals alert while only `silentUpdate` re-posts are only-alert-once,
  actions (Reply semantic/RemoteInput/showsUserInterface/generated replies; Mark as read), approval
  variant (approval channel, no Reply, "Needs your approval: …"), 1 000-char truncation and 5-message
  cap, status line, distinct PendingIntents per conversation.
- `.../notifications/ConversationActionReceiverTest.kt` (Robolectric + `Room.inMemoryDatabaseBuilder`
  + `WorkManagerTestInitHelper`): one queued USER row with the `clientRequestId` prefix, unique
  work `awwal_retry_message_<id>` enqueued, notification re-posted with the reply appended; blank,
  8 001 chars (8 000 accepted), wrong gateway, update-blocked, deleted session; Mark as read sets
  `lastReadAt` and cancels (`ShadowNotificationManager`); a real `sendBroadcast` through `goAsync`;
  a forged data URI is ignored; an enqueue failure marks the row `failed` and `reportFailure`
  posts the "Couldn't send" line with Reply kept and only-alert-once; the same through a real
  broadcast; the reply echo is only-alert-once and a visible conversation leaves no notification;
  background labels and the notification Person use the local alias.
- `.../conversations/ConversationVisibilityReporterTest.kt` (JVM): nothing visible before
  ON_RESUME; ON_PAUSE clears synchronously and ON_RESUME re-applies the navigation pair;
  navigation changes reported once each; navigation while paused is held until resume.
- `.../viewmodel/ChatSurfaceEventsTest.kt` (JVM, `MainDispatcherRule`, recording fake): completion
  while not visible → one `onAgentReply` with agent/title/text (after `onUserMessageSent`); while
  visible → no event and `markSessionRead`; leaving marks read; approval frame →
  `onApprovalRequested`; delete → `onConversationDeleted`.
- `.../db/InboxUnreadCountTest.kt` (Robolectric + in-memory Room): only AGENT rows after
  `lastReadAt`, monotonic `markSessionRead`, gateway scoping, T3 truncate keeps `lastReadAt`,
  `getRecentTextMessages` order/filter.
- `.../db/Migration10To11RobolectricTest.kt`: builds the v10 schema from `schemas/…/10.json`, opens
  it with `ALL_MIGRATIONS` (Room validates against the v11 entities), checks
  `lastReadAt == lastActivityAt` and 0 unread; checks the exported `11.json` column.
- `src/androidTest/.../db/UniversalMessengerDatabaseMigrationTest.kt`:
  `migration10To11InitialisesLastReadAt` (`MigrationTestHelper`) and the full chain now validates
  version 11. Instrumented: compiled here (`compileDebugAndroidTestKotlin`), not run (no emulator).
- `.../conversations/ConversationLaunchIntentsTest.kt`: build/parse round trips, static shortcut
  intent, bad hex/blank/oversized/control-char ids, foreign action, missing/foreign component,
  missing or mismatched data, `filterEquals` distinctness, stable `shortcutId`.
- `.../ui/navigation/ConversationLaunchRoutingTest.kt` (Robolectric Compose + `TestNavHostController`,
  new `testImplementation(libs.androidx.navigation.testing)`): Home → [Home, Chat]; Chat A → Chat B
  replaces (same depth); cross-gateway → Home + inline message; deleted → back to Home; New chat →
  Chat + `StartNewSession`; no agents → onboarding; waits for `initialContentLoaded`; visibility
  reports.
- Lint (`lintDebug`): 0 errors; no `UnspecifiedImmutableFlag`, `NotificationPermission` or
  `ExportedReceiver` findings.

## Manual verification (real device)

1. Install a debug build on Android 13+; Settings → Chat → Notifications → allow.
2. Open a Hermes chat, send a prompt that takes ~10 s, press Home. When it finishes, a
   notification appears in the Conversations section with the avatar, title and reply.
3. Expand it → Reply "thanks" → the field closes, the notification stays with "thanks" appended;
   the chat shows the message queued then sent, and a new reply notification follows.
4. Mark as read → notification disappears; the Home badge drops to 0.
5. Tap a notification while Chat B is open → Chat A replaces it; Back returns to Home.
6. Lock the screen → content hidden ("New reply from Hermes").
7. Trigger an approval (e.g. a shell command) and background the app → "Needs your approval: …"
   on the Approval requests channel, no Reply action; tap → approval sheet in Chat.
8. Long-press the notification → conversation controls ("Priority"; no "Bubble").
9. Switch the gateway, then reply from an old notification → "Gateway changed. Open Awwal to review."

## Known limitations / descoped

- No push for Hermes-originated messages (Telegram sync, cron jobs): there is no FCM channel or
  background polling; only runs started on this device notify.
- No inline Approve/Deny (approvals need full payload review in Chat).
- No bubbles, no manual group summary (Android auto-groups).
- Until T4-F2 publishes long-lived shortcuts, notifications carry the shortcut id but the system
  treats them as conversations only once the matching shortcut exists.
- Real-device verification of the conversation space / priority conversations was not possible
  here (no emulator/KVM); the instrumented migration test is compiled only.

## Deviations from the spec

- `ConversationNotificationBuilder` and `ConversationAvatars` live in their own file
  `notifications/ConversationNotificationBuilder.kt` instead of inside `AwwalNotifications.kt`.
- `ConversationLaunchIntents.parse(context, intent)` takes a `Context` (package/component check and,
  in T4-F2, shortcut lookup for `EXTRA_SHORTCUT_ID`).
- `AwwalNavHost` gets one more defaulted parameter, `launchValidator`, so the gateway/Room checks
  of rule 0.2 run in `MainActivity` (Room/DataStore) while routing stays testable; the launch also
  waits for `uiState.initialContentLoaded`.
- `ReplyResult` has a fifth case, `ConversationUnavailable` (deleted session), which the spec's
  edge-case table describes but its enum omitted.
- The approval notification's public version says "Approval request from <agent>" instead of
  "New reply from <agent>"; failure lines are shown as an "Awwal" sender rather than the agent.
- `FLAG_MUTABLE` is applied on API 31+ only (it does not exist before; mutable is the default
  there).
- The reply does not mark the conversation read (so the appended reply and the unread replies
  stay visible); Mark as read or opening the chat does.
- Leaving a visible conversation also marks it read (messages synced while it was on screen).
- Added a Robolectric migration test besides the instrumented one, so the migration actually runs
  in CI without a device.
- The spec's builder sketch sets `setOnlyAlertOnce(true)` unconditionally; it is applied only to
  app-side re-posts (`silentUpdate`), matching the spec's own intent ("re-posts after a reply don't
  re-alert") and the guide's "`setOnlyAlertOnce()` on updates", so a second agent reply alerts.
- `setLocusContext` is gated to API 30 (`Build.VERSION_CODES.R`), not the spec's API 29+: the
  SDK's `platforms/android-37.0/data/api-versions.xml` lists
  `Activity.setLocusContext(LocusId, Bundle)` with `since="30"` (only `android.content.LocusId` is
  29), and lint's `NewApi` check fails a Q gate. On Android 10 the notification and shortcut still
  carry the locus id; only the in-app annotation is skipped.
- The receiver's 8 s budget is split 6.5 s (action) + 1.5 s (failure re-post) so a failure line can
  still be posted within the broadcast limit.
- A notification reply while its conversation is on screen cancels the notification (nothing is
  posted for a visible conversation) rather than leaving the system "sending" state up.

## Shared docs to update

- `android-client-shell/README.md`: Room schema 11; conversation notifications in Capabilities;
  manual smoke steps above (notification reply, mark read, tap routing).
- `agents.md` Required Smoke Checks: notification reply, notification tap routing.
- `docs/OFFICIAL_DOCUMENTATION.md`: conversations / build-notification / channels /
  notification-permission / broadcasts guide links.

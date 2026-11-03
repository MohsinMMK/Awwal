# T4-F2 — Conversation shortcuts: dynamic, Direct Share, static "New chat", pinned (Android)

Track: T4 system integrations. Component: `android-client-shell/`. No gateway or cloud change.
Builds on the T4 foundation from [T4-F1](t4-f1-conversation-notifications.md).

## What it does (user-facing)

- Long-pressing the Awwal launcher icon shows **New chat** (static) and up to **3 recent
  conversations** (dynamic, long-lived conversation shortcuts). Tapping a conversation opens it;
  New chat opens Chat with a fresh session for the active (or Hermes) agent.
- Hermes conversations appear as **Direct Share targets** in the Android Sharesheet. Choosing one
  opens that conversation with the shared text/file staged in the composer through the existing
  share flow (no extra picker).
- Home row overflow menu (and long press) gains **Add to Home screen** when the launcher supports
  pinning. The system confirmation appears; the pinned shortcut opens the conversation.
- Shortcuts follow the inbox: renamed conversations get new labels, archived ones leave the recent
  set, deleted ones are removed (a pinned copy is disabled with "This conversation was deleted").
  After a gateway change, old shortcuts stay but opening one shows "This conversation belongs to a
  different gateway connection." instead of the wrong data.
- Conversation notifications (T4-F1) now resolve to their long-lived shortcut, so Android shows
  them in the Conversations section with conversation controls.

## How it works

### `conversations/ConversationShortcutPublisher.kt`

```
id          = ConversationKey.shortcutId                 (stable hash; never reused)
shortLabel  = title if ≤ 10, else agentName if ≤ 10, else title.take(9) + "…"
longLabel   = title if ≤ 25, else title.take(24) + "…"
intent      = ConversationLaunchIntents.openConversation(ctx, key, SHORTCUT)   (explicit, action set)
icon        = IconCompat.createWithAdaptiveBitmap(108 dp avatar, initials in 72 dp safe zone)
person      = agent Person (same as the F1 notification)
flags       = setLongLived(true), setIsConversation(), setLocusId(shortcutId), setRank(index)
categories  = {"com.universal.messenger.category.CONVERSATION_SHARE_TARGET"} for agentId == "hermes" only
extras      = PersistableBundle { gatewayConfigId, agentId, sessionId }
usage push  = addCapabilityBinding("actions.intent.SEND_MESSAGE") on sent messages,
              addCapabilityBinding("actions.intent.RECEIVE_MESSAGE") on replies/approvals,
              then ShortcutManagerCompat.pushDynamicShortcut, then trim the dynamic set to the cap
recent set  = non-archived inbox rows of the active gateway, lastActivityAt within 30 days,
              pinned first then most recent, take(min(3, getMaxShortcutCountPerActivity − 1)),
              setDynamicShortcuts only when the (id, label, rank) list changed and
              !isRateLimitingActive
remove      = removeDynamicShortcuts + removeLongLivedShortcuts + disableShortcuts(message)
pin         = isRequestPinShortcutSupported → requestPinShortcut(shortcut, null)
resolve     = getShortcuts(FLAG_MATCH_DYNAMIC | FLAG_MATCH_CACHED | FLAG_MATCH_PINNED) → extras → key
```

All calls are wrapped: platform `RuntimeException`s (rate limiting, locked user, limits) are
logged by type only and never thrown.

### Wiring (`conversations/ConversationSurfaces.kt`)

- `onAgentReply` / `onApprovalRequested`: push RECEIVE usage **before** posting the notification so
  `setShortcutId` resolves; `onUserMessageSent`: push SEND usage; `onConversationOpened`:
  `reportShortcutUsed`; `onConversationDeleted`: remove; `refreshSurfaces`: republish the recent set.
- `ensureSyncStarted()` (idempotent, called from `MainActivity.onCreate`): collects
  `ActiveGatewayResolver.observe()` → `flatMapLatest` `chatDao.getInboxSummaries(configId)` →
  `debounce(1 s)` → `distinctUntilChanged()` → `publishRecent`. This re-publishes on every launch
  (dynamic shortcuts are not preserved across restore) and after renames/pins/archives.
- Agent names: the inbox is combined with the gateway's T5-F3 local aliases
  (`AgentPreferencesStore.observe(configId)`, via `ConversationSurfaces.withAliases`) before
  `publishRecent`, and `labels()` / `requestPin` / ViewModel usage pushes use the same alias. The
  sync's `(id, shortLabel, rank)` comparison therefore matches the usage push, so it no longer
  rewrites the label and Person back to the Room name (dropping the capability binding) on every
  message. The widget rows use the same aliases.

### Static shortcut and share target (`res/xml/shortcuts.xml`)

- `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts" />` inside the
  LAUNCHER `MainActivity`.
- `new_chat`: icon `@drawable/ic_shortcut_new_chat` (`<adaptive-icon>`: brand background +
  untinted `add_comment` foreground inset to the safe zone), short "New chat", long "Start a new
  chat", intent action `com.universal.messenger.action.NEW_CHAT` targeting `MainActivity`.
- `<share-target android:targetClass="com.universal.messenger.MainActivity">` with `text/plain`,
  `image/*`, `application/*` (mirrors the existing SEND filters) and the
  `CONVERSATION_SHARE_TARGET` category.

### Direct Share flow

1. The Sharesheet sends `ACTION_SEND(_MULTIPLE)` with `ShortcutManagerCompat.EXTRA_SHORTCUT_ID`.
2. `ConversationLaunchIntents.parse()` resolves the id through the publisher (unknown → `null`).
3. `MainActivity.handleShareIntent` keeps the existing payload parse, validates the target (Hermes,
   active gateway, session exists) and sends
   `ChatIntent.ApplySharedContent(text, attachment, target = ShareTarget(agentId, sessionId))`.
   An invalid target falls back to the old flow (new Hermes chat) with an inline message. Share
   targets are never offered to the launch router.
4. `ChatUiState.pendingShareTarget`; the NavHost pending-share effect navigates to the target
   instead of `hermes`/`null`. The consumption gate is unchanged (Hermes + matching non-null
   session), which the target session satisfies directly, so "pending share clears only after
   consumption" still holds. `ClearPendingShare` also clears the target.

### Home menu

`SummaryRow`'s `DropdownMenu` gets `DropdownMenuItem(text = "Add to Home screen", leadingIcon =
AwwalIcons.AppShortcut (decorative), onClick)` only when `canPinShortcuts`. The flag and callback
travel `MainActivity` → `AwwalNavHost(canPinShortcuts, onPinConversationShortcut)` →
`SystemSurfaceBindings` → `AwwalAppShell` → `HomeInboxScreen` → `InboxSwipeRow` → `SummaryRow`.
`MainActivity` builds the key with `ChatViewModel.conversationKeyFor()` and calls
`requestPin` (callback `IntentSender` = `null`; the guide notes there is no callback on refusal).

## Official references relied on

- Create shortcuts — https://developer.android.com/develop/ui/views/launch/shortcuts/creating-shortcuts
- Shortcut best practices — https://developer.android.com/develop/ui/views/launch/shortcuts/best-practices
- Direct Share targets — https://developer.android.com/develop/ui/compose/sharing/direct-share-targets
- About conversations — https://developer.android.com/develop/ui/views/notifications/conversations
- Navigation deep links (back stack, `singleTop`) — https://developer.android.com/guide/navigation/design/deep-link
- Menus in Compose — https://developer.android.com/develop/ui/compose/components/menu

## Configuration

None. New strings: `shortcut_new_chat_short`, `shortcut_new_chat_long`,
`shortcut_disabled_deleted`, `home_add_to_home_screen`, `share_target_unavailable`. New icons:
`ic_app_shortcut` (`AwwalIcons.AppShortcut`), `ic_shortcut_new_chat`, `ic_shortcut_new_chat_foreground`.

## Tests

- `src/test/.../conversations/ConversationShortcutPublisherTest.kt` (Robolectric sdk 36, real
  `ShortcutManagerCompat` on `ShadowShortcutManager`): label limits, long-lived + person + locus
  (read from the platform `ShortcutInfo`), Hermes-only share category, extras round trip, recent-set
  order / cap 3 / 30-day staleness / archived excluded, no republish when unchanged, republish on
  rename, SEND/RECEIVE capability bindings on usage pushes, an aliased usage push is not rewritten
  by the aliased sync (label and RECEIVE binding kept), dynamic set trimmed to the cap,
  removal and `resolve`, pin request with the stable id and unsupported launcher.
- `.../conversations/ConversationLaunchIntentsTest.kt`: `EXTRA_SHORTCUT_ID` resolves to a
  `SHARE_TARGET` request (fake resolver and the real shortcut lookup); unknown ids and plain shares
  return `null`.
- `.../attachments/ShareIntentParserTest.kt` (now Robolectric): payload parse unchanged with
  `EXTRA_SHORTCUT_ID`; empty shares ignored.
- `.../ui/navigation/ConversationLaunchRoutingTest.kt`: Direct Share target opens `[Home, Chat(s7)]`;
  a share without target keeps the new-Hermes-chat route; plus the F1 routing cases (no nested Chat).
- `.../screenshots/AppScreensScreenshotTest.kt`: `homeRowMenuAddToHomeScreenLight/Dark` →
  `build/outputs/renders/home_row_menu_add_to_home_screen-{light,dark}.png` (the DropdownMenu popup
  window); a failed popup capture fails the test and the PNG is asserted to exist; reviewed
  visually.
- Lint: static shortcut intent has an action; shortcut icons are untinted; 0 errors.

## Manual verification (real device)

1. Install, connect a gateway, chat in two Hermes conversations and one OpenClaw conversation.
2. Long-press the launcher icon: "New chat" plus up to three recent conversations; tap one → that
   chat opens; Back → Home. Tap "New chat" → Chat with a fresh session.
3. Share text from another app: the Sharesheet shows the Hermes conversations (not OpenClaw); pick
   one → that conversation opens with the text in the composer.
4. Home → row menu → Add to Home screen → confirm; tap the pinned icon → the conversation opens.
5. Delete that conversation in Awwal → the pinned icon shows "This conversation was deleted".
6. Switch gateways and tap an old shortcut → "This conversation belongs to a different gateway
   connection." on Home.
7. Reply notification (T4-F1) → long-press it → conversation controls are available.

## Known limitations / descoped

- Google Shortcuts Integration Library / Assistant surfaces (optional per guide; extra
  dependency, no verification path here).
- Conversation status API (`ConversationStatus`) and Android 12 conversation widgets (need two
  devices to validate).
- `ChooserTargetService` back-compat (`androidx.sharetarget`): the Sharing Shortcuts API is the only
  supported path on 11+; minSdk 26 devices still get launcher shortcuts.
- Pinned shortcuts may be restored by the launcher after reinstall (backup is disabled); launch
  validation handles missing conversations.
- No real-launcher / Sharesheet verification was possible here (no emulator).

## Deviations from the spec

- `ShortcutInfoCompat` keeps capability bindings out of the platform `ShortcutInfo` capabilities
  and merges them into its categories (verified in core 1.19.1 bytecode); tests assert the
  categories. `isLongLived`/persons are read through the hidden platform getters in tests.
- `remove()` also calls `removeDynamicShortcuts` before `removeLongLivedShortcuts` (same effect on
  API 30+; Robolectric's shadow implements the long-lived removal as a no-op).
- `pushUsage` trims the dynamic set back to 3 after `pushDynamicShortcut`, so at most 4 shortcuts
  (1 static + 3 dynamic) are ever published.
- Screen hooks are carried by a small `SystemSurfaceBindings` holder from `AwwalNavHost` down to
  the screens instead of one parameter per screen; `AwwalNavHost` itself has the spec's
  individual defaulted parameters.
- `ConversationLaunchIntents.parse()` takes an optional `resolveShortcut` function (default: the
  publisher) so share resolution is testable.
- An invalid Direct Share target shows "That conversation is no longer available. The shared
  content opens in a new Hermes chat."

## Shared docs to update

- `android-client-shell/README.md`: Capabilities (launcher, Direct Share and pinned conversation
  shortcuts); manual smoke steps above.
- `agents.md` Required Smoke Checks: shortcut launch (static New chat + conversation), Direct Share.
- `docs/OFFICIAL_DOCUMENTATION.md`: shortcuts / best practices / Direct Share guide links.

# T3-F2 — Edit the last user message and regenerate the last response (Android)

Track: T3 chat timeline rendering, editing and search. Component: `android-client-shell/`.
The gateway side (`POST /api/agents/:agentId/sessions/:sessionId/rewind`, the `rewind` runtime capability and
the `prefill` command type) is documented in
[`t3-f2-edit-regenerate-rewind.md`](t3-f2-edit-regenerate-rewind.md); read both files for the full feature. This
client is built and tested strictly to that contract with Ktor `MockEngine` and fake DAOs.

## What it does (user-facing)

Only the **last** user turn can be changed (Hermes rewinds from the end; there is no edit-in-place API).

- **Native Hermes session** (agent advertises `runtimeCapabilities.rewind`, session is a stored Hermes
  session, nothing is streaming/loading, gateway not offline/needing reconnect, last user row `sent`):
  - Long-press your last message → **Edit** (TalkBack action "Edit message"). The composer is filled with the
    message, the previous draft is saved, and an edit banner appears above the composer: Edit icon,
    "Editing message", the original text on one line, and a close button "Cancel editing".
  - Cancel (close button or system Back, consumed before Chat pops) restores the previous draft.
  - Send → dialog **"Replace your last message?"** — "Hermes will remove your last message and its reply, then
    answer the edited message. This can't be undone." — **Replace and send** / **Keep editing** (Keep editing puts
    the text back in the composer). On confirm the banner shows a Material 3 Expressive `LoadingIndicator` and
    "Updating conversation…", the composer is disabled, then the old turn disappears and the edited message
    streams a new reply.
  - Long-press the newest agent reply → **Regenerate response** → dialog **"Regenerate response?"** — "Hermes
    will remove its last reply and answer your last message again. The current reply can't be restored." —
    **Regenerate** / **Cancel**. Hermes' returned prefill text is resent.
- **Failed or queued last message** (any agent): **Edit** updates the stored text and retries it (no dialog);
  snackbar "Retrying message". When the text changed, a fresh `clientRequestId` is written (the gateway binds an
  id to its payload).
- **Other agents / legacy local chats**: **Edit as new message** copies the text into the composer; the banner
  says "Earlier messages stay in this conversation." Sending creates a new message; nothing is deleted and no
  Regenerate is offered.
- While a run streams or a session is being prepared, no Edit/Regenerate is offered.
- **Typed `/undo`**: the gateway marks it dangerous, so the existing command confirmation appears; the result
  (`type: "prefill"`) fills the composer **without sending**, shows Hermes' notice inline, and prunes the local
  rows Hermes removed.

Failure messages (snackbar):

| Case | Message | Edit mode |
| --- | --- | --- |
| 409 `SESSION_BUSY` | Hermes is still working on a reply. Stop it or wait, then try again. | kept |
| 409 `TRANSCRIPT_DIVERGED` / `NOTHING_TO_UNDO` | This conversation changed on another device. Review the latest messages. (history re-synced) | exited, text kept in composer |
| 400/404/502/503/transport | Couldn't reach Hermes. Nothing was changed. | kept |
| 501 `REWIND_UNSUPPORTED` | This agent can't replace messages. Send it as a new message instead. | switched to "Edit as new message" |
| no Hermes id yet (after one sync) | This message is still syncing with Hermes. Try again in a moment. | kept |
| rewind ok, new run blocked (update required, T6 cooldown) | Hermes removed your last message. Your text is in the composer. Send it when ready. | exited |
| failed/queued row changed meanwhile | This message changed. Review it before sending. | exited |

## How it works

| Piece | File |
| --- | --- |
| DTOs, `HermesRewindException`, `rewindHermesSession` | `network/StreamProcessor.kt` |
| `rewind` capability (defaults to false for older gateways) | `model/RuntimeCapabilityModels.kt` |
| `AgentText.messageId`, `MessageEditMode`, `LastTurnEditState`, `MessageEditSession`, `ChatUiState.editingMessage`, derived `ChatUiState.lastTurnEdit`, `computeLastTurnEdit` | `viewmodel/ChatState.kt` |
| Intents `BeginEditMessage`, `CancelEditMessage`, `SubmitEditedMessage`, `RegenerateResponse` | `viewmodel/ChatIntent.kt`, `viewmodel/ChatInteractors.kt` |
| Flows (`beginEditMessage`, `cancelEditMessage`, `submitEditedMessage`, `submitUndeliveredEdit`, `regenerateResponse`, `rewindAndSend`), `prefill` command branch, authoritative history pruning, `syncActiveHermesHistory` | `viewmodel/ChatViewModel.kt` |
| DAO: `updateUndeliveredMessageText`, `deleteMessagesFrom`, `deleteThoughtsFrom`, `deleteAgentRunsFrom`, `@Transaction truncateConversationFrom`, `getLinkedRemoteIds` (`LinkedRemoteId`), `deleteMessagesByIds` | `db/ChatDao.kt`, `db/NoOpChatDao.kt` (no schema change, Room version unchanged) |
| Banner | `ui/chat/EditMessageBanner.kt` |
| Menu items + TalkBack actions | `ui/chat/MessageContextMenu.kt` |
| Flags `canEdit`, `editAsNewMessage`, `canRegenerate`; agent bubble `messageId` | `ui/chat/ChatModels.kt`, `ui/chat/ChatIntegrationRoute.kt` (`toChatShellState`) |
| Dialogs, send interception | `ui/chat/ChatIntegrationRoute.kt` |
| Banner slot, Back handling, composer disable | `ui/chat/ChatShell.kt` |
| Tags | `ChatTestTags.EditBanner`, `RegenerateDialog`, `ReplaceDialog` |

### Network contract (client side)

```
POST /api/agents/hermes/sessions/{sessionId}/rewind
{ "turns": 1, "expectedLastUserMessageId": "<remoteMessageId>", "clientRequestId": "rw_<uuid>" }
200 { "success": true, "sessionId": "...", "rewoundTurns": 1, "prefill": "...", "notice": "..." }
error { "success": false, "error": "<user-safe>", "code": "SESSION_BUSY|TRANSCRIPT_DIVERGED|NOTHING_TO_UNDO|REWIND_UNSUPPORTED|REWIND_FAILED|HISTORY_UNAVAILABLE|..." }
```

- The request carries no message text, only the opaque Hermes message id.
- `rewindHermesSession` uses `retryGatewayUrls` (safe: the gateway deduplicates by `clientRequestId`), but an HTTP
  error response is mapped, not retried: the response body is read from the response (or from
  `ResponseException.response` when `expectSuccess = true`) and `code` maps to `Busy`, `Diverged`,
  `NothingToUndo`, `Unsupported`; everything else (400/404/502/503, unreadable body, transport) is
  `Unavailable`. A 501 without a readable body is `Unsupported`.

### Rewind flow (`rewindAndSend`)

1. Guards: stable gateway, `newRunBlockReason`, no active stream/cancellation/session preparation, capability
   re-check (missing → switch to copy mode).
2. `editingMessage.isSubmitting = true` (regenerate uses `isLoading`), capture gateway and conversation revisions.
3. Load the row; if it has no `remoteMessageId`, sync the Hermes history once and reload.
4. `rewindHermesSession(sessionId, remoteId, "rw_" + UUID)`.
5. Success: `truncateConversationFrom(gateway, agent, session, row.timestamp, row.id)` (messages from the
   `(timestamp, id)` position, thoughts and agent runs from the timestamp), `touchSession`, clear edit mode, then
   `startAgentTask(text ?: prefill.ifBlank { row text })`. If the start is refused, the text goes to the composer.
6. If the gateway or conversation changed meanwhile, the result is dropped (edit mode leaves "submitting"); the
   next history sync prunes anything Hermes already removed.

### Authoritative history pruning

`syncHermesSessionHistory` now collects every remote message id. When pagination finished with `hasMore = false`
(not cut off by the 100-page limit) and at least one remote message exists, local rows whose `remoteMessageId` is
set but absent remotely are deleted. Unlinked rows (local notices, failed/queued sends, command echoes) are never
pruned. This also repairs `/undo` from Telegram/desktop and process death between rewind and local truncate.

## Official references

- https://hermes-agent.nousresearch.com/docs/reference/slash-commands — `/undo` removes the last exchange and is
  in the destructive-confirmation table; `/retry` resends.
- https://github.com/NousResearch/hermes-agent/blob/v2026.8.3/website/docs/developer-guide/programmatic-integration.md
  — TUI gateway method catalog (`command.dispatch`, `session.history`); no edit/truncate method.
- https://developer.android.com/develop/ui/compose/components/dialog — `AlertDialog` for confirming actions.
- https://developer.android.com/develop/ui/compose/components/menu — `DropdownMenuItem` with `leadingIcon`,
  `HorizontalDivider` between groups.
- https://developer.android.com/develop/ui/compose/components/snackbar — brief feedback.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — `CustomAccessibilityAction`,
  `liveRegion = LiveRegionMode.Polite`.
- https://developer.android.com/training/data-storage/room/accessing-data — `@Query` UPDATE/DELETE, `@Transaction`.
- https://ktor.io/docs/client-response-validation.html — `expectSuccess`, `ResponseException.response`.
- https://www.rfc-editor.org/rfc/rfc9110.html (§15.5.10 409, §15.6.4 503).

## Configuration

None on the client. The feature is hidden until the gateway manifest reports `runtimeCapabilities.rewind = true`
for the agent (Hermes-native bridge); older gateways keep "Edit as new message" and local undelivered edits.

## Tests

- `src/test/java/com/universal/messenger/viewmodel/ChatMessageEditTest.kt` (MockEngine + `FakeChatDao`, stateful
  mock Hermes history): rewind success posts the exact JSON (`turns`, `expectedLastUserMessageId`,
  `clientRequestId` pattern), truncates user/agent/thought/run rows and streams the edited text; regenerate
  resends the same prompt; Busy keeps edit mode and deletes nothing; Diverged re-syncs and exits with the draft
  kept; Unavailable keeps rows; Unsupported switches to copy mode; missing remote id syncs then explains; rewind
  ok + blocked send puts the text in the composer; LocalUndelivered rotates `clientRequestId` when the text
  changed and keeps it when unchanged, then retries; CopyToComposer sends without deleting; Cancel restores the
  draft; `prefill` command fills the composer without streaming and prunes; pruning removes only linked rows
  absent remotely and is skipped when pagination never finished.
- `viewmodel/LastTurnEditStateTest.kt`: `computeLastTurnEdit` across capability, `isRemote`, gateway status,
  streaming/loading, delivery status and ordering.
- `network/StreamProcessorRewindTest.kt`: request shape and path encoding; 409/501/502/503/404 bodies to the
  sealed exceptions; unreadable bodies; transport failure.
- `ui/chat/MessageContextMenuEditTest.kt` (Robolectric): Edit only on the last user bubble, Regenerate only on the
  last agent bubble, no Delete on agent bubbles, copy-mode label, hidden while loading, custom actions, regenerate
  dialog confirm/cancel, long-press menu.
- `ui/chat/EditMessageBannerTest.kt` (Robolectric): polite live region, close and system Back emit
  `CancelEditMessage` without finishing the activity, submitting state, replace dialog confirm / keep editing,
  copy mode submits without a dialog.
- Screenshots (`ChatTimelineFeaturesScreenshotTest`): `chat-edit-banner-light`, `chat-edit-banner-submitting-dark`,
  `chat-regenerate-dialog-dark` (dialog window) + `-window`, `chat-message-menu-light` (popup) + `-window`.

## Manual verification (device + gateway with the rewind route)

1. Open a Hermes conversation started in Awwal, send "Plan a 3-day trip", wait for the reply.
2. Long-press your message → Edit → change to "Plan a 2-day trip" → Send → Replace and send. The old exchange
   disappears and the new reply streams. Open the same session on desktop/Telegram: only the new exchange exists.
3. Long-press the reply → Regenerate response → Regenerate: one new reply replaces the old one.
4. While a reply streams, long-press: no Edit/Regenerate.
5. Turn on airplane mode, edit and confirm: "Couldn't reach Hermes. Nothing was changed."; the banner stays.
6. Send `/undo`: the confirmation dialog appears, then the composer holds your last message and nothing is sent.
7. With TalkBack, use the actions menu on your last message ("Edit message") and on the reply ("Regenerate response").

## Known limitations / descoped

- A live round trip against real Hermes and cross-surface (Telegram/desktop) visibility are verified only with the
  mock (release smoke checklist).
- `/undo N`, editing older messages, and undoing a rewind (Hermes has no restore API) are not supported.
- Edits preserve text only (attachments are not uploaded by this client yet).
- After a successful submit the composer is empty like any send; the pre-edit draft is restored only on cancel
  (the composer clears itself synchronously on send, so a restore would race it).
- Open product decision (left as proposed): rewind is allowed on Telegram/desktop-origin sessions, with the dialog
  as consent.

## Deviations from the spec

- `ChatUiState.lastTurnEdit` is a derived property (always consistent with the state) instead of a stored field
  recomputed by hand; "gateway stable" is approximated with `gatewayConnectionStatus` not `Offline` /
  `NeedsReconnect`, and the actions re-check `requireStableGateway` before doing anything.
- `ChatMessageUi.editLabel: String` became `editAsNewMessage: Boolean` so the label comes from `strings.xml`.
- `HermesRewindRequest.turns` has no default value: kotlinx.serialization omits defaults, and the contract
  requires the field on the wire.
- HTTP error responses from the rewind route are mapped without trying another candidate URL (only transport
  errors are retried).
- Regenerate shows progress through `isLoading` (no edit session exists for it).
- Menu labels "Copy", "Retry send", "Delete" and their TalkBack actions moved to `strings.xml` while adding
  leading icons (Retry send uses the Refresh icon).

## Review fixes (hardening)

- **Gateway switch during a rewind.** A gateway activation cancels connection-scoped jobs, so a rewind can be
  cancelled mid-request. The rewind job now has a completion handler. If the flow never reached an outcome
  (block skipped because the gateway was changing, or cancelled), it clears `isSubmitting`, clears the
  regenerate `isLoading`, and puts the edited text back on the same gateway. The activation reset also clears
  `editingMessage` when the gateway configuration changed, because its Room id belongs to the old gateway.
  Otherwise it only drops `isSubmitting`.
- **Edited text is never dropped.** The composer clears itself before `SubmitEditedMessage` arrives, so every
  early return now restores the text into the composer and keeps the banner. This covers the connection
  updating, the update gate (`newRunBlockReason`), a run in progress, `launchConnectionScoped` skipping its
  block (new `onNotRun` callback), and a submit after the edit already ended.
- **Dialog state survives recreation.** `pendingReplaceText` and the pending regenerate turn use
  `rememberSaveable` (MainActivity declares no `configChanges`), so a rotation or theme change while
  "Replace your last message?" is open keeps the edited text.
- **Regenerate binds the confirmed turn.** Choosing "Regenerate response" captures `(userMessageId,
  agentMessageId)`. `ChatIntent.RegenerateResponse` now carries both, and the ViewModel refuses with "The
  conversation changed. Review the latest reply before regenerating." if the latest turn is no longer that pair.
  The dialog also closes itself when the latest turn changes while it is open.
- **One rewind at a time.** `computeLastTurnEdit` treats `editingMessage.isSubmitting` as busy, so Edit and
  Regenerate are not offered during a Rewind submit, and a tracked `rewindJob` refuses a second rewind.
- **Typed `/undo` of the only turn.** History pruning normally ignores an empty remote history, as the spec's
  ≥1-message guard requires. Right after Hermes confirms an `/undo` (the `prefill` result), a complete empty
  history is trusted (`trustEmptyHistory`), so the removed exchange disappears. Unlinked rows (notices, the
  command echo) are kept.

Tests (`ChatMessageEditTest`): `gatewaySwitchDuringARewindEndsTheEditInsteadOfLeavingItSubmitting`,
`editBlockedByTheUpdateGateGivesTheTextBack`, `submitAfterTheEditEndedGivesTheTextBack`,
`regenerateRefusesWhenTheLatestTurnIsNotTheConfirmedOne`, `regenerateIsRefusedWhileARewindEditIsSubmitting`,
`typedUndoOfTheOnlyTurnRemovesItsBubbles`, `anEmptyHistoryOutsideUndoNeverPrunes`. `MessageContextMenuEditTest`
asserts the new intent shape `RegenerateResponse(3, 4)`.

Deviation: `ChatIntent.RegenerateResponse(userMessageId)` became `RegenerateResponse(userMessageId,
agentMessageId)`.

Manual check: open an edit, start a rewind on a slow network, then switch gateway in Settings. Back in the
chat, the banner is gone or idle and the composer is usable. Rotate the phone while the replace dialog is open:
the dialog comes back with your text.

## Completeness fixes

- **ViewModel copy lives in `strings.xml`.** The edit, rewind and regenerate errors ("Only your last message can
  be edited.", "Couldn't reach Hermes. Nothing was changed.", "Hermes removed your last message. …", the `/undo`
  prefill fallback and the rest) were literals in `ChatViewModel`. They now come from a new
  `viewmodel/EditMessages.kt` interface, the same pattern as T6's `ConnectionMessages`:
  `AndroidEditMessages` resolves the `edit_error_*`, `regenerate_error_*`, `edit_rewound_not_sent` and
  `undo_prefill_fallback` resources, and `EditMessages.English` mirrors them for JVM tests.
  `ChatViewModelFactory` injects `AndroidEditMessages(applicationContext)` as `editMessages`. The English text is
  unchanged.
- **No rewind during a send cooldown (T6-F2).** A rewind is always followed by a send, and `startAgentTask` refuses
  sends while a 429/503 cooldown runs. Before this fix, Hermes deleted the last exchange first and only then was the
  send refused. `rewindAndSend` now checks the cooldown (in-process coordinator or published `sendCooldown`,
  whichever is longer) after the update gate and before any gateway call. It refuses with the T6 copy "Please wait
  N s before sending." and keeps the banner and the edited text in the composer. `regenerateResponse` runs the
  same check before it matches the confirmed turn, so an open confirmation explains the wait instead of saying the
  conversation changed. `computeLastTurnEdit` hides Regenerate while `sendCooldown` is set (the composer's send is
  disabled too) and keeps Edit, whose submit is refused as described. A cooldown that starts after the rewind
  request still reaches the existing branch: "Hermes removed your last message. Your text is in the composer."

Tests: `ChatMessageEditTest.activeCooldownRefusesRegenerateAndEditBeforeAnyRewind` (no rewind request, text stays
in the composer, the banner stays idle), `ChatMessageEditTest.cooldownThatStartsDuringTheRewindPutsTheTextInTheComposer`,
`LastTurnEditStateTest.sendCooldownHidesRegenerateButKeepsEdit`, and the Robolectric
`EditMessagesTest.androidResourcesMatchTheEnglishMirror` (every resource equals its English mirror).

Manual check: make the gateway answer a chat send with `429` and `Retry-After: 120`. While the composer counts
down, long-press the last reply: Regenerate is missing. Edit your last message and submit: "Please wait … before
sending." appears, your text is in the composer and both messages are still in the conversation on Hermes.

## Shared docs to update

- `docs/native-hermes-integration.md`: "Rewind (edit / regenerate)" section, `prefill` command type, release smoke
  steps above.
- `gateway-orchestrator/README.md`: route table (owned by the gateway branch).
- `android-client-shell/README.md`: chat bullet "Edit your last message / regenerate the last reply (Hermes rewind)".
- `docs/OFFICIAL_DOCUMENTATION.md`: Hermes slash-commands reference.
- `agents.md` "Current Mobile Surface" line (see T3-F1 doc).

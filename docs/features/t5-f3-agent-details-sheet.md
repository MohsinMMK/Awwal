# T5-F3 — Agent details sheet: status, capabilities, commands, health, default agent, alias, remove (Android)

Track: T5 manage UI. Component: `android-client-shell/`.

## What it does (user-facing)

- **Agents list**: each agent is a Material segmented list row (`SegmentedListItem(onClick)`) with
  the avatar and status badge, the display name (local alias if set), "description · status", and
  a filled **star** when it is the default agent (decorative; "Default agent" is in the row's
  `stateDescription`). The default agent sorts first, then by display name. Tapping a row opens the
  **details sheet**.
- **Details sheet** (`ModalBottomSheet`, scrollable `LazyColumn`, `paneTitle` "<name> details"):
  1. Header: large avatar, display name, "Gateway name: Hermes" when an alias is set, a
     non-interactive status pill (`stateDescription` "Status: Connected") and the description.
  2. **Open chat** (full-width button; closes the sheet and opens the chat).
  3. **Last health check**: relative time from `validatedAt` (or "Never checked") and a Refresh
     `OutlinedIconButton` that shows the Expressive loading indicator while refreshing; refresh
     errors show inline with error semantics.
  4. **Use as default agent**: toggle list item + `Switch` — "Opens first when Awwal starts and
     after an agent is removed".
  5. **Display name**: opens a dialog with a single-line field ("Only on this phone", counter
     `n/40`, error above 40), **Save**, **Cancel**, and **Reset** when an alias exists.
  6. **Capabilities**: `FlowRow` of `SuggestionChip`s for the true runtime-capability flags in a
     stable order (Streaming, Runs, Stop runs, Commands, Actions, Approvals, Sessions, Tool progress,
     Tools, Skills, Toolsets, Memory, Generative UI, Files, Images, Vision). Tapping a chip shows a
     one-line explanation (polite live region). Empty: "This agent reported no runtime
     capabilities." Footer: "Source: <source>".
  7. **Commands (n)**: overline category, `/name`, two-line description, a warning-colored
     "Requires approval" for `risk = dangerous` (other non-normal risks show "Risk: <value>"). At
     most 50 rows, then "and n more". States: loading, 501 → "This agent doesn't expose a command
     catalog", 502/other → "Command catalog unavailable" + reason + Retry, 404 → "Agent not found
     on this Gateway".
  8. **Remove agent** (error-colored text button) only with the operator credential
     (`!gatewayUsesDeviceCredential`); confirmation dialog "Remove <name>?" / "This removes the agent
     from the Gateway and deletes this phone's conversations with it." / **Remove** (error color) /
     Cancel. With a device credential the row reads "Agents are managed on the Gateway by its
     operator". On success the sheet hides (`sheetState.hide().invokeOnCompletion`) and the Agents
     screen shows "<name> removed". Failures stay inline in the sheet; nothing local is deleted.
- Aliases are shown everywhere the agent name appears in the UI: Home inbox rows, the Agents list
  and sheet, the chat header, assistant author labels and the chat agent picker.
- The default agent opens first: the first time the agents list resolves for a gateway, if a
  default is set, the user has not opened a chat yet and the active conversation is empty, the app
  switches to it once. Removing the active agent falls back to the default agent first.

## How it works

- `prefs/AgentPreferencesStore.kt`: DataStore `awwal_agent_preferences` (top-level delegate, one
  instance per process, constructed in `ChatViewModelFactory`). Keys `aliases_json`
  (`{"<gatewayConfigId>\u001F<agentId>": alias}`, capped at 64 entries, oldest insertion dropped)
  and `default_agents_json` (`{gatewayConfigId: agentId}`, capped at 16). `observe(gatewayConfigId)`
  (IOException → defaults), `setAlias`, `setDefaultAgent`, `removeAgent`. Agent ids must match
  `^[A-Za-z0-9._:-]{1,128}$`. `sanitizeAlias`: whitespace runs → one space, trims, drops ISO control
  and bidi embedding/override/isolate characters (U+202A–U+202E, U+2066–U+2069), caps at 40 code
  points, null when empty.
- `viewmodel/ChatState.kt`: `AgentCommandUi`, `LoadState` (Loading/Loaded/Unsupported/
  Unavailable(message)/NotFound), `AgentDetailsUiState`, `AgentRemovalUiState`
  (`agentId`, `agentName`, `inProgress`, `error`, `completedSerial`); `ChatUiState.agentAliases`,
  `defaultAgentId`, `agentDetails`, `agentRemoval` (mirrored in `AgentState`).
- `ChatIntent.Agent`: `SetAgentAlias`, `SetDefaultAgent`, `LoadAgentDetails`, `DismissAgentDetails`.
- `ChatViewModel`: optional `agentPreferencesStore`; collects `observe(gatewayConfigId)` into the
  state; `maybeApplyDefaultAgent()` (once per gateway config, never after `OpenChat`/`SwitchAgent`);
  `setAgentAlias` sanitizes and stores null when the alias equals the gateway name;
  `loadAgentDetails` calls `listAgentCommands` under `launchConnectionScoped` with revision guards
  and maps 501/404/other without touching `activeAgentCommands`; `removeAgent` reports through
  `agentRemoval` (no longer the chat `isLoading`/`error`), falls back to the default agent, and calls
  `store.removeAgent` after the successful gateway delete. The gateway install path resets
  `agentDetails`/`agentRemoval` and clears aliases/default on a configuration change.
- UI: `ui/shell/AgentPresentation.kt` (`agentDisplayName`, `capabilityChips`,
  `agentStatusSemantic` + `agentStatusLabel`, shared by Home and Agents),
  `ui/shell/AgentDetailsSheet.kt` (`AgentDetailsSheet` → `AgentDetailsContent`,
  `AgentAliasDialog`, `RemoveAgentDialog`), `ui/shell/AgentsScreen.kt` (`AgentListRow`, sheet state
  with `rememberSaveable` agent id, snackbar host). Icons `star`, `star_fill1`, `info`.

### Data / API contract
`GET /api/agents` (unchanged), `GET /api/agents/:agentId/commands` → `{agentId, commands}` or
`501 COMMANDS_UNSUPPORTED` / `502 COMMAND_CATALOG_UNAVAILABLE` / `404`, `DELETE /api/agents/:agentId`
(operator only: `requireTrustedOrigin` + `requireOperatorAuth`, so device credentials never see the
button). Aliases and the default agent never leave the device; no Room migration.

## Official references relied on

- Bottom sheets — https://developer.android.com/develop/ui/compose/components/bottom-sheets
- Dialogs — https://developer.android.com/develop/ui/compose/components/dialog
- Chips — https://developer.android.com/develop/ui/compose/components/chip
- Compose semantics (`paneTitle`, `heading`, `error`, `liveRegion`, `stateDescription`) — https://developer.android.com/develop/ui/compose/accessibility/semantics
- DataStore — https://developer.android.com/topic/libraries/architecture/datastore
- Snackbar — https://developer.android.com/develop/ui/compose/components/snackbar
- Ktor response validation — https://ktor.io/docs/client-response-validation.html
- Material 3 1.5.0-beta02 sources: `ListItem.kt` (toggle overload, `onClick` overload, segmented
  items), `ListItemDefaults.kt`, `Chip.kt` (`SuggestionChip`), `ModalBottomSheet.kt`;
  `FlowRow` without `overflow` from foundation-layout 1.12.1
- `android.text.format.DateUtils.getRelativeTimeSpanString` for the localized relative time
- Material Symbols Rounded Android XML: `star`, `star_fill1`, `info`

## Configuration

None.

## Tests

- `prefs/AgentPreferencesStoreTest.kt`: `aliasRoundTripPerGateway`, `blankAliasClears`,
  `sanitizeStripsControlAndBidiAndCaps40`, `invalidAgentIdIgnored`, `defaultAgentPerGateway`,
  `removeAgentClearsAliasAndDefault`, `capsEntries`.
- `ui/shell/AgentPresentationTest.kt`: `agentDisplayNameUsesAlias`,
  `capabilityChipsOrderAndOnlyTrueFlags`, `statusSemanticMapping`.
- `viewmodel/AgentManagementTest.kt` (MockEngine + temp DataStore):
  `loadAgentDetailsMaps501ToUnsupported`, `loadAgentDetailsMaps502ToUnavailable`,
  `loadAgentDetailsMaps404ToNotFound`, `loadAgentDetailsDoesNotChangeActiveCommands`,
  `aliasesFlowIntoUiState`, `defaultAgentSelectedOnFirstAgentsLoad`,
  `defaultAgentDoesNotOverrideAnOpenedChat`, `removeAgentFallsBackToDefaultAgent`,
  `removeAgentClearsStoredAlias`.
- `ui/shell/AgentDetailsSheetTest.kt` (Robolectric Compose): default toggle → `SetDefaultAgent`,
  Display name row opens the dialog and Reset clears, rename dialog keeps the raw text for the
  ViewModel to sanitize, counter and disabled Save above 40, Remove hidden for device credentials,
  Remove → confirm → `RemoveAgent`, capability chip shows its explanation, Unsupported commands
  copy, alias shows "Gateway name".
- Screenshots: `agents-list-light` (replaces `agents-light`), `agent-details-light`,
  `agent-details-dark` (`AgentDetailsContent` rendered directly; sheet chrome is not captured).

- `ui/shell/AgentsScreenRemovalTest.kt` (Robolectric Compose): a successful removal closes the
  sheet and shows "<name> removed"; the sheet also closes when the removal serial is not newer
  than the one the screen started with, and an old removal snackbar is never replayed.
- `AgentManagementTest.removalSerialKeepsGrowingAcrossGatewayReinstall`.

## Manual verification (real device)

1. Agents: rows show status badge, description · status; tap Hermes → sheet opens; Back or scrim closes it.
2. Toggle "Use as default agent" on OpenClaw → the star moves and OpenClaw sorts first; force-stop
   and relaunch → OpenClaw is the active agent before any chat is opened.
3. Display name → "Work Hermes" → Save: Home rows, chat header and the sheet show it; Reset restores "Hermes".
4. Tap capability chips → one-line explanations; TalkBack reads them.
5. With an operator key: Remove agent → confirm → sheet hides, "<name> removed" snackbar. With a
   per-device credential the operator-only text shows instead.
6. Agent without a command catalog → "This agent doesn't expose a command catalog".

## Known limitations / descoped

- Expanded-window list-detail layout for Agents (the sheet uses its default max width).
- Editing gateway-side agent metadata; drag reordering; per-agent probing beyond `GET /api/agents`.
- Robolectric harness: typing into the alias dialog only reaches Compose idle in the default
  graphics mode and qualifiers, so `AgentDetailsSheetTest` does not use `GraphicsMode.NATIVE`.

## Deviations from the spec

- Closing after a removal no longer depends on a serial comparison. When the sheet's agent is
  gone from `availableAgents` and `agentRemoval` is a finished, error-free removal of that agent,
  the sheet closes with its hide animation. Otherwise it closes immediately (removed elsewhere,
  gateway switch). This also covers a removal that finished while Agents was off screen.
- `AgentRemovalUiState.completedSerial` comes from a ViewModel-lifetime counter
  (`agentRemovalSerial`) that a gateway re-install does not reset, so it only grows. The screen's
  "already shown" value is a plain `remember`, seeded with the current serial. It used to be
  `rememberSaveable`, and that saved value could end up ahead of a reset ViewModel counter: after
  process death or a re-install, the next removal would then leave the sheet open on the deleted
  agent.
- `agentStatusLabel` resolves its blank-status fallback from `R.string.agents_status_unknown`
  (a `@Composable` overload; the pure overload takes the label).

- `CapabilityChip.label/explanation` are `@StringRes` ids (all copy lives in `strings.xml`).
- Removal progress is reported only through `agentRemoval.inProgress` (the Remove button is
  disabled while it runs); `agentsRefresh.refreshing` is not toggled, so the pull indicator does
  not appear for a delete.
- Removing a **non-active** agent no longer switches the active agent (the previous code reset the
  active agent unconditionally); removing the active agent falls back to the default agent, then the first.
- Alias sanitizing turns tabs/newlines into a single space (they are whitespace) before dropping
  the remaining ISO control characters.
- The selected chip gets an `info` leading icon as a visual marker in addition to the explanation text.
- `formatAgentCheckedAt` (old card) was removed; the sheet uses `DateUtils.getRelativeTimeSpanString`.

## Shared docs to update

- `android-client-shell/README.md` "Current UI": Agents list + details sheet (default agent,
  local alias, capabilities, commands, operator-only remove).
- `agents.md` Current Mobile Surface: aliases and the default agent are phone-local DataStore
  (`awwal_agent_preferences`), per gateway configuration.

# T3-F2 — Edit last message and regenerate the last response (Hermes-native rewind)

This document covers the **gateway** side of T3-F2 (spec `T3-chat-editing.md`): the rewind
route, the `rewind` runtime capability and the `prefill` command type. The Android client
(edit banner, confirmation dialogs, ViewModel flow, Room truncation and its tests) is
documented in [`t3-f2-edit-regenerate.md`](t3-f2-edit-regenerate.md). Read both for the full
feature; each file keeps its own "Shared docs to update" list.

## What it does (user-facing)

- **Edit**: the user long-presses their newest sent message in a native Hermes conversation and
  edits it. After they confirm ("Replace and send"), Hermes removes the last exchange (the user
  message and its reply). The phone then sends the edited text as a new turn.
- **Regenerate**: the user long-presses the newest agent reply. After they confirm, Hermes
  removes the exchange and the phone resends the same prompt.
- **Typed `/undo`**: this is now a confirmed (dangerous) command. Its result puts the undone text
  back into the composer and **does not send it**. Before this change, the gateway mapped
  Hermes' `prefill` result to `send`, so Android auto-sent the undone text.
- Neither action can be undone, because Hermes has no restore API. Only the last user turn is
  eligible. OpenClaw, mock agents and legacy chats get no destructive action: the route answers
  `501 REWIND_UNSUPPORTED`, and the manifest reports `rewind: false`.

## Gateway

### Hermes semantics this relies on (v2026.8.3)

The behaviour was checked in `tui_gateway/methods_tools.py`, in the `command.dispatch` branch
for `name == "undo"`:

- Hermes rejects the undo with `4009` while `session["running"]` is set.
- It answers `5008` when the state DB is unavailable or a history read fails, `4018` when the
  session has no user messages, and `4001` when there is no session or session key.
- It calls `db.rewind_to_message(session_key, target_id)`, which soft-deletes the rows on disk.
  It then reloads the in-memory history and returns
  `{type:"prefill", message:<undone user text>, notice:"↶ Undid 1 turn (N message(s)). Edit and resubmit, or send a new message."}`.
- `/retry` and `session.undo` truncate only the in-memory history, so the gateway never uses
  them.
- `slash.exec` routes `undo` (one of `_PENDING_INPUT_COMMANDS`) to `command.dispatch`, so a
  typed `/undo` returns the same `prefill` payload.

### Phone route

```
POST /api/agents/:agentId/sessions/:sessionId/rewind
Auth: device token with scope agents:execute; requireTrustedOrigin (same as /activate)
Request:  { "turns": 1, "expectedLastUserMessageId": "hermes_…", "clientRequestId": "rw_<uuid>" }
200:      { "success": true, "sessionId": "<canonical stored id>", "rewoundTurns": 1,
            "prefill": "<text of the removed user turn>", "notice": "↶ Undid 1 turn (2 message(s)). …" }
Error:    { "success": false, "error": "<user-safe text>", "code": "<CODE>", "requestId"?: "…" }
```

| Status | `code` | When |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Missing or invalid body, `expectedLastUserMessageId` not a non-empty string of at most 200 characters, or `clientRequestId` not matching `^[A-Za-z0-9._:-]{8,128}$` |
| 400 | `INVALID_TURNS` | `turns` present and not exactly the number `1` |
| 404 | `AGENT_NOT_FOUND` | Unknown agent, or an agent with no endpoint or API key |
| 404 | `SESSION_NOT_FOUND` | Hermes `4001`, or `session.resume` `4007` |
| 409 | `SESSION_BUSY` | The gateway has a non-terminal run for the session, or Hermes returned `4009` |
| 409 | `TRANSCRIPT_DIVERGED` | The newest user message in `session.history` is not `expectedLastUserMessageId` |
| 409 | `NOTHING_TO_UNDO` | There is no user message in history, or Hermes returned `4018` |
| 501 | `REWIND_UNSUPPORTED` | The bridge has no `rewindSession` hook (OpenClaw, mock agents), or the agent endpoint answers a bare 404/405 |
| 502 | `REWIND_FAILED` | An RPC transport error, any other Hermes error, a non-`prefill` result ("Hermes returned an unexpected undo result"), or the proxy itself could not reach the agent ("`<Agent>` conversation update is unavailable.") |
| 503 | `HISTORY_UNAVAILABLE` | Hermes returned `5008`. Sent through `sendServiceUnavailable`, so it carries `Retry-After: 15`, `Cache-Control: no-store` and `retryAfterSeconds: 15`. The phone route forwards the header through `sendProxiedJson`. |

The route returns the user-safe messages above. Hermes' own error text, which can contain
exception detail, is never returned or logged.

### Components

- **`routes/agents.js`**
  - The proxy route mirrors `/sessions/:sessionId/activate`.
  - It forwards **only** `turns`, `expectedLastUserMessageId` and `clientRequestId` through
    `proxyAgentJson`, and adds `X-Request-Id` so the gateway and bridge log lines correlate.
  - The status passes through via `sendProxiedJson`, which keeps `Retry-After` on a 503.
  - On success it records the audit event `agent.session.rewound` with `{agentId, sessionId, rewoundTurns}`.
    The event holds no text, and webhooks do not map it.
- **`adapters/createOpenAICompatibleBridge.js`**
  - Adds the optional `rewindSession` hook and the route `POST /sessions/:sessionId/rewind`.
  - Without the hook, the route answers 501. With the hook, it validates the body and calls
    `rewindSession({sessionId, body:{turns:1, expectedLastUserMessageId, clientRequestId}, requestId})`.
  - It maps a thrown error's `.status` and string `.code` onto the response. A 503 goes through
    `sendServiceUnavailable`. Any other error becomes 502 `REWIND_FAILED`.
- **`adapters/hermesBridge.js`**
  - `rewindSession` calls `requireNative().rewindLastTurn(sessionId, {...body, requestId})`.
  - `NATIVE_RUNTIME_CAPABILITIES.rewind = true`.
  - An unconfigured Hermes (no RPC URL or token) fails closed with 502.
- **`adapters/hermesNativeRuntime.js`, `rewindLastTurn(storedSessionId, {expectedLastUserMessageId, clientRequestId, requestId})`**:
  1. **Idempotency cache.** `this.rewindResults` is a `Map` keyed by
     `${storedSessionId}\0${clientRequestId}`. Entries live 10 minutes, and the map holds at most
     200; the oldest entry is evicted first. A cache hit returns the cached 200 body without
     calling Hermes. The cache is checked again inside the lock, so a duplicate that waited
     behind the first request replays its result.
  2. **Per-session serialization.** `this.sessionLocks` holds promise tails keyed by the stored
     session id. `streamPrompt` now binds the session and registers its run (`registerPromptRun`)
     under the same lock, so a rewind cannot interleave with another rewind or with a prompt
     being bound.
  3. **Busy check.** A non-terminal `this.runs` entry for the session (requested or resolved
     stored id) returns 409 `SESSION_BUSY`.
  4. **Precondition.** The runtime calls `activateStoredSession`, then `session.history`, then
     `normalizeHistoryMessages`. The id of the newest `role === 'user'` item must equal
     `expectedLastUserMessageId`. These are the same deterministic ids the phone already stores
     as `remoteMessageId`.
  5. **Dispatch.** `command.dispatch {name:'undo', arg:'', session_id:<live>}`, the documented
     catalog method.
  6. **Error mapping.** `4009`→409 `SESSION_BUSY`, `4018`→409 `NOTHING_TO_UNDO`,
     `5008`→503 `HISTORY_UNAVAILABLE`, `4001`/`4007`→404 `SESSION_NOT_FOUND`, anything else→502 `REWIND_FAILED`.
  7. **Response.** The result must have `type === 'prefill'`. The runtime returns
     `{success, sessionId: binding.storedSessionId, rewoundTurns: 1, prefill, notice}` and caches
     it. Only successes are cached.
  8. **Logging.** The only log line is
     `[Bridge:hermes] requestId=<id> rewind code=<CODE|REWOUND|REPLAYED> status=<n>`. It never
     includes prompt, prefill or notice text.
- **`commandResult()`**
  - `prefill` is now separate from `send` and returns
    `{success:true, type:'prefill', prompt, message, text: notice || 'Hermes moved your last message back to the composer.'}`.
  - `send` and `skill` still return `type:'send'`.
- **`DANGEROUS_COMMANDS`** now includes `undo`, so the catalog marks it `risk:'dangerous'`.
- **`lib/helpers.js`**
  - `rewind` is now a sanitized boolean runtime capability.
  - Without this change, `sanitizeRuntimeCapabilities` dropped the key before it reached
    `/api/agents` and `/api/agents/:id/capabilities`.
  - Legacy agents and agents built from a capability list get `rewind: false`.
- **`routes/mockAgents.js`**: `POST /api/mock-agents/:agentId/sessions/:sessionId/rewind` answers
  501 `REWIND_UNSUPPORTED`, because mock agents have no authoritative history.
- **`lib/openapi.js`**: adds the path `/api/agents/{agentId}/sessions/{sessionId}/rewind`
  (`rewindAgentSession`, scope `agents:execute`), the `RewindRequest` and `RewindResult` schemas,
  and `RuntimeCapabilities.rewind`.

### Why retries are safe

- Android's `retryGatewayUrls` may send the same request to a second candidate base URL. It
  reuses the same `clientRequestId`, so the cache replays the first result.
- If the first attempt failed after Hermes had already undone the turn (for example, a timeout
  after dispatch), no result was cached. The retry's precondition then sees a different newest
  user message and answers `TRANSCRIPT_DIVERGED`. Either way, a second turn is never removed.

### Configuration

There are no new settings. The route is active whenever the Hermes bridge has native RPC
configured (`HERMES_RPC_URL` and `HERMES_RPC_TOKEN`).

The proxy timeout is the existing `HERMES_REQUEST_TIMEOUT_MS` (default 15 s). The bridge makes
three RPCs per rewind (activate, history, dispatch), and each one uses the same per-request
timeout.

## Official references relied on

- Hermes slash commands: https://hermes-agent.nousresearch.com/docs/reference/slash-commands
  (`/undo` "Remove the last exchange", listed under destructive-command confirmation; `/retry`).
- Hermes programmatic integration (TUI Gateway method catalog, `command.dispatch`,
  `session.history`): https://github.com/NousResearch/hermes-agent/blob/v2026.8.3/website/docs/developer-guide/programmatic-integration.md
- Hermes source `tui_gateway/methods_tools.py` and `tui_gateway/server.py` at v2026.8.3
  (the `undo` branch, error codes, and `_PENDING_INPUT_COMMANDS`).
- Express 5 error handling (async handler rejections, status mapping): https://expressjs.com/en/guide/error-handling.html
- RFC 9110 §15.5.10 (409 Conflict) and §15.6.4 / §10.2.3 (503 and `Retry-After`): https://www.rfc-editor.org/rfc/rfc9110.html

## Tests

**Gateway (`node:test`; run `npm test` in `gateway-orchestrator`).**

`test/hermes-native-rpc.test.js` extends the mock RPC: `command.dispatch name:'undo'` and
`slash.exec undo` pop the messages from the newest user turn onward and return `prefill`. The
mock has toggles for Hermes errors and unexpected result types, plus a `hold open` prompt that
keeps a run non-terminal. The tests cover:

- **Success**: the exact 200 body, the truncated mock history, exactly one dispatch, and no
  prompt or reply text in the captured console output.
- **Idempotency**: repeating the same `clientRequestId` returns the identical body, and the
  dispatch count stays at 1.
- **Concurrency**:
  - Two rewinds with different keys return 200 and 409 `TRANSCRIPT_DIVERGED`, with one dispatch
    (this exercises the serialization).
  - Two concurrent requests with the same key both return the identical 200, with one dispatch.
  - `turns` omitted is accepted.
- **Preconditions**:
  - A wrong `expectedLastUserMessageId` returns 409 `TRANSCRIPT_DIVERGED`, with no dispatch.
  - Empty history returns 409 `NOTHING_TO_UNDO`.
  - An unknown session returns 404 `SESSION_NOT_FOUND`.
- **Busy**: an active non-terminal run (stream held open) returns 409 `SESSION_BUSY`, with no
  dispatch.
- **Hermes error mapping**:
  - `4009`→409 `SESSION_BUSY`, `4018`→409 `NOTHING_TO_UNDO`, `5008`→503 `HISTORY_UNAVAILABLE`
    with `Retry-After: 15`, `4001`→404, `4004`→502.
  - A non-`prefill` result returns 502 with "Hermes returned an unexpected undo result".
  - Hermes error text is never exposed.
- **Validation**: `turns: 2` and `turns: "1"` return `INVALID_TURNS`. A short `clientRequestId`,
  one containing spaces, a missing one, an empty expected id, or an expected id over 200
  characters returns `INVALID_REQUEST`.
- **Typed `/undo`**: the catalog marks it `risk:'dangerous'`, and `/commands/execute` returns
  `type:'prefill'` with `prompt`.
- **Manifest**: `runtimeCapabilities.rewind === true`.
- **Unit tests**:
  - `commandResult` keeps `prefill` separate from `send` and `skill`.
  - The idempotency cache bound (200 entries) and TTL (10 minutes).

The other test files cover:

- `test/agent-bridges.test.js`:
  - OpenClaw (no hook) returns 501 `REWIND_UNSUPPORTED`.
  - Unconfigured Hermes returns 502 `REWIND_FAILED`.
- `test/device-auth.test.js`: a device token without `agents:execute` gets 403 on
  `/api/agents/hermes/sessions/:id/rewind`.
- `test/agent-rewind-route.test.js` (phone route proxy):
  - Only the contract fields are forwarded (an extra `text` field is dropped), along with the
    bridge key and `X-Request-Id`. The audit event holds no text.
  - 400, 404 and 409 pass through.
  - A 503 keeps `Retry-After: 15`.
  - A bare 404 becomes 501 `REWIND_UNSUPPORTED`.
  - An unknown agent returns 404 `AGENT_NOT_FOUND`.
  - An unreachable agent returns 502 `REWIND_FAILED`.
- `test/chat-stream.test.js` (spawned gateway with dev mock agents):
  - The phone route returns 501 `REWIND_UNSUPPORTED`.
  - `/capabilities` reports `rewind: false`.

## Manual verification (real server)

1. Configure the gateway against a **staging** Hermes (`HERMES_RPC_URL` and `HERMES_RPC_TOKEN`)
   and pair a test phone.
2. Run `GET /api/agents/hermes/capabilities` with the device token. Expect
   `runtimeCapabilities.rewind: true`.
3. Send two prompts in a native session. Run `GET /api/agents/hermes/sessions/<stored>/messages`
   and note the id of the last `role:"user"` message.
4. Run `POST /api/agents/hermes/sessions/<stored>/rewind` with
   `{"turns":1,"expectedLastUserMessageId":"<id>","clientRequestId":"rw_<uuid>"}`.
   - Expect 200 with `prefill` equal to the second prompt.
   - `/messages` should now end with the first reply.
   - Hermes Desktop or the TUI should show the same truncated session.
5. Repeat the identical request. Expect the identical 200 body and no further truncation.
6. Repeat with a new `clientRequestId` and the old id. Expect 409 `TRANSCRIPT_DIVERGED`.
7. While a prompt is streaming, send a rewind. Expect 409 `SESSION_BUSY`.
8. Stop the Hermes state DB, or point Hermes at an unavailable DB. Expect 503
   `HISTORY_UNAVAILABLE` with `Retry-After: 15`.
9. Type `/undo` from the phone. Expect the confirmation dialog, then
   `{type:"prefill", prompt, text}`. The text should not be sent.
10. Check the gateway logs. Only `rewind code=… status=…` lines should appear, with no message
    text.

## Known limitations / descoped

- There is no live round trip against real Hermes, VPS or Telegram in this environment. The
  mock RPC encodes the source-verified semantics. The real check belongs in the release smoke
  checklist (`docs/native-hermes-integration.md`, "Required verification").
- `/undo N` with N > 1 is not supported, and neither is editing any message other than the last
  user turn. Hermes has no edit-in-place or restore API.
- The idempotency cache is in memory only. After a gateway restart, a retried request relies on
  the precondition (`TRANSCRIPT_DIVERGED`) instead of a replay. That is still safe.
- The cache key is the session id as requested. Two different aliases for the same session
  share the lock (keyed by the resolved stored id), but not the replay entry.
- **Open product decision:** whether to restrict rewind to `source == "awwal"` sessions. Rewind
  is allowed for Telegram and desktop sessions by default, with the confirmation dialog as
  consent.
- A typed `/undo` uses the existing command path. It is not serialized against prompt binding
  and has no idempotency key. Hermes still rejects it with `4009` while a turn is running.

## Deviations from the spec

1. **`turns` may be omitted** and then defaults to 1. The spec says "only 1 accepted; anything
   else → 400". Android's `HermesRewindRequest(turns: Int = 1, …)` is encoded by
   kotlinx.serialization with the default `encodeDefaults = false`, which **omits** `turns`.
   Rejecting a missing `turns` would break the Android client. Any *present* value other than
   the number `1` (including `"1"` and `2`) is still 400 `INVALID_TURNS`.
2. Hermes `4007` (`session.resume` "session not found", as in the existing activate route) maps
   to 404 `SESSION_NOT_FOUND`, in addition to the spec's `4001`.
3. The phone route maps a bare 404 or 405 with no `code` from an agent endpoint that predates
   the route to 501 `REWIND_UNSUPPORTED`. Without this, Android would get an unmappable empty
   404 from third-party agents. Mock agents answer an explicit 501.
4. Small additions not named in the spec:
   - an `X-Request-Id` header from the phone route to the bridge;
   - an `agent.session.rewound` audit event, with no text;
   - an OpenAPI entry;
   - `rewind` added to the sanitized runtime capability keys (needed for the flag to reach the
     phone at all).
5. The `undoDispatchResult` shape was added to `test/fixtures/hermes-tui-rpc-v2026.8.3.json`,
   and `/undo` was added to its command catalog fixture.

## Shared docs to update

These are left to the final docs phase:

- `gateway-orchestrator/README.md`:
  - Add a row to the "Android Phone Contract" table:
    `` | `POST` | `/api/agents/:agentId/sessions/:sessionId/rewind` | … | ``. The OpenAPI document
    already has the path, so `test/openapi.test.js` contract sync passes.
  - Document the error codes above and the `runtimeCapabilities.rewind` flag.
  - Document the command result type `prefill` (`{type:'prefill', prompt, message, text}`).
- `docs/native-hermes-integration.md`:
  - Add a "Rewind (edit / regenerate)" section: `command.dispatch undo`, the precondition, the
    idempotency key, and the fact that `/retry` and `session.undo` are not used.
  - Add the `prefill` command type.
  - Add release-smoke items for a real-Hermes rewind and Telegram/desktop visibility.
- `docs/OFFICIAL_DOCUMENTATION.md`: add the Hermes slash-commands reference.
- `agents.md`, "Current Mobile Surface": add "last-turn edit/regenerate (Hermes rewind)".

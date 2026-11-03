# Native Hermes integration

Awwal uses Hermes' TUI Gateway JSON-RPC/WebSocket protocol for phone chat,
session continuity, native slash commands, approvals, and streamed runtime
events. The HTTP Runs API is not the normal chat transport because a run does
not automatically load a persisted conversation transcript.

## Trust and transport

- Android talks only to the authenticated Awwal Gateway phone API.
- Awwal Gateway holds the Hermes RPC URL and dashboard session token.
- Bundled deployments use one supervised Hermes container for both its
  messaging gateway and headless dashboard/RPC backend. Hermes and Awwal
  Gateway share a pinned minimal `netns` service; RPC binds only their shared
  loopback and port 9119 is never published. No second container mounts the
  Hermes data directory.
- Hermes' stored session ID is the canonical conversation ID exposed to the
  phone. The short live TUI session ID never crosses the Gateway boundary.
- Gateway reconnects and calls `session.resume` after either process restarts.
  It never resubmits a prompt after `prompt.submit` has accepted it.

## Phone contract

The existing `/api/chat/stream` SSE contract remains stable. Gateway translates
native Hermes events such as `message.delta`, `message.complete`, `tool.start`,
`tool.complete`, `reasoning.delta`, `approval.request`, and session lifecycle
events into Awwal frames and the persisted `AgentRun` lifecycle.
Because stable Hermes transcript events do not expose message IDs, Gateway derives
deterministic IDs from the canonical stored session, role, content, and occurrence.
Live completion and later history synchronization therefore converge on one Room
message instead of duplicating a turn.

Native session routes live under `/api/agents/hermes/sessions`:

- `GET /sessions` lists stored Hermes sessions from every user-facing source.
- `POST /sessions` creates an Awwal-owned Hermes session.
- `POST /sessions/{sessionId}/activate` resumes a stored session and returns its
  canonical metadata.
- `GET /sessions/{sessionId}/messages` returns a paged, sanitized transcript.

Session responses include the canonical `sessionId`, title, summary, status,
source, optional parent, message count, timestamps, and safe management flags.
Telegram and desktop sessions can be opened and continued from Awwal but are
not deleted by the mobile client.

Command routes remain under `/api/agents/hermes/commands`:

- The catalog comes from `commands.catalog`; it is not hard-coded in Android.
- Completion suggestions come from `complete.slash`.
- Execution follows Hermes' official `slash.exec` then `command.dispatch`
  fallback pipeline.
- Gateway returns a typed result: output, transformed send, `prefill`, session
  change, session picker, or unavailable explanation.
- `prefill` (`{success:true, type:'prefill', prompt, message, text}`) is what
  Hermes returns for `/undo`. Android puts `prompt` back into the composer and
  does not send it. Before 1.2.0 the gateway mapped `prefill` to `send`, so
  Android auto-sent the undone text.
- Terminal-only commands are hidden. Risky but supported commands are marked so
  Android can request explicit confirmation. `/undo` is marked dangerous.

## Rewind (edit / regenerate)

`POST /api/agents/hermes/sessions/{sessionId}/rewind` removes the last exchange
(the newest user message and its reply). Android uses it to edit the last user
message or regenerate the last reply. The phone route is
`/api/agents/:agentId/sessions/:sessionId/rewind` (`agents:execute`, trusted
Origin).

- Request: `{turns?: 1, expectedLastUserMessageId, clientRequestId}`. Only one
  turn can be rewound.
- Precondition: the gateway activates the stored session and reads
  `session.history`. The newest `role === "user"` message id must equal
  `expectedLastUserMessageId`; otherwise it answers `409 TRANSCRIPT_DIVERGED`. A
  non-terminal gateway run for the session answers `409 SESSION_BUSY`.
- Dispatch: `command.dispatch {name:"undo"}`, which calls Hermes'
  `db.rewind_to_message` and soft-deletes the rows on disk. Hermes `/retry` and
  `session.undo` truncate only in-memory history, so they are **not** used.
- Idempotency: results are cached per `(storedSessionId, clientRequestId)` for
  10 minutes (at most 200 entries, memory only). A retry with the same key
  replays the first result. If the first attempt failed after Hermes already
  undid the turn, the precondition fails and answers `TRANSCRIPT_DIVERGED`, so a
  second turn is never removed. Rewinds and prompt binding are serialized per
  session.
- Hermes errors map to `4009` → `409 SESSION_BUSY`, `4018` → `409 NOTHING_TO_UNDO`,
  `5008` → `503 HISTORY_UNAVAILABLE` (`Retry-After: 15`), `4001`/`4007` →
  `404 SESSION_NOT_FOUND`, and anything else → `502 REWIND_FAILED`. Hermes error
  text is never returned or logged.
- The capability flag `runtimeCapabilities.rewind` is `true` only for the native
  Hermes bridge. Android hides edit/regenerate when it is `false`.
- Hermes has no restore API, so a rewind cannot be undone. Rewind is allowed for
  Telegram and desktop sessions too, with the phone's confirmation dialog as
  consent.

Details: [`features/t3-f2-edit-regenerate-rewind.md`](features/t3-f2-edit-regenerate-rewind.md)
(gateway) and [`features/t3-f2-edit-regenerate.md`](features/t3-f2-edit-regenerate.md)
(Android).

## Migration

Hermes is authoritative for conversation history. On upgrade, Awwal resumes a
matching stored Hermes session when one exists. An unmatched legacy phone-only
chat remains readable and is never rewritten; its next send creates a new
native Hermes session. No phone transcript is silently uploaded or fabricated.

## Required verification

Before release, prove that a two-turn memory prompt survives Android, Gateway,
Hermes RPC, and full VPS restarts. Also verify `/new`, `/resume`, `/compress`,
dynamic skills/quick commands, approvals, stop, reconnect without resubmission,
and source-labelled Telegram/desktop session history.

Rewind (1.2.0) against a real staging Hermes:

- `GET /api/agents/hermes/capabilities` reports `runtimeCapabilities.rewind: true`.
- Edit the last message and regenerate the last reply from the phone. Hermes
  Desktop/TUI and Telegram show the same truncated session afterwards.
- Repeating the identical rewind request returns the identical body and removes
  nothing more. A new `clientRequestId` with the old expected id returns
  `409 TRANSCRIPT_DIVERGED`.
- A rewind while a prompt is streaming returns `409 SESSION_BUSY`.
- A typed `/undo` asks for confirmation, then puts the text back in the
  composer without sending it.
- Gateway logs show only `rewind code=… status=…` lines, with no message text.

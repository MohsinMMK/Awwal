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
- Gateway returns a typed result: output, transformed send, session change,
  session picker, or unavailable explanation.
- Terminal-only commands are hidden. Risky but supported commands are marked so
  Android can request explicit confirmation.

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

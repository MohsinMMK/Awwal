# Gateway streaming contract (resumable SSE + retry signaling)

Client-facing contract for `GET`/`POST /api/chat/stream` (scope `chat:write`). Frozen for the
Android client. Implementation notes live in `docs/features/t1-f1-sse-stream-resumption.md` and
`docs/features/t1-f4-rate-limit-signaling.md`.

## Request

```http
POST /api/chat/stream
Authorization: Bearer awd_…
Accept: text/event-stream
Content-Type: application/json
Last-Event-ID: str_Q2hhdFN0cmVhbUlkMDAx:42      (only when resuming)

{ "prompt": "hi", "agentId": "hermes", "sessionId": "20261103_101500_ab12cd", "attachments": [],
  "clientRequestId": "6f1c2c1e-3b55-4a8e-9a8f-0d3c0e2b9f41" }
```

- `clientRequestId` (optional, recommended): one UUIDv4 per user send, reused on every retry of
  that send, and **rotated when the text changes**. Must match `^[A-Za-z0-9._:-]{8,128}$`
  (otherwise `400 CLIENT_REQUEST_ID_INVALID`). `GET` takes it as a query parameter.
- Resume = re-issue the **same request** (same body / same URL) plus `Last-Event-ID`. The gateway
  never re-submits the prompt when `Last-Event-ID` is present.

## 200 response

Headers: `Content-Type: text/event-stream`, `Cache-Control: no-cache`, `X-Accel-Buffering: no`,
`Awwal-Stream-Id: <streamId>`, `X-Request-Id`, `RateLimit`, `RateLimit-Policy`.

```
retry: 3000

id: str_Q2hhdFN0cmVhbUlkMDAx:1
data: {"type":"THOUGHT_FRAME","timestamp":"…","payload":{"state":"RUNNING","activity":"Hermes run submitted",…}}

: keepalive

id: str_Q2hhdFN0cmVhbUlkMDAx:2
data: {"type":"TEXT_FRAME","timestamp":"…","payload":{"text":"Hel","runId":"rpc_…"}}

```

- `streamId` matches `^str_[A-Za-z0-9_-]{22}$`; `seq` starts at 1 and increases by exactly 1.
- The first write is `retry: <AWWAL_STREAM_RETRY_MS>` (no id, no data: not dispatched).
- `: keepalive` comments every 5 s never change the last event ID.
- There is no `event:` line (default `message` type).

## Resume / retry outcomes

| Situation | Response |
| --- | --- |
| `Last-Event-ID` resumable | `200`, `retry:`, then every buffered frame with `seq` > given seq, then live frames |
| Run finished and the client saw every frame | `204`, `Awwal-Resume-Status: complete` |
| Replay no longer possible (buffer overflowed) | `204`, `Awwal-Resume-Status: gap` |
| Only the id-only tombstone remains (after 5 min retention) | `204`, `Awwal-Resume-Status: expired` |
| Unknown stream, gateway restarted, other principal, or other `clientRequestId` | `204`, `Awwal-Resume-Status: unknown` |
| `Last-Event-ID` does not parse | `400 {code:"LAST_EVENT_ID_INVALID"}` |
| More than 3 concurrent readers | `409 {code:"STREAM_SUBSCRIBERS_EXCEEDED"}` |
| Same `clientRequestId`, no header, run retained | `200` replay from seq 1 (no new submission) |
| Same `clientRequestId`, no header, run retained but its oldest frames were dropped | `204 gap` (no new submission) |
| Same `clientRequestId`, no header, only a tombstone | `204 expired` |
| Same `clientRequestId`, **different** agent/prompt/attachments | `422 {code:"CLIENT_REQUEST_ID_CONFLICT"}` — non-retryable |
| Rate limited | `429 {code:"RATE_LIMITED", retryAfterSeconds}` + `Retry-After` |

After any `204`, stop reconnecting and reconcile through `GET /api/chat/runs/:runId?agentId=` and/or
session history. `GET /api/chat/streams/:streamId` (scope `chat:write`) returns the stream status:

```json
{ "streamId": "str_…", "status": "streaming", "terminal": false, "outcome": null,
  "lastEventId": "str_…:42", "firstRetainedEventId": "str_…:1", "agentId": "hermes", "sessionId": "…",
  "runId": "rpc_…", "clientRequestId": "6f1c…", "subscribers": 1,
  "createdAt": "ISO", "updatedAt": "ISO", "finishedAt": null, "expiresAt": null }
```

`status` ∈ `streaming | detached | completed | failed | cancelled | interrupted | abandoned`.

## Detach grace

If every reader disconnects, the agent run keeps streaming into the buffer for
`AWWAL_STREAM_DETACH_GRACE_MS` (120 s). After that the gateway appends
`THOUGHT_FRAME {state:"RUNNING", category:"stream", code:"STREAM_DETACHED"}` and finishes the stream as
`abandoned` (the Hermes run itself keeps running upstream; load the result from history).

## Retry signaling

Every `429` and `503` carries `Retry-After` (delay-seconds) and JSON `code` + `retryAfterSeconds`.
Prefer `Retry-After`; otherwise use `t` from the matching `RateLimit` member; add jitter.
CORS exposes `Retry-After, RateLimit, RateLimit-Policy, X-Request-Id, Awwal-Stream-Id, Awwal-Resume-Status`.

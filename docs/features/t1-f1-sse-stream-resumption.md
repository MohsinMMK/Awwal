# T1-F1 — SSE stream resumption (`id:`, `retry:`, `Last-Event-ID`, idempotent retries)

## What it does (user-facing)

- A phone that loses connectivity mid-answer (tunnel, Wi-Fi→LTE handoff, Doze) reconnects within the
  detach grace window (120 s by default) and receives exactly the frames it missed, then the live remainder.
  There is no duplicated text and no second prompt submission.
- Reconnecting after the answer finished returns `204` so the client stops cleanly (this also covers an
  SSE client's automatic reconnect after a normal end).
- When replay is no longer possible (expired, buffer gap, gateway restart) the gateway returns `204` with
  `Awwal-Resume-Status`, and the phone reconciles from `GET /api/chat/runs/:runId` and session history.
- Retrying a send with the same `clientRequestId` never sends the prompt twice; reusing the id for an
  **edited** message is refused with `422 CLIENT_REQUEST_ID_CONFLICT` instead of silently replaying the old answer.

The full client contract is in [`docs/gateway-streaming-contract.md`](../gateway-streaming-contract.md).

## How it works

```
POST/GET /api/chat/stream ──► StreamRun (lib/streamRuns.js)
                                 ├─ upstream consumer: proxyAgentStream({ agent, prompt, sessionId, onFrame, signal })
                                 ├─ bounded replay buffer of { seq, wire, bytes }
                                 ├─ subscribers: Set<res> (≤ 3), each with its own cursor
                                 └─ lifecycle: streaming → (detached) → completed|failed|cancelled|interrupted|abandoned
```

- `lib/streamRuns.js` — `class StreamRunRegistry` and the singleton `streamRuns`:
  - `create`, `get`, `getTombstone`, `getByClientRequestId`, `getTombstoneByClientRequestId` (a different
    principal gets `null`, indistinguishable from unknown), `append`, `appendFrame`, `attach`, `finish`,
    `expire`, `describe`, `stats`, `closeAll`, `fingerprint`.
  - `append` serializes once, assigns `seq = ++lastSeq`, stores `id: <streamId>:<seq>\ndata: <json>\n\n`,
    writes it to every live subscriber, tracks the outcome and upstream `runId`, and emits `stream.frame`
    (and `approval.requested` for `ACTION_FRAME.kind === "approval_request"`) on the gateway event bus
    (`lib/gatewayEvents.js`) — only when someone listens.
  - `attach` writes `retry: N`, replays frames with `seq > afterSeq`, adds the subscriber and starts the
    5 s `: keepalive` heartbeat; a terminal run is replayed and ended.
  - Detach: when the last subscriber closes on a live run, the `detachGraceMs` timer starts; on expiry the
    upstream `AbortController` is aborted, a `STREAM_DETACHED` thought is appended and the run finishes
    `abandoned`. A re-attach cancels the timer.
  - Bounds: per run `maxFrames` / `maxBytes` drop the oldest frames and advance `firstRetainedSeq`; the global
    `totalBytes` budget evicts the oldest terminal runs first, then trims the oldest frames of the largest run;
    `maxRuns` evicts terminal runs before a new run is created. Terminal runs are kept `retentionMs`, then become
    tombstones `{streamId, principalId, clientRequestId, requestFingerprint, expiredAt}` (30 min, max 2000).
  - Outcome: last `THOUGHT_FRAME` with state `CANCELLED`/`FAILED`/`SUCCESS` → `cancelled`/`failed`/`completed`;
    otherwise `interrupted` if the last `category:"run"` thought is `RUNNING`, else `completed`.
    `run.finished` is emitted with a thin summary (no prompt or text).
  - `requestFingerprint = HMAC-SHA256(processKey, agentId \0 prompt \0 sortedAttachmentIds)` with a per-process
    32-byte key; `sessionId` is excluded on purpose.
- `routes/chat.js` — both handlers call `handleChatStream(req, res, input)` after `requireChatWrite` and
  `chatStreamRateLimiter` (F4). Order of checks: `clientRequestId` syntax → `Last-Event-ID` (400 / 204 unknown|expired /
  422 / 204 gap / 204 complete / 409 / 200 resume) → `clientRequestId` match (422 / 409 / 204 gap when `firstRetainedSeq > 1` / 200 replay / 204 expired) →
  new run. Validation failures (missing agent, attachment rejected/unsupported) are appended as numbered frames and
  the run finishes `failed`, so a resume replays them. A new route `GET /api/chat/streams/:streamId` returns the
  status JSON (404 for unknown or a different principal).
- `adapters/awwalAgentContract.js` — `STREAM_ID_PATTERN`, `buildFrame`, `formatSseFrame({id, data})`,
  `writeSseRetry(res, ms)`; `sendSSE` is unchanged for the id-less internal loopback hop.
- `lib/awwalFrameNormalizer.js` — `proxyNormalizedAwwalSse({responseBody, res, onFrame, signal, connector})`.
  With `onFrame` frames go to the callback and cancellation follows `signal`; with only `res` the old behaviour is kept.
- `lib/agentRegistry.js` — `proxyAgentStream({agent, prompt, sessionId, onFrame, signal})`: the upstream fetch follows
  the run's signal instead of the phone's `res.close`.
- `routes/mockAgents.js` (dev only) — `slow stream` prompt emits 6 TEXT_FRAMEs 300 ms apart and a
  `THOUGHT_FRAME SUCCESS category:"run"`; `GET /api/mock-agents/:agentId/_stats` returns only `{agentId, streamRequests}` and, like the other mock routes,
  requires `Authorization: Bearer dev-<agentId>-key` (401 otherwise); no prompt text is kept.
- `server.js` — CORS `exposedHeaders` (F4 list incl. `Awwal-Stream-Id`, `Awwal-Resume-Status`); shutdown calls
  `streamRuns.closeAll()` before `server.close`.

## Official references used

- https://html.spec.whatwg.org/multipage/server-sent-events.html#event-stream-interpretation (`id`, `retry`, comments)
- https://html.spec.whatwg.org/multipage/server-sent-events.html#the-last-event-id-header
- https://html.spec.whatwg.org/multipage/server-sent-events.html#sse-processing-model (204 = stop reconnecting)
- https://html.spec.whatwg.org/multipage/server-sent-events.html#authoring-notes (keepalive comments)
- https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events/Using_server-sent_events
- https://ktor.io/docs/client-server-sent-events.html and Ktor 3.6.1 `DefaultClientSSESession.kt` (reconnect copies the request and adds `Last-Event-ID`)
- https://datatracker.ietf.org/doc/html/draft-ietf-httpapi-idempotency-key-header (§2.2 no reuse with a different payload, §2.7 422)
- https://expressjs.com/en/resources/middleware/cors.html (`exposedHeaders`)
- https://nodejs.org/docs/latest-v26.x/api/events.html (event bus semantics)

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `AWWAL_STREAM_RETRY_MS` | `3000` (min 1000) | `retry:` value sent first on every 200 stream |
| `AWWAL_STREAM_REPLAY_MAX_FRAMES` | `4000` | frames kept per stream |
| `AWWAL_STREAM_REPLAY_MAX_BYTES` | `1048576` | bytes kept per stream |
| `AWWAL_STREAM_REPLAY_TOTAL_BYTES` | `33554432` | global replay budget |
| `AWWAL_STREAM_RETENTION_MS` | `300000` | how long a finished stream stays resumable |
| `AWWAL_STREAM_DETACH_GRACE_MS` | `120000` | how long a stream with no reader keeps consuming the agent |
| `AWWAL_STREAM_MAX_RUNS` | `200` | retained runs before terminal ones are evicted |

## Tests

- `test/stream-runs.test.js` (unit, no server): id format and `Last-Event-ID` parsing; seq monotonicity and wire
  format; `retry:` first on attach; replay after N; fan-out cursors and the 3-reader cap; frame/byte bounds advancing
  `firstRetainedSeq`; gap detection; global budget eviction order and `maxRuns`; detach grace with `mock.timers`
  (re-attach cancels, expiry aborts and appends `STREAM_DETACHED`); outcome rules; `run.finished` / `approval.requested`
  thin payloads; tombstones (shape, TTL, count); principal isolation; fingerprint binding (sessionId excluded); `closeAll`.
- `test/stream-resumption.test.js` (spawned gateway + mock agents): drop after 2 frames and resume with exactly seq ≥ 3
  (text equals an uninterrupted run; mock counter proves one upstream request per send); `204 complete` after the end;
  idempotent replay from seq 1 without resubmission, including a different `sessionId`; `422 CLIENT_REQUEST_ID_CONFLICT`
  with and without `Last-Event-ID` (counter unchanged); `400 LAST_EVENT_ID_INVALID`, `400 CLIENT_REQUEST_ID_INVALID`,
  `204 unknown` for unknown and foreign-device streams (devices minted via `/api/setup/local-codes` + `/local-exchange`);
  headers, `retry: 3000`, `Access-Control-Expose-Headers`, `id:` before every `data:`; `/api/chat/streams/:id` shape and 404;
  a missing agent producing a replayable failed run.
- `test/stream-replay-gap.test.js` (gateway spawned with `AWWAL_STREAM_REPLAY_MAX_FRAMES=2`): a `clientRequestId` retry
  without `Last-Event-ID` of a run whose oldest frames were dropped answers `204 gap` and the mock counter is unchanged;
  the `_stats` route answers 401 without (or with another agent's) mock key and exposes only the counter.
- `test/chat-stream.test.js` and `test/runtime-events.test.js` are unchanged and still pass.

## Manual verification (real device / server)

1. Pair a phone, start a long Hermes answer, toggle airplane mode for ~10 s, restore: the answer continues without
   duplicated text; the gateway log shows `stream resumed stream=str_… afterSeq=N`.
2. With curl: `curl -N -H "Authorization: Bearer $AWD" -H 'Content-Type: application/json' -d '{"prompt":"…","clientRequestId":"'$(uuidgen)'"}' https://gateway/api/chat/stream`,
   interrupt, then repeat with `-H "Last-Event-ID: <last id>"` and the same body.
3. After the answer ends, repeat once more: `HTTP/1.1 204` with `Awwal-Resume-Status: complete`.
4. Restart the gateway and resume: `204` with `Awwal-Resume-Status: unknown`.

## Known limitations / descoped

- Replay buffers are memory-only; a gateway restart makes every stream `unknown` (client reconciles from history).
- Single gateway instance (no sticky routing across replicas).
- When every reader disconnects for longer than the grace window the stream is `abandoned`; the Hermes run keeps
  running upstream and must be loaded from history.

## Deviations from the spec

- Added `400 CLIENT_REQUEST_ID_INVALID` for a `clientRequestId` that does not match the documented pattern
  (the spec defines the pattern but no error code).
- An idempotent `clientRequestId` retry without `Last-Event-ID` (spec §1.6 step 4, `attach(afterSeq=0)`) answers
  `204 gap` instead when the bounds already dropped frame 1 (`firstRetainedSeq > 1`). Step 4 does not say so, but the
  overflow rule ("buffer overflow → 204 gap, no corrupted text deltas") requires it: a 200 would silently lose the
  start of the answer. Found in review.
- A `Last-Event-ID` whose seq is greater than the run's last seq on a live run returns `204 unknown` (not specified).
- `buildFrame` and `appendFrame` helpers were added; `endTextStream` is no longer used by the chat route.
- `lib/gatewayEvents.js` (specified under F2) was created in this feature because F1 already emits on the bus.
- 409/422/400 JSON bodies use `{success:false, error, code, requestId}` like other gateway errors.
- The contract summary lives in the new `docs/gateway-streaming-contract.md` (spec §1.8); the README table is a shared doc (below).

## Shared docs to update

- `gateway-orchestrator/README.md` "Android Phone Contract": add `GET /api/chat/streams/:streamId` (`chat:write`), mention
  `clientRequestId`, `Last-Event-ID`, `Awwal-Stream-Id`, `Awwal-Resume-Status`; add `LAST_EVENT_ID_INVALID`,
  `CLIENT_REQUEST_ID_INVALID`, `CLIENT_REQUEST_ID_CONFLICT`, `STREAM_SUBSCRIBERS_EXCEEDED` to the error codes; list the
  `AWWAL_STREAM_*` variables; link `docs/gateway-streaming-contract.md`.
- `docs/OFFICIAL_DOCUMENTATION.md`: MDN SSE guide, Ktor client SSE page, IETF Idempotency-Key draft, `node:events`.

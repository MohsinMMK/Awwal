# Gateway plugins (in-process, built-in only)

The gateway can run reviewed, in-tree plugins around the chat path. Operators enable them by name:

```bash
AWWAL_GATEWAY_PLUGINS=secret-redaction,run-metrics
```

Each name must match `^[a-z][a-z0-9-]{1,40}$`, at most 8 names, no duplicates, and every name must exist in the
**static registry** `gateway-orchestrator/plugins/index.js`. An invalid or unknown name makes
`validateRuntimeConfig()` throw at startup. There is no dynamic `import()` from paths, URLs or env
(enforced by an ESLint `no-restricted-syntax` rule and a source-scan test).

## Built-ins

| Name | Hooks | What it does |
| --- | --- | --- |
| `secret-redaction` | `beforeAgentRequest` | Replaces high-confidence credential formats in chat prompts and slash-command text with `[redacted:<kind>]` (PEM private keys, Awwal device tokens, `whsec_` webhook secrets, `um_` pairing secrets, GitHub `ghp_/gho_/ghu_/ghs_/ghr_/github_pat_`, AWS `AKIA/ASIA`, `sk-` keys, Slack `xox?-`, Google `AIza`, JWTs). The phone gets a THOUGHT row "Secrets removed before sending" with the count (never the values). `status()` → `{redactedMessages, redactedValues, byKind}`. |
| `run-metrics` | `onStreamFrame`, `onRunCompleted` | Counts run outcomes and keeps the last 200 runs for p50/p95 duration and time-to-first-text. `status()` → `{runs:{completed,failed,cancelled,interrupted,abandoned}, durationMs:{p50,p95}, firstTextMs:{p50,p95}, windowSize}`. |

Redaction is defense in depth: only prefixed formats are matched, so false negatives are possible.
Because the gateway redacts before sending, Hermes' history shows `[redacted:…]` while the phone's local row
shows the original text; Android binds the message through `remoteMessageId`, not text equality.

## Module contract (`apiVersion: 1`)

```js
export default {
  name: 'secret-redaction', version: '1.0.0', apiVersion: 1,
  description: 'Removes credential-like strings from outbound prompts.',
  hooks: ['beforeAgentRequest'],            // declared; the host only calls declared hooks
  async setup(ctx) {                         // ctx = { name, logger, gatewayVersion, environment } (frozen)
    return {
      async beforeAgentRequest(request, { signal }) {
        // request (frozen): { kind:'chat'|'command', agentId, agentName, sessionId, prompt,
        //                     requestId, streamId|null, principalType:'device'|'operator' }
        return { prompt: '…', notice: { activity: '…', thought: '…' } }; // or undefined = unchanged
      },
      onStreamFrame(frame, meta) {},         // frame: deep-frozen clone; meta: { streamId, seq, agentId, sessionId }
      onRunCompleted(run) {},                // { streamId, runId, agentId, sessionId, outcome, status, startedAt, finishedAt, durationMs, frameCount, firstTextMs, errorCode }
      status() { return {}; },               // JSON-safe, ≤ 4 KiB (else metrics: null)
      async close() {}
    };
  }
};
```

## Hook semantics

- **Order**: `setup` runs serially in allowlist order (Fastify `onReady`); `beforeAgentRequest` is chained in
  allowlist order, each plugin seeing the previous plugin's prompt (Express "middleware loaded first runs first");
  `close` runs in reverse order with a 2 s bound each (Fastify `onClose`).
- **`beforeAgentRequest` fails closed**: a throw, a 500 ms timeout, a non-object return, a non-string prompt, or a prompt
  longer than the original + 1 KiB raises `PluginRejectedError`. Chat then appends
  `THOUGHT_FRAME {state:"FAILED", category:"plugin", code:"PLUGIN_REJECTED", activity:"Message blocked by gateway policy"}`
  plus a TEXT_FRAME and finishes the stream `failed`; `POST /api/agents/:agentId/commands/execute` answers
  `422 {code:"PLUGIN_REJECTED"}`. This is a **deliberate deviation** from Hermes' `pre_llm_call`, which fails open
  (a throw or timeout is logged and skipped). The gateway follows the fail-closed model of Hermes' `pre_tool_call`
  because the only pre-request plugin is a security policy and a silently skipped redaction is unsafe.
- **The 500 ms bound only covers asynchronous waiting.** Hooks run on the gateway's main thread; `Promise.race` with a
  timer cannot interrupt synchronous work, so the timeout fires only after a CPU-bound hook returns. A built-in must keep
  its synchronous work linear in the input (no backtracking-prone regexes such as lazy `[\s\S]*?` bodies or unbounded
  segments that can restart inside the same run) and bound its input; `secret-redaction` has 1 MiB ReDoS regression tests.
- **Notices** become `THOUGHT_FRAME {state:"RUNNING", category:"plugin", activity, thought, plugin}` before the upstream starts.
- **Observers** (`onStreamFrame`, `onRunCompleted`) subscribe to the gateway event bus and run via `setImmediate`, so a slow
  plugin never blocks streaming. Errors and rejections are counted (`stats.errors`, `lastErrorAt`) and logged as
  `[plugin:<name>] hook=<hook> error=<ErrorName>` — never the message, which may contain user data. One frozen
  `structuredClone` is shared by all observers of a frame.
- **Startup**: a `setup` failure, an undeclared hook, or an unknown declared hook makes the gateway refuse to start.
- **No plugins enabled**: no event listeners and no clones (zero overhead).
- Plugins never receive `db`, config secrets, or mutable frames.

## Adding a built-in

1. Create `gateway-orchestrator/plugins/<name>/index.js` exporting the frozen module object above.
2. Import it statically in `plugins/index.js` and add it to `BUILTIN_PLUGINS`.
3. Add unit tests (`test/<name>-plugin.test.js`) and extend `test/plugin-host.test.js` if it needs a new host behaviour.
4. Document it in the table above. The change goes through normal code review.

Loaded plugins, their hooks, invocation/error counters and `status()` metrics appear in `GET /api/system/status` → `plugins`.

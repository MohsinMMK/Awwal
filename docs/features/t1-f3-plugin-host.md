# T1-F3 — In-process plugin host with lifecycle hooks

## What it does (user-facing)

An operator enables reviewed, built-in plugins by name with `AWWAL_GATEWAY_PLUGINS=secret-redaction,run-metrics`.

- `secret-redaction` removes credential-like strings (GitHub/AWS/Slack/Google/`sk-` keys, JWTs, PEM private keys,
  Awwal device tokens, webhook and pairing secrets) from chat prompts and slash-command text before they leave the
  gateway. The phone shows a THOUGHT activity row "Secrets removed before sending" with the number of values removed.
- `run-metrics` collects run counts and latency percentiles (duration and time to first text).
- Loaded plugins, their hooks and health are visible in `GET /api/system/status` (F5).

The operator/developer guide (contract, order, fail-closed vs. observational, adding a built-in) is
[`docs/gateway-plugins.md`](../gateway-plugins.md).

## How it works

- `plugins/index.js` — static registry `BUILTIN_PLUGINS` (frozen name → module map), `parsePluginList`,
  `validatePluginAllowlist` (name regex `^[a-z][a-z0-9-]{1,40}$`, ≤ 8, known, no duplicates).
- `config.js` — `plugins.enabled` from `AWWAL_GATEWAY_PLUGINS`; `validateRuntimeConfig()` validates the allowlist first and throws on any problem.
- `lib/pluginHost.js` — `createPluginHost({ names, registry, logger, events, gatewayVersion, environment })` with
  `start()`, `beforeAgentRequest(request)`, `describe()`, `close()`; `PluginRejectedError`; singleton `getPluginHost()` /
  `setPluginHost()`.
  - `start()` validates each module (`name`, `apiVersion: 1`, `setup`, declared hooks ⊆ `beforeAgentRequest|onStreamFrame|onRunCompleted`),
    runs `setup(ctx)` serially, rejects returned hooks that were not declared, and subscribes observers to
    `stream.frame` / `run.finished` on the gateway event bus (only when a plugin uses them).
  - `beforeAgentRequest` chains plugins in order with a 500 ms bound each and fails closed (see the guide).
  - Observers run deferred via `setImmediate` on deep-frozen clones; errors are counted and logged by error name only.
  - `describe()` → `[{name, version, description, hooks, status:"loaded", stats:{invocations, errors, lastErrorAt}, metrics}]`.
  - `close()` unsubscribes and closes plugins in reverse order with a 2 s bound.
- `server.js` — creates the host right after `validateRuntimeConfig()`, awaits `start()` before loading the store and
  listening (a setup failure aborts startup), logs `Gateway plugins: …`, and closes it during shutdown.
- `routes/chat.js` — new-stream path calls `beforeAgentRequest({kind:'chat', …, streamId})` after validation; notices are
  appended as `category:"plugin"` thoughts before the upstream starts; rejection appends `PLUGIN_REJECTED` frames and
  finishes `failed`. The idempotency fingerprint (F1) is computed over the original prompt the phone sent.
- `routes/agents.js` — `POST /api/agents/:agentId/commands/execute` calls it with `kind:'command'` and `prompt = rawText`;
  rejection returns `422 {success:false, code:"PLUGIN_REJECTED"}`.
- `eslint.config.js` — `no-restricted-syntax` forbids `ImportExpression` in `plugins/**` and `lib/pluginHost.js`.

## Official references used

- https://expressjs.com/en/guide/writing-middleware.html (load order = execution order; configurable factory pattern)
- https://fastify.dev/docs/latest/Reference/Hooks/ (named lifecycle hooks, `onReady`/`onClose`, async hooks)
- https://fastify.dev/docs/latest/Reference/Plugins/ (registration, encapsulation, ESM default export)
- https://nodejs.org/docs/latest-v26.x/api/events.html (synchronous ordered listeners, `captureRejections`, `'error'` listener)
- https://hermes-agent.nousresearch.com/docs/user-guide/features/hooks (explicit enablement; `pre_tool_call` fails closed, `pre_llm_call` fails open)
- https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/about-authentication-to-github#githubs-token-formats
- https://docs.aws.amazon.com/IAM/latest/UserGuide/reference_identifiers.html#identifiers-prefixes
- https://www.rfc-editor.org/rfc/rfc7468 (PEM encapsulation)

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `AWWAL_GATEWAY_PLUGINS` | empty | Comma list of built-in plugin names to enable (`secret-redaction`, `run-metrics`) |

Added (empty) to `.env.production.example`, `.env.staging.example` and `deploy/khanect/gateway.env.example`.

## Tests

- `test/plugin-host.test.js`: allowlist order for setup and reverse order for close; unknown/invalid/duplicate/too many names
  rejected by `validateRuntimeConfig`/`validatePluginAllowlist`; setup throw rejects `start()`; undeclared and unknown hooks rejected;
  `beforeAgentRequest` chain (A's output feeds B, frozen request, notices); timeout → `PluginRejectedError`; throw, oversize and
  wrong-type returns rejected and error messages never logged; observers get frozen clones, a throwing/rejecting observer is
  counted and does not stop the next one; `describe()` shape and `metrics:null` on a throwing `status()`; no plugins → no listeners;
  built-ins load through the real registry; source scan for `import(` in `plugins/` and `lib/pluginHost.js`.
- `test/secret-redaction-plugin.test.js`: table-driven positives for every kind, negatives (prose, `sk_` without a dash, short tokens,
  `https://github.com/ghp`, `AKIA` alone, `eyJ` alone, short `whsec_`), multiple values counted, idempotency, notice text and `status()`.
- `test/stream-resumption.test.js` (spawned with `AWWAL_GATEWAY_PLUGINS=secret-redaction,run-metrics`): a `ghp_` token reaches the mock
  agent redacted (the mock echoes it, and the dev `_stats` counter records the redacted prompt), the stream carries the plugin notice before
  the agent output, the token never appears on the wire, and slash-command text is redacted too. The `/api/system/status` plugin listing
  is asserted by F5's tests.

## Manual verification

1. Set `AWWAL_GATEWAY_PLUGINS=secret-redaction,run-metrics` and restart; the boot log shows `Gateway plugins: secret-redaction, run-metrics`.
2. Send "my key is AKIAIOSFODNN7EXAMPLE" from the phone: the chat shows "Secrets removed before sending"; Hermes session history shows
   `[redacted:aws_access_key_id]`.
3. Set `AWWAL_GATEWAY_PLUGINS=nope` and start: the gateway refuses to start with `unknown plugin "nope"`.
4. `curl -H "Authorization: Bearer $KEY" https://gateway/api/system/status | jq .plugins`.

## Known limitations / descoped

Third-party or out-of-tree plugins, plugin HTTP routes, frame mutation in `onStreamFrame`, per-plugin options.
Redaction can have false negatives (prefixed formats only). Notices are not surfaced on the commands route (JSON pass-through).

## Deviations from the spec

- The frozen request also carries `agentName` (the spec's notice text names the agent, but the request only had `agentId`).
- `beforeAgentRequest` receives a second argument `{ signal }` (the host's abort signal) so a plugin can stop work on timeout.
- The timeout uses a ref'd `setTimeout` plus `AbortController` instead of `AbortSignal.timeout`: the latter's timer is unref'd, so
  a hanging plugin with nothing else keeping the event loop alive would never settle the race (found by the unit test).
- `run-metrics` `runs` counters are cumulative since boot; percentiles use the last-200 window (`windowSize`).
- `run.finished` summaries include `status` and `errorCode` in addition to the spec's `onRunCompleted` fields.

## Shared docs to update

- `gateway-orchestrator/README.md`: plugin enablement (`AWWAL_GATEWAY_PLUGINS`), link `docs/gateway-plugins.md`, error code `PLUGIN_REJECTED`.
- `agents.md` Gateway Invariants: "plugins load only from the static registry via `AWWAL_GATEWAY_PLUGINS`".
- `docs/OFFICIAL_DOCUMENTATION.md`: Fastify Hooks/Plugins pages (design precedent), `node:events`.

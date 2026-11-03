# Gateway webhooks (Standard Webhooks)

The gateway can POST signed JSON events to HTTPS endpoints the owner registers. Payloads follow the
[Standard Webhooks](https://www.standardwebhooks.com/) specification, so any Standard Webhooks library can verify them.

These are **gateway-level** Awwal events. They are separate from Hermes' own `hooks.outbound`
(GitHub-style `X-Hermes-Signature-256`, best effort, one retry), which this feature does not replace.

## Events

| Type | `data` (thin: never prompts, response text, approval command text, tokens or account ids) |
| --- | --- |
| `run.completed`, `run.failed`, `run.cancelled` | `{streamId, runId\|null, agentId, sessionId, status, startedAt, finishedAt, durationMs, frameCount, errorCode?}` |
| `approval.requested` | `{streamId, runId, agentId, sessionId, approvalId, title}` |
| `device.paired` | `{deviceId, method:"cloud"\|"local_recovery"\|"migration"}` |
| `device.revoked` | `{deviceId}` |
| `agent.status_changed` | `{agentId, previousStatus\|null, status:"connected"\|"disconnected"\|"reconnecting"\|"removed", source:"registry"\|"bridge"\|"setup"}` |
| `webhook.test` | `{endpointId, message:"Test event from Awwal Gateway"}` |

Every `data` also carries `gatewayId`. Runs that end `interrupted` or `abandoned` emit nothing (the outcome is unknown;
reconcile from history). An endpoint subscribed to `["*"]` receives every type except `webhook.test`, which is only sent by
the test route.

## Wire format

```
POST /your/path HTTP/1.1
content-type: application/json
user-agent: Awwal-Gateway-Webhooks/1
webhook-id: msg_9b0Z…                       (same on every retry of this event)
webhook-timestamp: 1793701200               (Unix seconds, fresh per attempt)
webhook-signature: v1,base64… v1,base64…    (two entries for 24 h after a secret rotation)

{"type":"run.completed","timestamp":"2026-11-03T10:20:00.000Z","data":{"gatewayId":"…","streamId":"str_…",…}}
```

Signature: `v1,` + base64(HMAC-SHA256(base64decode(secret without "whsec_"), "${webhook-id}.${webhook-timestamp}.${body}")).

### Receiver verification (Node, no dependencies)

```js
import crypto from 'node:crypto';

export function verifyAwwalWebhook({ secret, headers, rawBody, toleranceSeconds = 300 }) {
  const id = headers['webhook-id'];
  const timestamp = Number(headers['webhook-timestamp']);
  if (!id || !Number.isInteger(timestamp)) return false;
  if (Math.abs(Math.floor(Date.now() / 1000) - timestamp) > toleranceSeconds) return false; // replay guard
  const key = Buffer.from(secret.replace(/^whsec_/, ''), 'base64');
  const expected = crypto.createHmac('sha256', key).update(`${id}.${timestamp}.${rawBody}`).digest();
  return String(headers['webhook-signature'] || '').split(' ').some((entry) => {
    const [version, signature] = entry.split(',');
    const provided = Buffer.from(signature || '', 'base64');
    return version === 'v1' && provided.length === expected.length && crypto.timingSafeEqual(provided, expected);
  });
}
```

Verify against the **raw** body bytes before parsing JSON, and de-duplicate on `webhook-id`.

## Delivery semantics

- 2xx = success. 3xx = failure (redirects are never followed). 410 = the endpoint is disabled (`disabledReason:"gone"`) and its
  pending deliveries fail. Anything else (including timeouts and connection errors) is retried.
- Schedule after the first attempt: 5 s, 5 min, 30 min, 2 h, 5 h, 10 h, 14 h (8 attempts, ~31.6 h), each ±10 % jitter.
  `Retry-After` on 429/502/503/504 raises the next delay (capped at 24 h).
- After 10 consecutive messages that exhausted all attempts the endpoint is auto-disabled (`disabledReason:"consecutive_failures"`)
  and a `webhook.endpoint.disabled` audit event is recorded. Re-enable it with `PATCH {enabled:true}`.
- At most 4 deliveries in flight overall and 1 per endpoint. Request timeout 15 s (`AWWAL_WEBHOOK_TIMEOUT_MS`, 1–30 s).
  At most 4 KiB of the response is read and then discarded.
- The schedule is persisted; after a gateway restart pending deliveries resume.

## Admin API (scope `owner:manage`; mutations also require a trusted Origin)

| Method | Path | Result |
| --- | --- | --- |
| GET | `/api/webhooks/event-types` | `200 {eventTypes:[{type, description}]}` |
| POST | `/api/webhooks/endpoints` | `{url, description?, events}` → `201 {endpoint, secret}` (the **only** time the secret is returned) · `400 WEBHOOK_URL_INVALID / WEBHOOK_EVENTS_INVALID / WEBHOOK_DESCRIPTION_INVALID` · `409 WEBHOOK_ENDPOINT_LIMIT` |
| GET | `/api/webhooks/endpoints` | `200 {endpoints:[endpoint]}` |
| GET | `/api/webhooks/endpoints/:endpointId` | `200 {endpoint}` · `404` |
| PATCH | `/api/webhooks/endpoints/:endpointId` | `{description?, events?, enabled?}` → `200 {endpoint}` · `400 WEBHOOK_URL_IMMUTABLE` (delete and recreate) |
| DELETE | `/api/webhooks/endpoints/:endpointId` | `200 {success:true}` (pending deliveries are dropped) |
| POST | `/api/webhooks/endpoints/:endpointId/rotate-secret` | `200 {endpoint, secret}`; the previous secret keeps signing for 24 h |
| POST | `/api/webhooks/endpoints/:endpointId/test` | `202 {deliveryId, messageId}` · `409 WEBHOOK_ENDPOINT_DISABLED` |
| GET | `/api/webhooks/endpoints/:endpointId/deliveries?limit=50` | `200 {deliveries:[delivery]}` newest first, limit 1–50 |
| POST | `/api/webhooks/deliveries/:deliveryId/retry` | `202 {deliveryId}` · `409 WEBHOOK_DELIVERY_NOT_RETRYABLE` · `404` |

All responses are `Cache-Control: no-store`. With `AWWAL_WEBHOOKS_ENABLED=false` every route answers
`503 {code:"WEBHOOKS_DISABLED"}` with `Retry-After: 300`.

```json
{ "endpointId": "whe_…", "url": "https://hooks.example.com/awwal", "description": "Ops channel",
  "events": ["run.completed","run.failed"], "enabled": true, "disabledReason": null,
  "createdAt": "ISO", "updatedAt": "ISO", "secretRotatedAt": "ISO|null",
  "stats": { "lastDeliveryAt": "ISO|null", "lastStatus": "succeeded|failed|null", "consecutiveFailures": 0 } }
```

```json
{ "deliveryId": "whd_…", "endpointId": "whe_…", "messageId": "msg_…", "eventType": "run.completed",
  "status": "pending|delivering|succeeded|failed|dropped", "attemptCount": 2,
  "attempts": [{ "attemptedAt": "ISO", "statusCode": 503, "durationMs": 140, "error": null }],
  "nextAttemptAt": "ISO|null", "createdAt": "ISO", "payloadBytes": 312 }
```

`attempts[].error` is `null` or one of `DNS_BLOCKED`, `TIMEOUT`, `CONNECTION`, `TLS`.

## Egress safety (SSRF)

- Only `https:` URLs (plus `http:` when `AWWAL_WEBHOOK_ALLOW_HTTP=true`, which the gateway refuses in production), no userinfo,
  no fragment, at most 2048 characters, and no `localhost`, `*.localhost`, `*.internal`, `metadata.google.internal` or
  `metadata.amazonaws.com` hosts.
- At delivery time every A/AAAA record must be public; the custom `lookup` passed to `http.request` rejects the request if
  **any** address is in 0/8, 10/8, 100.64/10, 127/8, 169.254/16, 172.16/12, 192.0.0/24, 192.168/16, 198.18/15, 224/4, 240/4,
  255.255.255.255, `::`, `::1`, fc00::/7, fe80::/10 or ff00::/8 (IPv4-mapped IPv6 included), so the socket only ever connects to
  a checked address. IP-literal URLs are checked directly.
- `AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS=true` disables the address checks (local testing only).

## Configuration

| Variable | Default | Notes |
| --- | --- | --- |
| `AWWAL_WEBHOOKS_ENABLED` | `true` | `false` makes the routes answer 503 and enqueueing a no-op |
| `AWWAL_WEBHOOK_TIMEOUT_MS` | `15000` | clamped to 1000–30000 |
| `AWWAL_WEBHOOK_MAX_ENDPOINTS` | `20` | |
| `AWWAL_WEBHOOK_MAX_ATTEMPTS` | `8` | |
| `AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS` | `false` | |
| `AWWAL_WEBHOOK_ALLOW_HTTP` | `false` | startup fails if `true` in production |

## Storage

JSON store version 7 (`webhookEndpoints`, `webhookDeliveries`, file mode 0600) or Postgres tables `webhook_endpoints` and
`webhook_deliveries` (`migrations/004_webhooks.sql`, also created by `postgresStore.init()`). The HMAC secret is stored
recoverably (HMAC needs the key) with the same protection as `connected_agents.api_key`; it is never logged and never returned
after create/rotate. Delivery bodies are kept only while a retry is possible; response bodies are never stored.

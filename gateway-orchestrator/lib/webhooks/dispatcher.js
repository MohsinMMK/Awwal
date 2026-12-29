import crypto from 'node:crypto';
import { deliver as defaultDeliver } from './egress.js';
import { eventMatches } from './eventTypes.js';
import { generateSecret as generateEndpointSecret, newMessageId, signatureHeader } from './signing.js';

// Standard Webhooks retry schedule (first 8 rows of the spec's example, ~31.6 h in total):
// immediate, 5 s, 5 min, 30 min, 2 h, 5 h, 10 h, 14 h. ±10 % jitter is applied.
export const RETRY_SCHEDULE_MS = Object.freeze([0, 5e3, 3e5, 1.8e6, 7.2e6, 1.8e7, 3.6e7, 5.04e7]);
export const MAX_DELIVERY_LOG = 500;
export const ENDPOINT_DELIVERY_PAGE = 50;
export const AUTO_DISABLE_AFTER_FAILED_MESSAGES = 10;
const MAX_IN_FLIGHT = 4;
const MAX_RETRY_AFTER_MS = 24 * 60 * 60 * 1000;
const THROTTLE_STATUSES = new Set([429, 502, 503, 504]);
const PERSIST_DEBOUNCE_MS = 1000;
const STOP_WAIT_MS = 5000;
const ROTATION_OVERLAP_MS = 24 * 60 * 60 * 1000;

const iso = (ms) => (Number.isFinite(ms) && ms !== null ? new Date(ms).toISOString() : null);
export const newEndpointId = () => `whe_${crypto.randomBytes(16).toString('base64url')}`;
export const newDeliveryId = () => `whd_${crypto.randomBytes(16).toString('base64url')}`;

export class WebhookDispatcherError extends Error {
  constructor(code, message) {
    super(message);
    this.name = 'WebhookDispatcherError';
    this.code = code;
  }
}

/** Public endpoint shape: never contains secret material. */
export const publicEndpoint = (endpoint) => ({
  endpointId: endpoint.endpointId,
  url: endpoint.url,
  description: endpoint.description || '',
  events: [...(endpoint.events || [])],
  enabled: Boolean(endpoint.enabled),
  disabledReason: endpoint.disabledReason || null,
  createdAt: iso(endpoint.createdAt),
  updatedAt: iso(endpoint.updatedAt),
  secretRotatedAt: iso(endpoint.secretRotatedAt),
  stats: {
    lastDeliveryAt: iso(endpoint.stats?.lastDeliveryAt ?? null),
    lastStatus: endpoint.stats?.lastStatus || null,
    consecutiveFailures: Number(endpoint.stats?.consecutiveFailures) || 0
  }
});

export const publicDelivery = (delivery) => ({
  deliveryId: delivery.deliveryId,
  endpointId: delivery.endpointId,
  messageId: delivery.messageId,
  eventType: delivery.eventType,
  status: delivery.status,
  attemptCount: delivery.attemptCount,
  attempts: (delivery.attempts || []).map((attempt) => ({
    attemptedAt: iso(attempt.attemptedAt),
    statusCode: attempt.statusCode ?? null,
    durationMs: attempt.durationMs ?? null,
    error: attempt.error ?? null
  })),
  nextAttemptAt: iso(delivery.nextAttemptAt),
  createdAt: iso(delivery.createdAt),
  payloadBytes: delivery.payloadBytes
});

export function createWebhookDispatcher({
  db,
  persist = () => Promise.resolve(),
  now = () => Date.now(),
  deliver = defaultDeliver,
  config = {},
  gatewayId = () => '',
  random = Math.random,
  recordAudit = () => {},
  setTimer = (fn, ms) => setTimeout(fn, ms),
  clearTimer = (timer) => clearTimeout(timer)
}) {
  const settings = {
    enabled: config.enabled !== false,
    timeoutMs: config.timeoutMs || 15_000,
    maxEndpoints: config.maxEndpoints || 20,
    maxAttempts: Math.max(1, config.maxAttempts || RETRY_SCHEDULE_MS.length),
    allowPrivateNetworks: Boolean(config.allowPrivateNetworks)
  };
  const inFlight = new Map(); // deliveryId -> promise
  const busyEndpoints = new Set();
  let timer = null;
  let timerDueAt = null;
  let persistTimer = null;
  let running = false;

  const endpoints = () => db.webhookEndpoints;
  const deliveries = () => db.webhookDeliveries;

  const persistNow = () => Promise.resolve()
    .then(() => persist())
    .catch((error) => console.warn(`[webhooks] persist failed error=${error?.name || 'Error'}`));

  const persistSoon = () => {
    if (persistTimer) return;
    persistTimer = setTimer(() => {
      persistTimer = null;
      void persistNow();
    }, PERSIST_DEBOUNCE_MS);
    persistTimer?.unref?.();
  };

  const delayFor = (attemptCount) => {
    const base = RETRY_SCHEDULE_MS[Math.min(attemptCount, RETRY_SCHEDULE_MS.length - 1)];
    const jitter = 1 + ((random() * 0.2) - 0.1);
    return Math.round(base * jitter);
  };

  const pruneLog = () => {
    const list = deliveries();
    if (list.length <= MAX_DELIVERY_LOG) return;
    const terminal = new Set(['succeeded', 'failed', 'dropped']);
    let excess = list.length - MAX_DELIVERY_LOG;
    // Oldest terminal deliveries go first, then the oldest of anything.
    for (let index = 0; index < list.length && excess > 0;) {
      if (terminal.has(list[index].status) && !inFlight.has(list[index].deliveryId)) {
        list.splice(index, 1);
        excess -= 1;
      } else {
        index += 1;
      }
    }
    while (list.length > MAX_DELIVERY_LOG) list.shift();
  };

  const addDelivery = ({ endpoint, messageId, eventType, body }) => {
    const createdAt = now();
    const delivery = {
      deliveryId: newDeliveryId(),
      endpointId: endpoint.endpointId,
      messageId,
      eventType,
      status: 'pending',
      attemptCount: 0,
      attempts: [],
      nextAttemptAt: createdAt,
      createdAt,
      body,
      payloadBytes: Buffer.byteLength(body),
      manual: false
    };
    deliveries().push(delivery);
    pruneLog();
    return delivery;
  };

  const buildBody = (type, data) => JSON.stringify({
    type,
    timestamp: new Date(now()).toISOString(),
    data: { ...data, gatewayId: gatewayId() || '' }
  });

  const disableEndpoint = (endpoint, reason) => {
    endpoint.enabled = false;
    endpoint.disabledReason = reason;
    endpoint.updatedAt = now();
    for (const delivery of deliveries()) {
      if (delivery.endpointId === endpoint.endpointId && delivery.status === 'pending') {
        delivery.status = 'failed';
        delivery.nextAttemptAt = null;
      }
    }
    recordAudit('webhook.endpoint.disabled', { endpointId: endpoint.endpointId, reason });
    console.warn(`[webhooks] endpoint disabled endpoint=${endpoint.endpointId} reason=${reason}`);
  };

  const dueDeliveries = () => deliveries()
    .filter((delivery) => {
      if (delivery.status !== 'pending' || inFlight.has(delivery.deliveryId)) return false;
      const endpoint = endpoints().get(delivery.endpointId);
      return Boolean(endpoint?.enabled) && !busyEndpoints.has(delivery.endpointId);
    })
    .sort((left, right) => left.nextAttemptAt - right.nextAttemptAt);

  const schedule = () => {
    // With every slot busy, the next finished attempt reschedules; a due timer would only spin.
    if (!running || inFlight.size >= MAX_IN_FLIGHT) return;
    const next = dueDeliveries()[0];
    if (!next) {
      if (timer) clearTimer(timer);
      timer = null;
      timerDueAt = null;
      return;
    }
    const dueAt = next.nextAttemptAt;
    if (timer && timerDueAt !== null && timerDueAt <= dueAt) return;
    if (timer) clearTimer(timer);
    timerDueAt = dueAt;
    timer = setTimer(() => {
      timer = null;
      timerDueAt = null;
      pump();
    }, Math.max(0, dueAt - now()));
    timer?.unref?.();
  };

  const attempt = async (delivery, endpoint) => {
    delivery.status = 'delivering';
    const startedAt = now();
    const timestamp = Math.floor(startedAt / 1000);
    const secrets = [endpoint.secret];
    if (endpoint.previousSecret && Number(endpoint.previousSecretExpiresAt) > startedAt) secrets.push(endpoint.previousSecret);
    const headers = {
      'webhook-id': delivery.messageId,
      'webhook-timestamp': String(timestamp),
      'webhook-signature': signatureHeader(secrets, { msgId: delivery.messageId, timestamp, body: delivery.body })
    };
    let result = null;
    let errorCode = null;
    try {
      result = await deliver({
        url: endpoint.url,
        headers,
        body: delivery.body,
        timeoutMs: settings.timeoutMs,
        allowPrivate: settings.allowPrivateNetworks
      });
    } catch (error) {
      errorCode = String(error?.code || 'CONNECTION');
    }
    const finishedAt = now();
    // Endpoint deleted (or delivery dropped) while in flight: discard the result.
    const current = endpoints().get(delivery.endpointId);
    if (!current || delivery.status !== 'delivering') return;
    const statusCode = Number.isInteger(result?.statusCode) ? result.statusCode : null;
    delivery.attemptCount += 1;
    delivery.attempts.push({
      attemptedAt: startedAt,
      statusCode,
      durationMs: result?.durationMs ?? Math.max(0, finishedAt - startedAt),
      error: errorCode
    });
    if (delivery.attempts.length > 20) delivery.attempts.splice(0, delivery.attempts.length - 20);
    current.stats = { ...(current.stats || {}), lastDeliveryAt: finishedAt };

    if (statusCode !== null && statusCode >= 200 && statusCode < 300) {
      delivery.status = 'succeeded';
      delivery.nextAttemptAt = null;
      delivery.body = null;
      current.stats.lastStatus = 'succeeded';
      current.stats.consecutiveFailures = 0;
      return;
    }
    current.stats.lastStatus = 'failed';
    if (statusCode === 410) {
      delivery.status = 'failed';
      delivery.nextAttemptAt = null;
      disableEndpoint(current, 'gone');
      return;
    }
    // 3xx is a failure (redirects are never followed); any non-2xx or error is retried.
    if (delivery.manual || delivery.attemptCount >= settings.maxAttempts) {
      delivery.status = 'failed';
      delivery.nextAttemptAt = null;
      delivery.manual = false;
      current.stats.consecutiveFailures = (Number(current.stats.consecutiveFailures) || 0) + 1;
      if (current.stats.consecutiveFailures >= AUTO_DISABLE_AFTER_FAILED_MESSAGES) {
        disableEndpoint(current, 'consecutive_failures');
      }
      return;
    }
    let delay = delayFor(delivery.attemptCount);
    if (statusCode !== null && THROTTLE_STATUSES.has(statusCode) && Number.isFinite(result?.retryAfterSeconds)) {
      delay = Math.min(Math.max(delay, result.retryAfterSeconds * 1000), MAX_RETRY_AFTER_MS);
    }
    delivery.status = 'pending';
    delivery.nextAttemptAt = finishedAt + delay;
  };

  const pump = () => {
    if (!running) return;
    for (const delivery of dueDeliveries()) {
      if (inFlight.size >= MAX_IN_FLIGHT) break;
      if (delivery.nextAttemptAt > now()) break;
      if (busyEndpoints.has(delivery.endpointId)) continue;
      const endpoint = endpoints().get(delivery.endpointId);
      busyEndpoints.add(delivery.endpointId);
      const task = attempt(delivery, endpoint)
        .catch((error) => console.warn(`[webhooks] attempt failed error=${error?.name || 'Error'}`))
        .finally(() => {
          inFlight.delete(delivery.deliveryId);
          busyEndpoints.delete(delivery.endpointId);
          persistSoon();
          schedule();
          pump();
        });
      inFlight.set(delivery.deliveryId, task);
    }
    schedule();
  };

  const kick = () => {
    persistSoon();
    pump();
  };

  return {
    settings,

    start() {
      if (running) return;
      running = true;
      for (const delivery of deliveries()) {
        if (delivery.status === 'delivering') delivery.status = 'pending';
        if (delivery.status === 'pending' && !Number.isFinite(delivery.nextAttemptAt)) delivery.nextAttemptAt = now();
      }
      pump();
    },

    async stop() {
      running = false;
      if (timer) clearTimer(timer);
      timer = null;
      timerDueAt = null;
      if (persistTimer) clearTimer(persistTimer);
      persistTimer = null;
      const pending = Promise.allSettled([...inFlight.values()]);
      let waitTimer;
      await Promise.race([pending, new Promise((resolve) => { waitTimer = setTimeout(resolve, STOP_WAIT_MS); waitTimer.unref?.(); })]);
      clearTimeout(waitTimer);
      for (const delivery of deliveries()) {
        if (delivery.status === 'delivering') delivery.status = 'pending';
      }
      await persistNow();
    },

    /** Creates one delivery per matching enabled endpoint; all share one `msg_` id. */
    enqueue(type, data = {}) {
      if (!settings.enabled) return null;
      const targets = [...endpoints().values()].filter((endpoint) => endpoint.enabled && eventMatches(endpoint.events, type));
      if (targets.length === 0) return null;
      const body = buildBody(type, data);
      const messageId = newMessageId();
      const created = targets.map((endpoint) => addDelivery({ endpoint, messageId, eventType: type, body }));
      kick();
      return { messageId, deliveryIds: created.map((delivery) => delivery.deliveryId) };
    },

    sendTest(endpointId) {
      const endpoint = endpoints().get(endpointId);
      if (!endpoint) return null;
      if (!endpoint.enabled) throw new WebhookDispatcherError('WEBHOOK_ENDPOINT_DISABLED', 'Enable the endpoint before sending a test event.');
      const body = buildBody('webhook.test', { endpointId, message: 'Test event from Awwal Gateway' });
      const delivery = addDelivery({ endpoint, messageId: newMessageId(), eventType: 'webhook.test', body });
      kick();
      return { deliveryId: delivery.deliveryId, messageId: delivery.messageId };
    },

    retryDelivery(deliveryId) {
      const delivery = deliveries().find((item) => item.deliveryId === deliveryId);
      if (!delivery) return null;
      const endpoint = endpoints().get(delivery.endpointId);
      if (!endpoint || !endpoint.enabled || !delivery.body || delivery.status === 'succeeded' || delivery.status === 'delivering') {
        throw new WebhookDispatcherError('WEBHOOK_DELIVERY_NOT_RETRYABLE', 'This delivery cannot be retried.');
      }
      if (delivery.status === 'failed' || delivery.status === 'dropped') delivery.manual = true;
      delivery.status = 'pending';
      delivery.nextAttemptAt = now();
      kick();
      return { deliveryId: delivery.deliveryId };
    },

    createEndpoint({ url, description = '', events }) {
      if (endpoints().size >= settings.maxEndpoints) {
        throw new WebhookDispatcherError('WEBHOOK_ENDPOINT_LIMIT', `At most ${settings.maxEndpoints} webhook endpoints can be registered.`);
      }
      const createdAt = now();
      const secret = generateEndpointSecret();
      const endpoint = {
        endpointId: newEndpointId(),
        url,
        description,
        events,
        enabled: true,
        disabledReason: null,
        secret,
        previousSecret: null,
        previousSecretExpiresAt: null,
        createdAt,
        updatedAt: createdAt,
        secretRotatedAt: null,
        stats: { lastDeliveryAt: null, lastStatus: null, consecutiveFailures: 0 }
      };
      endpoints().set(endpoint.endpointId, endpoint);
      persistSoon();
      return { endpoint, secret };
    },

    updateEndpoint(endpointId, { description, events, enabled }) {
      const endpoint = endpoints().get(endpointId);
      if (!endpoint) return null;
      if (description !== undefined) endpoint.description = description;
      if (events !== undefined) endpoint.events = events;
      if (enabled !== undefined) {
        endpoint.enabled = enabled;
        if (enabled) {
          endpoint.disabledReason = null;
          endpoint.stats = { ...(endpoint.stats || {}), consecutiveFailures: 0 };
        } else {
          endpoint.disabledReason = 'manual';
        }
      }
      endpoint.updatedAt = now();
      kick();
      return endpoint;
    },

    deleteEndpoint(endpointId) {
      const endpoint = endpoints().get(endpointId);
      if (!endpoint) return false;
      endpoints().delete(endpointId);
      for (const delivery of deliveries()) {
        if (delivery.endpointId !== endpointId) continue;
        if (delivery.status === 'pending' || delivery.status === 'delivering') delivery.status = 'dropped';
        delivery.nextAttemptAt = null;
        delivery.body = null;
      }
      kick();
      return true;
    },

    rotateSecret(endpointId) {
      const endpoint = endpoints().get(endpointId);
      if (!endpoint) return null;
      const rotatedAt = now();
      endpoint.previousSecret = endpoint.secret;
      endpoint.previousSecretExpiresAt = rotatedAt + ROTATION_OVERLAP_MS;
      endpoint.secret = generateEndpointSecret();
      endpoint.secretRotatedAt = rotatedAt;
      endpoint.updatedAt = rotatedAt;
      persistSoon();
      return { endpoint, secret: endpoint.secret };
    },

    getEndpoint(endpointId) {
      return endpoints().get(endpointId) || null;
    },

    listEndpoints() {
      return [...endpoints().values()].sort((left, right) => left.createdAt - right.createdAt);
    },

    listDeliveries(endpointId, limit = ENDPOINT_DELIVERY_PAGE) {
      const bounded = Math.min(Math.max(Number(limit) || ENDPOINT_DELIVERY_PAGE, 1), ENDPOINT_DELIVERY_PAGE);
      return deliveries()
        .filter((delivery) => delivery.endpointId === endpointId)
        .sort((left, right) => right.createdAt - left.createdAt)
        .slice(0, bounded);
    },

    /** Counts only (for /api/system/status); never URLs or secrets. */
    summary() {
      const list = [...endpoints().values()];
      const since = now() - 24 * 60 * 60 * 1000;
      let lastDeliveryAt = null;
      for (const endpoint of list) {
        const at = endpoint.stats?.lastDeliveryAt;
        if (Number.isFinite(at) && (lastDeliveryAt === null || at > lastDeliveryAt)) lastDeliveryAt = at;
      }
      return {
        enabled: settings.enabled,
        endpoints: settings.enabled ? list.length : 0,
        enabledEndpoints: settings.enabled ? list.filter((endpoint) => endpoint.enabled).length : 0,
        pendingDeliveries: settings.enabled
          ? deliveries().filter((delivery) => delivery.status === 'pending' || delivery.status === 'delivering').length
          : 0,
        failedDeliveries24h: settings.enabled
          ? deliveries().filter((delivery) => delivery.status === 'failed' && delivery.createdAt >= since).length
          : 0,
        lastDeliveryAt: settings.enabled ? iso(lastDeliveryAt) : null,
        autoDisabledEndpoints: settings.enabled
          ? list.filter((endpoint) => !endpoint.enabled && endpoint.disabledReason === 'consecutive_failures').length
          : 0
      };
    }
  };
}

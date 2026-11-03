// Webhook endpoint/delivery records shared by the file and Postgres stores.
const finiteOrNull = (value) => (value === null || value === undefined || value === '' || !Number.isFinite(Number(value)) ? null : Number(value));

// The HMAC key must stay recoverable (same protection as connected_agents.api_key: file 0600).
export const serializeWebhookEndpoint = (endpoint) => ({
  endpointId: endpoint.endpointId,
  url: endpoint.url,
  description: endpoint.description || '',
  events: Array.isArray(endpoint.events) ? endpoint.events : [],
  enabled: Boolean(endpoint.enabled),
  disabledReason: endpoint.disabledReason || null,
  secret: endpoint.secret,
  previousSecret: endpoint.previousSecret || null,
  previousSecretExpiresAt: finiteOrNull(endpoint.previousSecretExpiresAt),
  createdAt: finiteOrNull(endpoint.createdAt),
  updatedAt: finiteOrNull(endpoint.updatedAt),
  secretRotatedAt: finiteOrNull(endpoint.secretRotatedAt),
  stats: endpoint.stats || {}
});

const WEBHOOK_BODY_STATUSES = new Set(['pending', 'delivering', 'failed']);

export const serializeWebhookDelivery = (delivery) => ({
  deliveryId: delivery.deliveryId,
  endpointId: delivery.endpointId,
  messageId: delivery.messageId,
  eventType: delivery.eventType,
  status: delivery.status,
  attemptCount: Number(delivery.attemptCount) || 0,
  attempts: Array.isArray(delivery.attempts) ? delivery.attempts : [],
  nextAttemptAt: finiteOrNull(delivery.nextAttemptAt),
  createdAt: Number(delivery.createdAt) || Date.now(),
  // The body is only kept while a retry is still possible.
  body: WEBHOOK_BODY_STATUSES.has(delivery.status) ? delivery.body ?? null : null,
  payloadBytes: Number(delivery.payloadBytes) || 0
});

export const restoreWebhookEndpoint = (endpoint) => {
  if (!endpoint?.endpointId || !endpoint?.url || !endpoint?.secret) return null;
  return {
    ...serializeWebhookEndpoint(endpoint),
    stats: {
      lastDeliveryAt: finiteOrNull(endpoint.stats?.lastDeliveryAt),
      lastStatus: endpoint.stats?.lastStatus || null,
      consecutiveFailures: Number(endpoint.stats?.consecutiveFailures) || 0
    }
  };
};

export const restoreWebhookDelivery = (delivery) => {
  if (!delivery?.deliveryId || !delivery?.endpointId || !delivery?.messageId) return null;
  return { ...serializeWebhookDelivery(delivery), manual: false };
};

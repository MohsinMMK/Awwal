import { requireOwnerAuth } from '../middleware/requireGatewayAuth.js';
import { requireTrustedOrigin } from '../middleware/requireTrustedOrigin.js';
import { recordAuditEvent as defaultRecordAuditEvent } from '../lib/sharedState.js';
import { sendJsonStatus, sendServiceUnavailable } from '../lib/httpErrors.js';
import { WEBHOOK_EVENT_TYPES, validateEventFilter } from '../lib/webhooks/eventTypes.js';
import { WebhookUrlError, validateWebhookUrl } from '../lib/webhooks/egress.js';
import { WebhookDispatcherError, publicDelivery, publicEndpoint } from '../lib/webhooks/dispatcher.js';

const MAX_DESCRIPTION_LENGTH = 200;

/**
 * Owner automation: Standard Webhooks endpoint administration (scope owner:manage).
 * Secrets are returned only by create and rotate-secret, never again.
 */
export function registerWebhookRoutes(app, {
  dispatcher,
  config,
  requireOwner = requireOwnerAuth,
  requireOrigin = requireTrustedOrigin,
  recordAuditEvent = defaultRecordAuditEvent
}) {
  const noStore = (_req, res, next) => {
    res.setHeader('Cache-Control', 'no-store');
    next();
  };
  const enabledGuard = (req, res, next) => {
    if (config.enabled) return next();
    return sendServiceUnavailable(res, {
      error: 'Webhooks are disabled on this gateway.',
      code: 'WEBHOOKS_DISABLED',
      retryAfterSeconds: 300,
      requestId: req.awwalRequestId
    });
  };
  const read = [noStore, requireOwner, enabledGuard];
  const write = [noStore, requireOrigin, requireOwner, enabledGuard];

  const fail = (req, res, status, code, error) => sendJsonStatus(res, status, {
    success: false,
    error,
    code,
    requestId: req.awwalRequestId
  });
  const notFound = (req, res) => fail(req, res, 404, 'WEBHOOK_ENDPOINT_NOT_FOUND', 'Webhook endpoint not found.');

  const parseDescription = (value) => {
    if (value === undefined) return { ok: true, value: undefined };
    if (typeof value !== 'string' || value.length > MAX_DESCRIPTION_LENGTH) return { ok: false };
    return { ok: true, value: value.trim() };
  };

  app.get('/api/webhooks/event-types', ...read, (_req, res) => {
    res.json({ eventTypes: WEBHOOK_EVENT_TYPES.map((entry) => ({ ...entry })) });
  });

  app.post('/api/webhooks/endpoints', ...write, (req, res) => {
    const body = req.body || {};
    let parsedUrl;
    try {
      parsedUrl = validateWebhookUrl(body.url, { allowHttp: config.allowHttp, allowPrivate: config.allowPrivateNetworks });
    } catch (error) {
      if (error instanceof WebhookUrlError) return fail(req, res, 400, 'WEBHOOK_URL_INVALID', error.message);
      throw error;
    }
    const events = validateEventFilter(body.events);
    if (!events) {
      return fail(req, res, 400, 'WEBHOOK_EVENTS_INVALID', 'events must list 1-16 known event types, or ["*"].');
    }
    const description = parseDescription(body.description ?? '');
    if (!description.ok) {
      return fail(req, res, 400, 'WEBHOOK_DESCRIPTION_INVALID', `description must be a string of at most ${MAX_DESCRIPTION_LENGTH} characters.`);
    }
    try {
      const { endpoint, secret } = dispatcher.createEndpoint({ url: parsedUrl.toString(), description: description.value, events });
      recordAuditEvent('webhook.endpoint.created', { endpointId: endpoint.endpointId, events: events.join(',') }, req);
      return res.status(201).json({ endpoint: publicEndpoint(endpoint), secret });
    } catch (error) {
      if (error instanceof WebhookDispatcherError) return fail(req, res, 409, error.code, error.message);
      throw error;
    }
  });

  app.get('/api/webhooks/endpoints', ...read, (_req, res) => {
    res.json({ endpoints: dispatcher.listEndpoints().map(publicEndpoint) });
  });

  app.get('/api/webhooks/endpoints/:endpointId', ...read, (req, res) => {
    const endpoint = dispatcher.getEndpoint(req.params.endpointId);
    if (!endpoint) return notFound(req, res);
    return res.json({ endpoint: publicEndpoint(endpoint) });
  });

  app.patch('/api/webhooks/endpoints/:endpointId', ...write, (req, res) => {
    const body = req.body || {};
    if (!dispatcher.getEndpoint(req.params.endpointId)) return notFound(req, res);
    if (body.url !== undefined) {
      return fail(req, res, 400, 'WEBHOOK_URL_IMMUTABLE', 'The endpoint URL cannot change. Delete the endpoint and create a new one.');
    }
    const changes = {};
    if (body.events !== undefined) {
      changes.events = validateEventFilter(body.events);
      if (!changes.events) return fail(req, res, 400, 'WEBHOOK_EVENTS_INVALID', 'events must list 1-16 known event types, or ["*"].');
    }
    const description = parseDescription(body.description);
    if (!description.ok) {
      return fail(req, res, 400, 'WEBHOOK_DESCRIPTION_INVALID', `description must be a string of at most ${MAX_DESCRIPTION_LENGTH} characters.`);
    }
    if (description.value !== undefined) changes.description = description.value;
    if (body.enabled !== undefined) {
      if (typeof body.enabled !== 'boolean') return fail(req, res, 400, 'WEBHOOK_ENABLED_INVALID', 'enabled must be a boolean.');
      changes.enabled = body.enabled;
    }
    const endpoint = dispatcher.updateEndpoint(req.params.endpointId, changes);
    recordAuditEvent('webhook.endpoint.updated', {
      endpointId: endpoint.endpointId,
      fields: Object.keys(changes).join(',')
    }, req);
    return res.json({ endpoint: publicEndpoint(endpoint) });
  });

  app.delete('/api/webhooks/endpoints/:endpointId', ...write, (req, res) => {
    if (!dispatcher.deleteEndpoint(req.params.endpointId)) return notFound(req, res);
    recordAuditEvent('webhook.endpoint.deleted', { endpointId: req.params.endpointId }, req);
    return res.json({ success: true });
  });

  app.post('/api/webhooks/endpoints/:endpointId/rotate-secret', ...write, (req, res) => {
    const rotated = dispatcher.rotateSecret(req.params.endpointId);
    if (!rotated) return notFound(req, res);
    recordAuditEvent('webhook.endpoint.rotated', { endpointId: req.params.endpointId }, req);
    return res.json({ endpoint: publicEndpoint(rotated.endpoint), secret: rotated.secret });
  });

  app.post('/api/webhooks/endpoints/:endpointId/test', ...write, (req, res) => {
    try {
      const queued = dispatcher.sendTest(req.params.endpointId);
      if (!queued) return notFound(req, res);
      return res.status(202).json(queued);
    } catch (error) {
      if (error instanceof WebhookDispatcherError) return fail(req, res, 409, error.code, error.message);
      throw error;
    }
  });

  app.get('/api/webhooks/endpoints/:endpointId/deliveries', ...read, (req, res) => {
    if (!dispatcher.getEndpoint(req.params.endpointId)) return notFound(req, res);
    const limit = Math.min(Math.max(Number.parseInt(String(req.query.limit ?? '50'), 10) || 50, 1), 50);
    return res.json({ deliveries: dispatcher.listDeliveries(req.params.endpointId, limit).map(publicDelivery) });
  });

  app.post('/api/webhooks/deliveries/:deliveryId/retry', ...write, (req, res) => {
    try {
      const queued = dispatcher.retryDelivery(req.params.deliveryId);
      if (!queued) return fail(req, res, 404, 'WEBHOOK_DELIVERY_NOT_FOUND', 'Webhook delivery not found.');
      return res.status(202).json(queued);
    } catch (error) {
      if (error instanceof WebhookDispatcherError) return fail(req, res, 409, error.code, error.message);
      throw error;
    }
  });
}

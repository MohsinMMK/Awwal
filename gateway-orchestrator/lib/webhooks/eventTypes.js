// Outbound webhook event catalog (Standard Webhooks: hierarchical dot-delimited types).
export const WEBHOOK_EVENT_TYPES = Object.freeze([
  { type: 'run.completed', description: 'A chat run finished successfully.' },
  { type: 'run.failed', description: 'A chat run failed.' },
  { type: 'run.cancelled', description: 'A chat run was cancelled.' },
  { type: 'approval.requested', description: 'An agent asked the owner to approve an action.' },
  { type: 'device.paired', description: 'A phone was paired with the gateway.' },
  { type: 'device.revoked', description: 'A paired phone was revoked.' },
  { type: 'agent.status_changed', description: 'A connected agent changed connection status.' },
  { type: 'webhook.test', description: 'Test event sent from the webhook admin API.' }
].map((entry) => Object.freeze(entry)));

export const WEBHOOK_EVENT_TYPE_NAMES = Object.freeze(WEBHOOK_EVENT_TYPES.map((entry) => entry.type));
const KNOWN = new Set(WEBHOOK_EVENT_TYPE_NAMES);

/** An array of known types or exactly `["*"]`, 1–16 entries. Returns the de-duplicated list or null. */
export function validateEventFilter(events) {
  if (!Array.isArray(events) || events.length < 1 || events.length > 16) return null;
  const values = events.map((item) => String(item ?? '').trim());
  if (values.includes('*')) return values.length === 1 ? ['*'] : null;
  if (values.some((value) => !KNOWN.has(value))) return null;
  return Array.from(new Set(values));
}

export const eventMatches = (filter, type) => (
  Array.isArray(filter) && (filter.includes('*') ? type !== 'webhook.test' : filter.includes(type))
);

const RUN_OUTCOME_EVENTS = Object.freeze({
  completed: 'run.completed',
  failed: 'run.failed',
  cancelled: 'run.cancelled'
});

/** Maps a `run.finished` summary to a thin webhook event (interrupted/abandoned emit nothing). */
export function runFinishedToWebhookEvent(summary) {
  const type = RUN_OUTCOME_EVENTS[summary?.outcome];
  if (!type) return null;
  return {
    type,
    data: {
      streamId: summary.streamId,
      runId: summary.runId || null,
      agentId: summary.agentId,
      sessionId: summary.sessionId,
      status: summary.outcome,
      startedAt: summary.startedAt,
      finishedAt: summary.finishedAt,
      durationMs: summary.durationMs,
      frameCount: summary.frameCount,
      ...(summary.errorCode ? { errorCode: summary.errorCode } : {})
    }
  };
}

const PAIRING_METHODS = new Set(['cloud', 'local_recovery', 'migration']);

/**
 * Explicit audit → webhook mapping (critic note 5). Any other audit type emits nothing.
 * `legacy_setup_code` pairings are reported as `local_recovery` (operator-issued local code).
 */
export function auditToWebhookEvent(audit) {
  const details = audit?.details || {};
  switch (audit?.type) {
    case 'device.paired': {
      const method = PAIRING_METHODS.has(details.method) ? details.method : 'local_recovery';
      return { type: 'device.paired', data: { deviceId: String(details.deviceId || ''), method } };
    }
    case 'device.migrated':
      return { type: 'device.paired', data: { deviceId: String(details.deviceId || ''), method: 'migration' } };
    case 'device.revoked':
      return { type: 'device.revoked', data: { deviceId: String(details.deviceId || '') } };
    case 'agent.connected':
      return {
        type: 'agent.status_changed',
        data: {
          agentId: String(details.agentId || ''),
          previousStatus: null,
          status: 'connected',
          source: details.source === 'setup' ? 'setup' : 'registry'
        }
      };
    case 'agent.deleted':
      return {
        type: 'agent.status_changed',
        data: { agentId: String(details.agentId || ''), previousStatus: null, status: 'removed', source: 'registry' }
      };
    case 'agent.claimed':
      return {
        type: 'agent.status_changed',
        data: { agentId: String(details.agentId || ''), previousStatus: null, status: 'connected', source: 'registry' }
      };
    default:
      return null;
  }
}

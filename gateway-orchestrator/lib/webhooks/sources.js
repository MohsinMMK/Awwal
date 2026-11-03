import { onGatewayEvent } from '../gatewayEvents.js';
import { auditToWebhookEvent, runFinishedToWebhookEvent } from './eventTypes.js';

/**
 * Subscribes the dispatcher to gateway events. Enqueueing is deferred with setImmediate
 * (Node docs: listeners run synchronously, so expensive work must not run in the producer).
 * Returns an unsubscribe function.
 */
export function connectWebhookSources(dispatcher, { on = onGatewayEvent, defer = (fn) => setImmediate(fn) } = {}) {
  const enqueue = (event) => {
    if (!event) return;
    defer(() => dispatcher.enqueue(event.type, event.data));
  };
  const unsubscribers = [
    on('run.finished', (summary) => enqueue(runFinishedToWebhookEvent(summary))),
    on('approval.requested', (data) => enqueue({
      type: 'approval.requested',
      data: {
        streamId: data.streamId,
        runId: data.runId || null,
        agentId: data.agentId,
        sessionId: data.sessionId,
        approvalId: data.approvalId,
        title: data.title
      }
    })),
    on('audit', (audit) => enqueue(auditToWebhookEvent(audit))),
    on('agent.status_changed', (data) => enqueue({
      type: 'agent.status_changed',
      data: {
        agentId: data.agentId,
        previousStatus: data.previousStatus ?? null,
        status: data.status,
        source: data.source || 'bridge'
      }
    }))
  ];
  return () => unsubscribers.forEach((unsubscribe) => unsubscribe());
}

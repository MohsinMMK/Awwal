import { emitGatewayEvent } from './gatewayEvents.js';

// Live connection state reported by mounted bridges (for example the Hermes RPC socket).
// It is kept in memory, separate from the persisted agent record, so a transient
// disconnect never rewrites the agent registry the phone reads from /api/agents.
const states = new Map();

export const getBridgeStatus = (agentId) => states.get(agentId) || null;

/**
 * Records a bridge status and emits `agent.status_changed` (source "bridge") only on a
 * transition. Returns true when the status changed.
 */
export function setBridgeStatus(agentId, status) {
  const previousStatus = states.get(agentId) || null;
  if (previousStatus === status) return false;
  states.set(agentId, status);
  emitGatewayEvent('agent.status_changed', { agentId, previousStatus, status, source: 'bridge' });
  return true;
}

export const resetBridgeStatuses = () => states.clear();

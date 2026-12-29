import crypto from 'node:crypto';
import { config } from '../config.js';
import { normalizeRemoteAddress } from '../middleware/requireOperatorPageAccess.js';
import { createPairingTokenStore } from '../store/index.js';
import { sanitizeCapabilities, redactAuditDetails } from './helpers.js';
import { emitGatewayEvent } from './gatewayEvents.js';

// A database to store mock chat history, tokens, and status
export const db = {
  agents: new Map(),
  sessions: new Map(),
  pairingTokens: new Map(),
  auditEvents: [],
  setupCodes: new Map(),
  devices: new Map(),
  usedGrants: new Map(),
  localSetupCodes: new Map(),
  hermesSessionBindings: new Map(),
  webhookEndpoints: new Map(),
  webhookDeliveries: [],
  gatewayIdentity: {
    gatewayId: config.gatewayId,
    ownerAccountId: config.ownerAccountId,
    enrolledAt: null
  }
};

export let pairingStore = null;
let persistQueue = Promise.resolve();

const persistentState = () => ({
  pairingTokens: db.pairingTokens,
  agents: db.agents,
  auditEvents: db.auditEvents,
  setupCodes: config.persistSetupCodes ? db.setupCodes : null,
  devices: db.devices,
  usedGrants: db.usedGrants,
  localSetupCodes: db.localSetupCodes,
  hermesSessionBindings: db.hermesSessionBindings,
  webhookEndpoints: db.webhookEndpoints,
  webhookDeliveries: db.webhookDeliveries,
  gatewayIdentity: db.gatewayIdentity
});

export const persistAuthState = () => {
  if (!pairingStore) return Promise.resolve();
  // A failed write must reject its caller without disabling all later writes.
  const persist = () => pairingStore.persist(persistentState());
  persistQueue = persistQueue.then(persist, persist);
  return persistQueue;
};

let saveQueued = false;

/** Background save. Calls made before a queued write starts share it: the write reads live state. */
export const savePersistentStore = () => {
  if (!pairingStore || saveQueued) return;
  saveQueued = true;
  const persist = () => {
    saveQueued = false;
    return pairingStore.persist(persistentState());
  };
  persistQueue = persistQueue.then(persist, persist);
  persistQueue.catch((error) => {
    console.error(`[store] Persist failed: ${error.message}`);
  });
};

export const loadPersistentStore = async () => {
  pairingStore = await createPairingTokenStore();
  await pairingStore.load({
    pairingTokens: db.pairingTokens,
    agents: db.agents,
    auditEvents: db.auditEvents,
    setupCodes: config.persistSetupCodes ? db.setupCodes : null,
    devices: db.devices,
    usedGrants: db.usedGrants,
    localSetupCodes: db.localSetupCodes,
    hermesSessionBindings: db.hermesSessionBindings,
    webhookEndpoints: db.webhookEndpoints,
    webhookDeliveries: db.webhookDeliveries,
    gatewayIdentity: db.gatewayIdentity
  }, { sanitizeCapabilities });
  console.log(`[store] Loaded pairing tokens and agents via ${pairingStore.kind}`);
};

export const recordAuditEvent = (type, details = {}, req = null) => {
  const event = {
    id: crypto.randomUUID(),
    type,
    timestamp: new Date().toISOString(),
    actor: req ? normalizeRemoteAddress(req.ip || req.socket?.remoteAddress) : 'gateway',
    details: redactAuditDetails(details)
  };
  db.auditEvents.unshift(event);
  db.auditEvents = db.auditEvents.slice(0, 250);
  savePersistentStore();
  // Webhooks (F2) map selected audit types to outbound events; details are already redacted.
  emitGatewayEvent('audit', { type: event.type, details: event.details });
  return event;
};

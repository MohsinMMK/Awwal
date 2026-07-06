import crypto from 'node:crypto';
import { config } from '../config.js';
import { normalizeRemoteAddress } from '../middleware/requireOperatorPageAccess.js';
import { createPairingTokenStore } from '../store/index.js';
import { sanitizeCapabilities, redactAuditDetails } from './helpers.js';

// A database to store mock chat history, tokens, and status
export const db = {
  agents: new Map(),
  sessions: new Map(),
  pairingTokens: new Map(),
  auditEvents: [],
  setupCodes: new Map()
};

export let pairingStore = null;

export const savePersistentStore = () => {
  if (!pairingStore) return;
  pairingStore.persist({
    pairingTokens: db.pairingTokens,
    agents: db.agents,
    auditEvents: db.auditEvents,
    setupCodes: config.persistSetupCodes ? db.setupCodes : null
  }).catch((error) => {
    console.error(`[store] Persist failed: ${error.message}`);
  });
};

export const loadPersistentStore = async () => {
  pairingStore = await createPairingTokenStore();
  await pairingStore.load({
    pairingTokens: db.pairingTokens,
    agents: db.agents,
    auditEvents: db.auditEvents,
    setupCodes: config.persistSetupCodes ? db.setupCodes : null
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
  return event;
};

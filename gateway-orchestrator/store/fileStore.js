import { accessSync, constants, mkdirSync, readFileSync } from 'node:fs';
import { chmod, mkdir, open, rename } from 'node:fs/promises';
import { dirname } from 'node:path';
import {
  restoreWebhookDelivery,
  restoreWebhookEndpoint,
  serializeWebhookDelivery,
  serializeWebhookEndpoint
} from './webhookRecords.js';

const serializePairingToken = (token) => ({
  tokenId: token.tokenId,
  label: token.label,
  secretHash: token.secretHash,
  agentType: token.agentType,
  capabilities: token.capabilities || [],
  createdAt: token.createdAt,
  claimedAt: token.claimedAt || null,
  revokedAt: token.revokedAt || null
});

const serializeAuditEvent = (event) => ({
  id: event.id,
  type: event.type,
  timestamp: event.timestamp,
  actor: event.actor || 'gateway',
  details: event.details || {}
});

const serializeSetupCode = (codeHash, entry) => ({
  codeHash,
  gatewayUrl: entry.gatewayUrl,
  label: entry.label,
  agentId: entry.agentId,
  expiresAt: entry.expiresAt
});

const serializeConnectedAgent = (agent) => ({
  agentId: agent.agentId,
  name: agent.name,
  avatarUrl: agent.avatarUrl || '',
  description: agent.description || '',
  endpoint: agent.endpoint,
  apiKey: agent.apiKey,
  type: agent.type || 'hermes',
  status: agent.status || 'connected',
  capabilities: agent.capabilities || [],
  commands: agent.commands || [],
  streamUrl: agent.streamUrl,
  actionUrl: agent.actionUrl,
  commandUrl: agent.commandUrl,
  validatedAt: agent.validatedAt
});

const serializeDevice = (device) => ({
  deviceId: device.deviceId,
  label: device.label,
  accountId: device.accountId || '',
  secretHash: device.secretHash,
  scopes: device.scopes || [],
  createdAt: device.createdAt,
  lastSeenAt: device.lastSeenAt || null,
  revokedAt: device.revokedAt || null
});

const serializeLocalSetupCode = (entry) => ({
  codeHash: entry.codeHash,
  gatewayUrl: entry.gatewayUrl,
  label: entry.label,
  expiresAt: entry.expiresAt
});

const serializeHermesSessionBinding = (binding) => ({
  aliasId: binding.aliasId,
  storedSessionId: binding.storedSessionId,
  liveSessionId: binding.liveSessionId || '',
  title: binding.title || '',
  source: binding.source || 'awwal',
  connectionState: binding.connectionState || 'disconnected',
  parentSessionId: binding.parentSessionId || '',
  createdAt: Number(binding.createdAt) || Date.now(),
  updatedAt: Number(binding.updatedAt) || Date.now()
});

export function createFileStore(filePath) {
  mkdirSync(dirname(filePath), { recursive: true });
  return {
    kind: 'file',
    async healthCheck() {
      accessSync(dirname(filePath), constants.W_OK | constants.X_OK);
      return true;
    },
    async load({
      pairingTokens,
      agents,
      auditEvents,
      setupCodes,
      devices,
      usedGrants,
      localSetupCodes,
      hermesSessionBindings,
      webhookEndpoints,
      webhookDeliveries,
      gatewayIdentity
    }, { sanitizeCapabilities }) {
      try {
        const store = JSON.parse(readFileSync(filePath, 'utf8'));
        if (Array.isArray(store.pairingTokens)) {
          store.pairingTokens.forEach((token) => {
            if (!token?.tokenId || !token?.secretHash || token.revokedAt) return;
            pairingTokens.set(token.tokenId, {
              tokenId: token.tokenId,
              label: String(token.label || token.tokenId),
              secret: '',
              secretHash: token.secretHash,
              agentType: String(token.agentType || 'hermes'),
              capabilities: sanitizeCapabilities(token.capabilities),
              createdAt: Number(token.createdAt) || Date.now(),
              claimedAt: token.claimedAt || null,
              revokedAt: null
            });
          });
        }
        if (Array.isArray(store.auditEvents) && auditEvents) {
          auditEvents.splice(0, auditEvents.length, ...store.auditEvents
            .filter((event) => event?.id && event?.type && event?.timestamp)
            .slice(0, 250)
            .map(serializeAuditEvent));
        }
        if (Array.isArray(store.setupCodes) && setupCodes) {
          const now = Date.now();
          store.setupCodes.forEach((entry) => {
            const codeHash = String(entry?.codeHash || entry?.code || '');
            if (!/^[a-f0-9]{64}$/.test(codeHash) || !entry?.gatewayUrl || !entry?.expiresAt) return;
            if (now > entry.expiresAt) return;
            setupCodes.set(codeHash, {
              codeHash,
              gatewayUrl: entry.gatewayUrl,
              label: String(entry.label || 'Awwal setup device'),
              agentId: entry.agentId || 'hermes',
              expiresAt: Number(entry.expiresAt)
            });
          });
        }
        if (Array.isArray(store.connectedAgents) && agents) {
          store.connectedAgents.forEach((agent) => {
            if (!agent?.agentId || !agent?.endpoint || !agent?.apiKey) return;
            agents.set(agent.agentId, {
              agentId: agent.agentId,
              name: String(agent.name || agent.agentId),
              avatarUrl: agent.avatarUrl || '',
              description: agent.description || '',
              endpoint: agent.endpoint,
              apiKey: agent.apiKey,
              type: agent.type || 'hermes',
              status: agent.status || 'connected',
              capabilities: sanitizeCapabilities(agent.capabilities),
              commands: Array.isArray(agent.commands) ? agent.commands : [],
              streamUrl: agent.streamUrl,
              actionUrl: agent.actionUrl,
              commandUrl: agent.commandUrl,
              validatedAt: agent.validatedAt || new Date().toISOString()
            });
          });
        }
        if (Array.isArray(store.devices) && devices) {
          store.devices.forEach((device) => {
            if (!device?.deviceId || !device?.secretHash || device.revokedAt) return;
            devices.set(device.deviceId, {
              deviceId: device.deviceId,
              label: String(device.label || 'Awwal device'),
              accountId: String(device.accountId || ''),
              secretHash: device.secretHash,
              scopes: Array.isArray(device.scopes) ? device.scopes.map(String) : ['gateway:access'],
              createdAt: Number(device.createdAt) || Date.now(),
              lastSeenAt: device.lastSeenAt ? Number(device.lastSeenAt) : null,
              revokedAt: null
            });
          });
        }
        if (Array.isArray(store.usedGrants) && usedGrants) {
          const now = Date.now();
          store.usedGrants.forEach((entry) => {
            if (entry?.jti && Number(entry.expiresAt) > now) {
              usedGrants.set(String(entry.jti), Number(entry.expiresAt));
            }
          });
        }
        if (Array.isArray(store.localSetupCodes) && localSetupCodes) {
          const now = Date.now();
          store.localSetupCodes.forEach((entry) => {
            if (!entry?.codeHash || Number(entry.expiresAt) <= now) return;
            localSetupCodes.set(entry.codeHash, {
              codeHash: entry.codeHash,
              gatewayUrl: String(entry.gatewayUrl || ''),
              label: String(entry.label || 'Recovered Awwal device'),
              expiresAt: Number(entry.expiresAt)
            });
          });
        }
        if (Array.isArray(store.hermesSessionBindings) && hermesSessionBindings) {
          hermesSessionBindings.clear();
          store.hermesSessionBindings.forEach((binding) => {
            const aliasId = String(binding?.aliasId || '').trim();
            const storedSessionId = String(binding?.storedSessionId || '').trim();
            if (!aliasId || !storedSessionId) return;
            hermesSessionBindings.set(aliasId, {
              aliasId,
              storedSessionId,
              liveSessionId: String(binding.liveSessionId || ''),
              title: String(binding.title || ''),
              source: String(binding.source || 'awwal'),
              connectionState: String(binding.connectionState || 'disconnected'),
              parentSessionId: String(binding.parentSessionId || ''),
              createdAt: Number(binding.createdAt) || Date.now(),
              updatedAt: Number(binding.updatedAt) || Date.now()
            });
          });
        }
        // Version 7 adds webhooks; a v6 file simply has no arrays and loads as empty.
        if (Array.isArray(store.webhookEndpoints) && webhookEndpoints) {
          webhookEndpoints.clear();
          store.webhookEndpoints.map(restoreWebhookEndpoint).filter(Boolean)
            .forEach((endpoint) => webhookEndpoints.set(endpoint.endpointId, endpoint));
        }
        if (Array.isArray(store.webhookDeliveries) && webhookDeliveries) {
          webhookDeliveries.splice(0, webhookDeliveries.length, ...store.webhookDeliveries
            .map(restoreWebhookDelivery)
            .filter(Boolean)
            .slice(-500));
        }
        if (store.gatewayIdentity && gatewayIdentity) {
          gatewayIdentity.gatewayId ||= String(store.gatewayIdentity.gatewayId || '');
          gatewayIdentity.ownerAccountId ||= String(store.gatewayIdentity.ownerAccountId || '');
          gatewayIdentity.enrolledAt ||= store.gatewayIdentity.enrolledAt || null;
        }
      } catch (error) {
        if (error.code === 'ENOENT') return;
        // Starting empty would let the next save replace every device, agent and token.
        throw new Error(`Refusing to start: the gateway store ${filePath} is unreadable (${error.message}).`, { cause: error });
      }
    },
    async persist({
      pairingTokens,
      agents,
      auditEvents,
      setupCodes,
      devices,
      usedGrants,
      localSetupCodes,
      hermesSessionBindings,
      webhookEndpoints,
      webhookDeliveries,
      gatewayIdentity
    }) {
      const now = Date.now();
      const activeSetupCodes = setupCodes
        ? Array.from(setupCodes.entries())
          .filter(([, entry]) => entry && now <= entry.expiresAt)
          .map(([code, entry]) => serializeSetupCode(code, entry))
        : [];
      const store = {
        version: 7,
        pairingTokens: Array.from(pairingTokens.values()).map(serializePairingToken),
        connectedAgents: agents ? Array.from(agents.values()).map(serializeConnectedAgent) : [],
        auditEvents: Array.isArray(auditEvents) ? auditEvents.slice(0, 250).map(serializeAuditEvent) : [],
        setupCodes: activeSetupCodes,
        devices: devices ? Array.from(devices.values()).filter((device) => !device.revokedAt).map(serializeDevice) : [],
        usedGrants: usedGrants
          ? Array.from(usedGrants.entries())
            .filter(([, expiresAt]) => Number(expiresAt) > now)
            .map(([jti, expiresAt]) => ({ jti, expiresAt }))
          : [],
        localSetupCodes: localSetupCodes
          ? Array.from(localSetupCodes.values())
            .filter((entry) => Number(entry.expiresAt) > now)
            .map(serializeLocalSetupCode)
          : [],
        hermesSessionBindings: hermesSessionBindings
          ? Array.from(hermesSessionBindings.values()).map(serializeHermesSessionBinding)
          : [],
        webhookEndpoints: webhookEndpoints ? Array.from(webhookEndpoints.values()).map(serializeWebhookEndpoint) : [],
        webhookDeliveries: Array.isArray(webhookDeliveries) ? webhookDeliveries.slice(-500).map(serializeWebhookDelivery) : [],
        gatewayIdentity: gatewayIdentity || null
      };
      // The snapshot above is complete before the first await; writes are serialized by the caller.
      await mkdir(dirname(filePath), { recursive: true });
      const tempPath = `${filePath}.${process.pid}.tmp`;
      const handle = await open(tempPath, 'w', 0o600);
      try {
        await handle.writeFile(`${JSON.stringify(store)}\n`, 'utf8');
        await handle.sync();
      } finally {
        await handle.close();
      }
      await rename(tempPath, filePath);
      await chmod(filePath, 0o600);
    }
  };
}

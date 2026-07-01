import { chmodSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

const serializePairingToken = (token) => ({
  tokenId: token.tokenId,
  label: token.label,
  secret: token.secret,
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

const serializeSetupCode = (code, entry) => ({
  code,
  gatewayUrl: entry.gatewayUrl,
  gatewayApiKey: entry.gatewayApiKey,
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

export function createFileStore(filePath) {
  return {
    kind: 'file',
    async load({ pairingTokens, agents, auditEvents, setupCodes }, { sanitizeCapabilities }) {
      try {
        const store = JSON.parse(readFileSync(filePath, 'utf8'));
        if (Array.isArray(store.pairingTokens)) {
          store.pairingTokens.forEach((token) => {
            if (!token?.tokenId || !token?.secretHash || token.revokedAt) return;
            pairingTokens.set(token.tokenId, {
              tokenId: token.tokenId,
              label: String(token.label || token.tokenId),
              secret: token.secret || '',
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
            if (!entry?.code || !entry?.gatewayUrl || !entry?.gatewayApiKey || !entry?.expiresAt) return;
            if (now > entry.expiresAt) return;
            setupCodes.set(entry.code, {
              gatewayUrl: entry.gatewayUrl,
              gatewayApiKey: entry.gatewayApiKey,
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
      } catch (error) {
        if (error.code !== 'ENOENT') {
          console.warn(`[store:file] Unable to load ${filePath}: ${error.message}`);
        }
      }
    },
    async persist({ pairingTokens, agents, auditEvents, setupCodes }) {
      const now = Date.now();
      const activeSetupCodes = setupCodes
        ? Array.from(setupCodes.entries())
          .filter(([, entry]) => entry && now <= entry.expiresAt)
          .map(([code, entry]) => serializeSetupCode(code, entry))
        : [];
      const store = {
        version: 4,
        pairingTokens: Array.from(pairingTokens.values()).map(serializePairingToken),
        connectedAgents: agents ? Array.from(agents.values()).map(serializeConnectedAgent) : [],
        auditEvents: Array.isArray(auditEvents) ? auditEvents.slice(0, 250).map(serializeAuditEvent) : [],
        setupCodes: activeSetupCodes
      };
      mkdirSync(dirname(filePath), { recursive: true });
      writeFileSync(filePath, `${JSON.stringify(store, null, 2)}\n`, {
        encoding: 'utf8',
        mode: 0o600
      });
      chmodSync(filePath, 0o600);
    }
  };
}
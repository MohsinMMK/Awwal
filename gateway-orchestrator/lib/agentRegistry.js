import crypto from 'node:crypto';
import { config } from '../config.js';
import { db, savePersistentStore } from './sharedState.js';
import {
  sanitizeAgent,
  sanitizeCapabilities,
  sanitizeAgentCommands,
  sanitizeCommandName,
  sanitizeRuntimeCapabilities,
  runtimeCapabilitiesForAgent,
  defaultCommandsForAgent,
  commandsForAgent,
  normalizeBaseUrl,
  normalizeAgentUrl,
  buildAbsoluteAgentUrl,
  fetchWithTimeout
} from './helpers.js';
import { proxyNormalizedAwwalSse, redactSecretKeys } from './awwalFrameNormalizer.js';
import { parseRetryAfter } from './httpErrors.js';

export const upsertAgent = (agent) => {
  db.agents.set(agent.agentId, agent);
  savePersistentStore();
  return sanitizeAgent(agent);
};

export const upsertSession = (session) => {
  const key = `${session.agentId}::${session.sessionId}`;
  db.sessions.set(key, session);
  return session;
};

export const getSession = (agentId, sessionId) => db.sessions.get(`${agentId}::${sessionId}`);

export const touchSession = ({ agentId, sessionId, title, summary, status = 'active' }) => {
  const existing = getSession(agentId, sessionId);
  const now = Date.now();
  return upsertSession({
    agentId,
    sessionId,
    title: title || existing?.title || agentId,
    summary: summary ?? existing?.summary ?? '',
    status: status || existing?.status || 'active',
    createdAt: existing?.createdAt || now,
    lastActivityAt: now
  });
};

export const upsertDefaultSession = (agent) => {
  const validatedAt = typeof agent.validatedAt === 'number'
    ? agent.validatedAt
    : Date.parse(agent.validatedAt) || Date.now();
  return upsertSession({
    agentId: agent.agentId,
    sessionId: 'default',
    title: agent.name,
    summary: agent.description,
    status: 'active',
    createdAt: validatedAt,
    lastActivityAt: validatedAt
  });
};

export const seedDevAgents = () => {
  if (!config.enableDevSeed) return;
  if (db.agents.size > 0) return;
  const base = `http://localhost:${config.port}/api/mock-agents`;
  [
    {
      agentId: 'hermes',
      name: 'Hermes',
      description: 'Connected self-learning agent',
      endpoint: `${base}/hermes`,
      apiKey: 'dev-hermes-key',
      type: 'hermes',
      capabilities: ['chat', 'thoughts', 'tools', 'commands'],
      runtimeCapabilities: runtimeCapabilitiesForAgent({ type: 'hermes', capabilities: ['chat', 'thoughts', 'tools', 'commands'] }),
      commands: defaultCommandsForAgent({ name: 'Hermes', type: 'hermes' })
    },
    {
      agentId: 'openclaw',
      name: 'OpenClaw',
      description: 'Connected systems and operations agent',
      endpoint: `${base}/openclaw`,
      apiKey: 'dev-openclaw-key',
      type: 'openclaw',
      capabilities: ['chat', 'thoughts', 'systems'],
      runtimeCapabilities: runtimeCapabilitiesForAgent({ type: 'openclaw', capabilities: ['chat', 'thoughts', 'systems'] }),
      commands: defaultCommandsForAgent({ name: 'OpenClaw', type: 'openclaw' })
    },
    {
      agentId: 'aether',
      name: 'Aether',
      description: 'Connected budget and analytics agent',
      endpoint: `${base}/aether`,
      apiKey: 'dev-aether-key',
      type: 'aether',
      capabilities: ['chat', 'thoughts', 'analytics', 'genui'],
      runtimeCapabilities: runtimeCapabilitiesForAgent({ type: 'aether', capabilities: ['chat', 'thoughts', 'analytics', 'genui'] }),
      commands: defaultCommandsForAgent({ name: 'Aether', type: 'aether' })
    }
  ].forEach((agent) => {
    const stored = upsertAgent({
      ...agent,
      avatarUrl: '',
      streamUrl: `${agent.endpoint}/stream`,
      actionUrl: `${agent.endpoint}/action`,
      commandUrl: `${agent.endpoint}/commands/execute`,
      status: 'connected',
      validatedAt: new Date().toISOString()
    });
    upsertDefaultSession(stored);
  });
};

export const seedBridgeAgents = () => {
  if (!config.enableBridgeSeed) return;
  const gatewayBase = config.publicGatewayBaseUrl || `http://localhost:${config.port}`;

  const bridgeAgents = [
    {
      enabled: config.hermesBridge.enabled,
      bridgeKey: config.hermesBridge.bridgeKey,
      basePath: config.hermesBridge.publicBasePath,
      agentId: 'hermes',
      name: 'Hermes',
      type: 'hermes',
      description: 'Self-learning Hermes agent via Awwal bridge',
      capabilities: ['chat', 'thoughts', 'tools', 'commands']
    },
    {
      enabled: config.openclawBridge.enabled,
      bridgeKey: config.openclawBridge.bridgeKey,
      basePath: config.openclawBridge.publicBasePath,
      agentId: 'openclaw',
      name: 'OpenClaw',
      type: 'openclaw',
      description: 'OpenClaw VPS agent via Awwal bridge',
      capabilities: ['chat', 'thoughts', 'systems', 'tools']
    }
  ];

  for (const bridge of bridgeAgents) {
    if (!bridge.enabled || !bridge.bridgeKey || db.agents.has(bridge.agentId)) continue;
    const endpoint = `${gatewayBase}${bridge.basePath}`;
    const stored = upsertAgent({
      agentId: bridge.agentId,
      name: bridge.name,
      description: bridge.description,
      endpoint,
      apiKey: bridge.bridgeKey,
      type: bridge.type,
      capabilities: bridge.capabilities,
      runtimeCapabilities: runtimeCapabilitiesForAgent(bridge),
      commands: defaultCommandsForAgent({ name: bridge.name, type: bridge.type }),
      avatarUrl: '',
      streamUrl: `${endpoint}/stream`,
      actionUrl: `${endpoint}/action`,
      commandUrl: `${endpoint}/commands/execute`,
      status: 'connected',
      validatedAt: new Date().toISOString()
    });
    upsertDefaultSession(stored);
  }
};

export const validateAgentManifest = async ({ endpoint, apiKey, displayName }) => {
  const normalizedEndpoint = normalizeBaseUrl(endpoint);
  if (!normalizedEndpoint) throw new Error('Agent endpoint is required.');
  const baseUrl = normalizeAgentUrl(normalizedEndpoint);
  if (!apiKey || !String(apiKey).trim()) throw new Error('Agent API key is required.');

  const manifestUrl = `${baseUrl}/manifest`;
  const response = await fetchWithTimeout(manifestUrl, {
    headers: {
      Authorization: `Bearer ${apiKey}`,
      Accept: 'application/json'
    }
  });
  if (!response.ok) {
    throw new Error(`Agent manifest rejected connection with HTTP ${response.status}.`);
  }

  const manifest = await response.json();
  const agentId = String(manifest.agentId || displayName || manifest.name || `agent_${Date.now()}`)
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_ -]/g, '')
    .replace(/\s+/g, '_');
  if (!agentId) throw new Error('Agent manifest did not provide a usable agent id.');

  return {
    agentId,
    name: displayName || manifest.name || agentId,
    avatarUrl: manifest.avatarUrl || '',
    description: manifest.description || 'Connected external agent',
    endpoint: baseUrl,
    apiKey,
    type: manifest.type || 'hermes',
    status: 'connected',
    capabilities: sanitizeCapabilities(manifest.capabilities),
    runtimeCapabilities: sanitizeRuntimeCapabilities(manifest.runtimeCapabilities || runtimeCapabilitiesForAgent({ type: manifest.type || 'hermes', capabilities: sanitizeCapabilities(manifest.capabilities) })),
    commands: sanitizeAgentCommands(manifest.commands),
    streamUrl: buildAbsoluteAgentUrl(baseUrl, manifest.streamUrl || '/stream'),
    actionUrl: buildAbsoluteAgentUrl(baseUrl, manifest.actionUrl || '/action'),
    commandUrl: buildAbsoluteAgentUrl(baseUrl, manifest.commandUrl || '/commands/execute'),
    validatedAt: new Date().toISOString()
  };
};

/**
 * Streams the agent's normalized frames into `onFrame`. The upstream fetch follows `signal`
 * (owned by the stream run), not the phone connection, so a phone disconnect no longer
 * aborts the agent run; the stream run decides when to give up (detach grace).
 */
export const proxyAgentStream = async ({ agent, prompt, sessionId, onFrame, signal }) => {
  if (typeof onFrame !== 'function') throw new TypeError('proxyAgentStream requires onFrame.');
  const target = new URL(agent.streamUrl);
  target.searchParams.set('prompt', prompt);
  target.searchParams.set('agentId', agent.agentId);
  target.searchParams.set('sessionId', sessionId || 'default');

  const response = await fetchWithTimeout(target, {
    ...(signal ? { signal } : {}),
    headers: {
      Authorization: `Bearer ${agent.apiKey}`,
      Accept: 'text/event-stream'
    }
  });
  if (!response.ok || !response.body) {
    throw new Error(`Agent stream failed with HTTP ${response.status}.`);
  }

  await proxyNormalizedAwwalSse({
    responseBody: response.body,
    onFrame,
    signal,
    connector: agent.agentId || 'agent_stream'
  });
};

export const fetchAgentRunStatus = async ({ agent, runId }) => {
  const target = buildAbsoluteAgentUrl(agent.endpoint, `./runs/${encodeURIComponent(runId)}`);
  const response = await fetchWithTimeout(target, {
    headers: {
      Authorization: `Bearer ${agent.apiKey}`,
      Accept: 'application/json'
    }
  });
  let payload = {};
  try {
    payload = await response.json();
  } catch (_) {
    payload = {};
  }
  return {
    status: response.status,
    body: redactSecretKeys(payload),
    retryAfterSeconds: parseRetryAfter(response.headers?.get?.('retry-after'))
  };
};

export const createPairingToken = ({ label, agentType, capabilities = [] }) => {
  const tokenId = crypto.randomUUID();
  const secret = `um_${crypto.randomBytes(18).toString('base64url')}`;
  const now = Date.now();
  const token = {
    tokenId,
    label,
    secret,
    secretHash: crypto.createHash('sha256').update(secret).digest('hex'),
    agentType,
    capabilities: sanitizeCapabilities(capabilities),
    createdAt: now,
    claimedAt: null,
    revokedAt: null
  };
  db.pairingTokens.set(tokenId, token);
  savePersistentStore();
  return token;
};

export const publicPairingToken = (token, { includeSecret = false } = {}) => ({
  tokenId: token.tokenId,
  label: token.label,
  ...(includeSecret ? { secret: token.secret } : {}),
  agentType: token.agentType,
  capabilities: token.capabilities,
  createdAt: token.createdAt,
  claimedAt: token.claimedAt,
  revokedAt: token.revokedAt
});

export const commandPromptForAgent = ({ agent, command, rawText }) => {
  const normalized = sanitizeCommandName(command);
  const tail = String(rawText || '').replace(/^\/[a-z0-9_]+/i, '').trim();
  if (normalized === 'help') {
    return `Show help for ${agent.name}. Available commands: ${commandsForAgent(agent)
      .map((item) => `/${item.name} - ${item.description}`)
      .join('; ')}`;
  }
  if (normalized === 'start') return `Start a fresh ${agent.name} chat and introduce available capabilities.`;
  if (normalized === 'settings') return `Show settings and connection options for ${agent.name}.`;
  return `${normalized} ${tail}`.trim();
};

export const executeLocalCommand = ({ agent, command, rawText }) => {
  const normalized = sanitizeCommandName(command);
  const available = commandsForAgent(agent);
  const commandDef = available.find((item) => item.name === normalized);
  if (!commandDef) {
    return {
      status: 404,
      body: { success: false, error: `Unknown command "/${normalized}".` }
    };
  }
  if (normalized === 'help') {
    return {
      status: 200,
      body: {
        success: true,
        text: `${agent.name} commands:\n${available.map((item) => `/${item.name} - ${item.description}`).join('\n')}`
      }
    };
  }
  return {
    status: 200,
    body: {
      success: true,
      text: `${agent.name} accepted /${normalized}.`,
      prompt: commandPromptForAgent({ agent, command: normalized, rawText })
    }
  };
};

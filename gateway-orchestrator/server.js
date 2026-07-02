import express from 'express';
import cors from 'cors';
import helmet from 'helmet';
import crypto from 'node:crypto';
import https from 'node:https';
import { config } from './config.js';
import { loadTlsOptions } from './lib/tls.js';
import { requireGatewayAuth } from './middleware/requireGatewayAuth.js';
import { authRateLimiter, chatStreamRateLimiter, setupCodeRateLimiter } from './middleware/rateLimit.js';
import { isLocalRequest, normalizeRemoteAddress, requireOperatorPageAccess } from './middleware/requireOperatorPageAccess.js';
import { createPairingTokenStore } from './store/index.js';
import { mountAgentBridges } from './adapters/index.js';
import { sendSSE, isGreetingPrompt, sseHeaders, fetchWithTimeout as contractFetchWithTimeout } from './adapters/awwalAgentContract.js';
import { registerMobileSetupRoutes } from './setup/mobileSetupRoutes.js';
import { renderAdminConsole } from './setup/renderAdminConsole.js';

const app = express();
app.disable('x-powered-by');
const PORT = config.port;
const REQUEST_TIMEOUT_MS = config.requestTimeoutMs;
const DEFAULT_ALLOWED_ORIGINS = [
  `http://localhost:${PORT}`,
  `http://127.0.0.1:${PORT}`
];
const allowedBrowserOrigins = new Set(
  config.allowedOrigins.length > 0 ? config.allowedOrigins : DEFAULT_ALLOWED_ORIGINS
);

if (config.trustProxy) {
  app.set('trust proxy', 1);
}

const isTrustedOrigin = (origin) => !origin || allowedBrowserOrigins.has(origin);

app.use(helmet({
  contentSecurityPolicy: false,
  crossOriginEmbedderPolicy: false
}));
app.use(cors({
  origin(origin, callback) {
    callback(null, isTrustedOrigin(origin));
  }
}));
app.use(express.json({ limit: '1mb' }));
app.use('/api/', authRateLimiter);

// Log requests (never print bearer tokens)
app.use((req, res, next) => {
  const authPresent = Boolean(req.get('authorization'));
  console.log(
    `[${new Date().toISOString()}] ${req.method} ${req.url}${authPresent ? ' auth=present' : ''}`
  );
  next();
});

// A database to store mock chat history, tokens, and status
const db = {
  agents: new Map(),
  sessions: new Map(),
  pairingTokens: new Map(),
  auditEvents: [],
  setupCodes: new Map()
};

let pairingStore = null;

const savePersistentStore = () => {
  if (!pairingStore) return;
  pairingStore.persist({
    pairingTokens: db.pairingTokens,
    agents: db.agents,
    auditEvents: db.auditEvents,
    setupCodes: db.setupCodes
  }).catch((error) => {
    console.error(`[store] Persist failed: ${error.message}`);
  });
};

const loadPersistentStore = async () => {
  pairingStore = await createPairingTokenStore();
  await pairingStore.load({
    pairingTokens: db.pairingTokens,
    agents: db.agents,
    auditEvents: db.auditEvents,
    setupCodes: db.setupCodes
  }, { sanitizeCapabilities });
  console.log(`[store] Loaded pairing tokens and agents via ${pairingStore.kind}`);
};

// Simple delay promise for sequential SSE streaming
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));

const normalizeBaseUrl = (endpoint) => String(endpoint || '').trim().replace(/\/+$/, '');
const allowedAgentProtocols = new Set(['http:', 'https:']);

const requireTrustedOrigin = (req, res, next) => {
  const origin = req.get('origin');
  if (!isTrustedOrigin(origin)) {
    return res.status(403).json({ error: 'Origin is not allowed.' });
  }
  next();
};

const requireVaultAccess = (req, res, next) => {
  const origin = req.get('origin');
  if (!isTrustedOrigin(origin)) {
    return res.status(403).json({ error: 'Origin is not allowed.' });
  }
  if (config.nodeEnv === 'development' && !isLocalRequest(req)) {
    return res.status(403).json({ error: 'Vault access is only available from the local Awwal app.' });
  }
  return requireGatewayAuth(req, res, next);
};

const sanitizeCapabilities = (capabilities) => {
  if (!Array.isArray(capabilities)) return [];
  return capabilities
    .map((value) => String(value || '').trim())
    .filter(Boolean)
    .slice(0, 32);
};

const sanitizeCommandName = (value) => String(value || '')
  .trim()
  .replace(/^\/+/, '')
  .toLowerCase()
  .replace(/[^a-z0-9_]/g, '')
  .slice(0, 32);

const redactAuditDetails = (details = {}) => Object.fromEntries(
  Object.entries(details).map(([key, value]) => {
    if (/secret|token|key|authorization/i.test(key)) return [key, '[redacted]'];
    return [key, value];
  })
);

const recordAuditEvent = (type, details = {}, req = null) => {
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

const sanitizeCommandArgs = (args) => {
  if (!Array.isArray(args)) return [];
  return args.slice(0, 12).map((arg) => ({
    name: sanitizeCommandName(arg?.name),
    description: String(arg?.description || '').trim().slice(0, 100),
    type: String(arg?.type || 'string').trim().toLowerCase(),
    required: Boolean(arg?.required)
  })).filter((arg) => arg.name);
};

const sanitizeAgentCommands = (commands) => {
  if (!Array.isArray(commands)) return [];
  const seen = new Set();
  return commands.map((command) => {
    const name = sanitizeCommandName(command?.name || command?.command);
    if (!name || seen.has(name)) return null;
    seen.add(name);
    return {
      name,
      description: String(command?.description || '').trim().slice(0, 100) || `Run /${name}`,
      args: sanitizeCommandArgs(command?.args || command?.options),
      scope: sanitizeCapabilities(command?.scope || ['chat'])
    };
  }).filter(Boolean).slice(0, 100);
};

const defaultCommandsForAgent = (agent) => {
  const base = [
    { name: 'start', description: `Start or reset ${agent.name}`, args: [], scope: ['chat'] },
    { name: 'help', description: `Show ${agent.name} commands`, args: [], scope: ['chat'] },
    { name: 'settings', description: `Open ${agent.name} settings`, args: [], scope: ['chat'] }
  ];
  const byType = {
    hermes: [
      { name: 'status', description: 'Show current agent status', args: [], scope: ['chat', 'tools'] },
      { name: 'tools', description: 'List available Hermes tools', args: [], scope: ['chat', 'tools'] },
      { name: 'memory', description: 'Summarize learned context for this chat', args: [], scope: ['chat', 'memory'] },
      { name: 'summarize', description: 'Summarize the current chat or file', args: [{ name: 'target', type: 'string', required: false }], scope: ['chat'] }
    ],
    openclaw: [
      { name: 'repo', description: 'Inspect a repository', args: [{ name: 'name', type: 'string', required: false }], scope: ['chat', 'systems'] },
      { name: 'issue', description: 'Find or create an issue', args: [{ name: 'query', type: 'string', required: false }], scope: ['chat', 'systems'] },
      { name: 'pr', description: 'Review pull request status', args: [{ name: 'id', type: 'string', required: false }], scope: ['chat', 'systems'] },
      { name: 'review', description: 'Review code or an operational change', args: [], scope: ['chat', 'systems'] },
      { name: 'test', description: 'Run or explain test checks', args: [], scope: ['chat', 'systems'] }
    ],
    aether: [
      { name: 'budget', description: 'Analyze budget and spend', args: [], scope: ['chat', 'analytics'] },
      { name: 'forecast', description: 'Forecast upcoming costs', args: [], scope: ['chat', 'analytics'] },
      { name: 'summarize', description: 'Summarize analytics context', args: [], scope: ['chat'] }
    ]
  };
  return sanitizeAgentCommands(base.concat(byType[agent.type] || byType.hermes));
};

const commandsForAgent = (agent) => {
  const explicit = sanitizeAgentCommands(agent?.commands);
  return explicit.length > 0 ? explicit : defaultCommandsForAgent(agent);
};

const normalizeAgentUrl = (value) => {
  const parsed = new URL(value);
  if (!allowedAgentProtocols.has(parsed.protocol)) {
    throw new Error('Agent URLs must use http or https.');
  }
  if (parsed.username || parsed.password) {
    throw new Error('Agent URLs must not include embedded credentials.');
  }
  if (
    (config.nodeEnv === 'production' || config.nodeEnv === 'staging') &&
    ['localhost', '127.0.0.1'].includes(parsed.hostname)
  ) {
    throw new Error('Loopback agent URLs are not allowed in staging or production.');
  }
  parsed.hash = '';
  return parsed.toString().replace(/\/+$/, '');
};

const fetchWithTimeout = (url, options = {}) => contractFetchWithTimeout(url, options, REQUEST_TIMEOUT_MS);

const sanitizeAgent = (agent) => ({
  agentId: agent.agentId,
  name: agent.name,
  avatarUrl: agent.avatarUrl || '',
  description: agent.description || '',
  endpoint: agent.endpoint,
  type: agent.type || 'hermes',
  status: agent.status || 'connected',
  capabilities: agent.capabilities || [],
  commands: commandsForAgent(agent),
  streamUrl: agent.streamUrl,
  actionUrl: agent.actionUrl,
  commandUrl: agent.commandUrl,
  validatedAt: agent.validatedAt
});

const buildAbsoluteAgentUrl = (baseUrl, pathOrUrl) => {
  if (!pathOrUrl) return null;
  try {
    return normalizeAgentUrl(new URL(pathOrUrl).toString());
  } catch (_) {
    return normalizeAgentUrl(new URL(pathOrUrl, `${baseUrl}/`).toString());
  }
};

const upsertAgent = (agent) => {
  db.agents.set(agent.agentId, agent);
  savePersistentStore();
  return sanitizeAgent(agent);
};

const upsertSession = (session) => {
  const key = `${session.agentId}::${session.sessionId}`;
  db.sessions.set(key, session);
  return session;
};

const getSession = (agentId, sessionId) => db.sessions.get(`${agentId}::${sessionId}`);

const touchSession = ({ agentId, sessionId, title, summary, status = 'active' }) => {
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

const upsertDefaultSession = (agent) => {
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

const seedDevAgents = () => {
  if (!config.enableDevSeed) return;
  if (db.agents.size > 0) return;
  const base = `http://localhost:${PORT}/api/mock-agents`;
  [
    {
      agentId: 'hermes',
      name: 'Hermes',
      description: 'Connected self-learning agent',
      endpoint: `${base}/hermes`,
      apiKey: 'dev-hermes-key',
      type: 'hermes',
      capabilities: ['chat', 'thoughts', 'tools', 'commands'],

      commands: defaultCommandsForAgent({
        name: 'Hermes',
        type: 'hermes'
      })
    },
    {
      agentId: 'openclaw',
      name: 'OpenClaw',
      description: 'Connected systems and operations agent',
      endpoint: `${base}/openclaw`,
      apiKey: 'dev-openclaw-key',
      type: 'openclaw',
      capabilities: ['chat', 'thoughts', 'systems'],
      commands: defaultCommandsForAgent({
        name: 'OpenClaw',
        type: 'openclaw'
      })
    },
    {
      agentId: 'aether',
      name: 'Aether',
      description: 'Connected budget and analytics agent',
      endpoint: `${base}/aether`,
      apiKey: 'dev-aether-key',
      type: 'aether',
      capabilities: ['chat', 'thoughts', 'analytics', 'genui'],
      commands: defaultCommandsForAgent({
        name: 'Aether',
        type: 'aether'
      })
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

const seedBridgeAgents = () => {
  if (!config.enableBridgeSeed) return;
  const gatewayBase = config.publicGatewayBaseUrl || `http://localhost:${PORT}`;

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

const mountedBridges = mountAgentBridges(app, {
  requestTimeoutMs: REQUEST_TIMEOUT_MS,
  hermes: config.hermesBridge,
  openclaw: config.openclawBridge
});

const validateAgentManifest = async ({ endpoint, apiKey, displayName }) => {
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
    commands: sanitizeAgentCommands(manifest.commands),
    streamUrl: buildAbsoluteAgentUrl(baseUrl, manifest.streamUrl || '/stream'),
    actionUrl: buildAbsoluteAgentUrl(baseUrl, manifest.actionUrl || '/action'),
    commandUrl: buildAbsoluteAgentUrl(baseUrl, manifest.commandUrl || '/commands/execute'),
    validatedAt: new Date().toISOString()
  };
};

const proxyAgentStream = async ({ agent, prompt, sessionId, res }) => {
  const target = new URL(agent.streamUrl);
  target.searchParams.set('prompt', prompt);
  target.searchParams.set('agentId', agent.agentId);
  target.searchParams.set('sessionId', sessionId || 'default');

  const response = await fetchWithTimeout(target, {
    headers: {
      Authorization: `Bearer ${agent.apiKey}`,
      Accept: 'text/event-stream'
    }
  });
  if (!response.ok || !response.body) {
    throw new Error(`Agent stream failed with HTTP ${response.status}.`);
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    res.write(decoder.decode(value, { stream: true }));
  }
  res.end();
};

const createPairingToken = ({ label, agentType, capabilities = [] }) => {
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

const publicPairingToken = (token) => ({
  tokenId: token.tokenId,
  label: token.label,
  secret: token.secret,
  agentType: token.agentType,
  capabilities: token.capabilities,
  createdAt: token.createdAt,
  claimedAt: token.claimedAt,
  revokedAt: token.revokedAt
});

function endTextStream(res, text) {
  sendSSE(res, 'TEXT_FRAME', { text });
  res.end();
}

app.get('/admin', requireOperatorPageAccess, (_req, res) => {
  res.setHeader('Content-Security-Policy', "default-src 'self'; connect-src 'self'; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'");
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.send(renderAdminConsole({ gatewayUrl: config.publicGatewayBaseUrl || `http://localhost:${PORT}` }));
});

registerMobileSetupRoutes(app, {
  config,
  db,
  requireGatewayAuth,
  setupCodeRateLimiter,
  savePersistentStore,
  seedBridgeAgents,
  validateAgentManifest,
  upsertAgent,
  upsertDefaultSession,
  sanitizeAgent,
  fetchWithTimeout
});

app.get('/api/agents', requireGatewayAuth, (_req, res) => {
  seedDevAgents();
  res.json({
    agents: Array.from(db.agents.values()).map(sanitizeAgent)
  });
});

app.get('/api/audit/events', requireGatewayAuth, (req, res) => {
  const limit = Math.min(Math.max(Number(req.query.limit) || 50, 1), 250);
  res.json({ events: db.auditEvents.slice(0, limit) });
});

app.post('/api/agents/connect', requireTrustedOrigin, requireGatewayAuth, async (req, res) => {
  const { name, endpoint, apiKey } = req.body || {};
  try {
    const agent = await validateAgentManifest({
      endpoint,
      apiKey,
      displayName: name
    });
    const sanitized = upsertAgent(agent);
    recordAuditEvent('agent.connected', {
      agentId: sanitized.agentId,
      name: sanitized.name,
      type: sanitized.type,
      endpoint: sanitized.endpoint
    }, req);
    res.status(201).json({ success: true, agent: sanitized });
  } catch (error) {
    console.error('[Agents] Connection failed:', error);
    res.status(400).json({
      success: false,
      error: error.message || 'Unable to connect agent.'
    });
  }
});

app.delete('/api/agents/:agentId', requireTrustedOrigin, requireGatewayAuth, (req, res) => {
  seedDevAgents();
  const deleted = db.agents.delete(req.params.agentId);
  if (deleted) {
    recordAuditEvent('agent.deleted', { agentId: req.params.agentId }, req);
    savePersistentStore();
  }
  res.json({ success: deleted });
});

app.get('/api/agents/:agentId/sessions', requireGatewayAuth, (req, res) => {
  seedDevAgents();
  const sessions = Array.from(db.sessions.values()).filter((session) => session.agentId === req.params.agentId);
  res.json({ sessions });
});

app.get('/api/agents/:agentId/capabilities', requireGatewayAuth, (req, res) => {
  seedDevAgents();
  const agent = db.agents.get(req.params.agentId);
  if (!agent) {
    return res.status(404).json({ error: 'Agent not found.' });
  }
  res.json({
    agentId: agent.agentId,
    capabilities: agent.capabilities || [],
    status: agent.status || 'connected',
    type: agent.type || 'hermes'
  });
});

app.get('/api/agents/:agentId/commands', requireGatewayAuth, (req, res) => {
  seedDevAgents();
  const agent = db.agents.get(req.params.agentId);
  if (!agent) {
    return res.status(404).json({ error: 'Agent not found.' });
  }
  res.json({
    agentId: agent.agentId,
    commands: commandsForAgent(agent)
  });
});

const commandPromptForAgent = ({ agent, command, rawText }) => {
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

const executeLocalCommand = ({ agent, command, rawText }) => {
  const normalized = sanitizeCommandName(command);
  const available = commandsForAgent(agent);
  const commandDef = available.find((item) => item.name === normalized);
  if (!commandDef) {
    return {
      status: 404,
      body: {
        success: false,
        error: `Unknown command "/${normalized}".`
      }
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

app.post('/api/agents/:agentId/commands/execute', requireTrustedOrigin, requireGatewayAuth, async (req, res) => {
  seedDevAgents();
  const agent = db.agents.get(req.params.agentId);
  if (!agent) {
    return res.status(404).json({
      success: false,
      error: `No connected agent exists for agentId "${req.params.agentId}".`
    });
  }

  const command = sanitizeCommandName(req.body?.command);
  if (!command) {
    return res.status(400).json({
      success: false,
      error: 'Command is required.'
    });
  }

  const sessionId = String(req.body?.sessionId || 'default');
  const rawText = String(req.body?.rawText || `/${command}`);
  touchSession({
    agentId: agent.agentId,
    sessionId,
    title: agent.name,
    summary: rawText
  });

  if (agent.commandUrl) {
    try {
      const response = await fetchWithTimeout(agent.commandUrl, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${agent.apiKey}`,
          'Content-Type': 'application/json',
          Accept: 'application/json'
        },
        body: JSON.stringify({
          sessionId,
          command,
          args: req.body?.args || {},
          rawText
        })
      });
      const text = await response.text();
      res.status(response.status).type(response.headers.get('content-type') || 'application/json').send(text);
      return;
    } catch (error) {
      console.warn(`[Gateway] Agent command proxy failed; using local command handler: ${error.message}`);
    }
  }

  const local = executeLocalCommand({ agent, command, rawText });
  recordAuditEvent('agent.command', {
    agentId: agent.agentId,
    sessionId,
    command,
    status: local.status
  }, req);
  res.status(local.status).json(local.body);
});

app.post('/api/vault/pairing-tokens', requireVaultAccess, (req, res) => {
  const { label, agentType, capabilities = [] } = req.body || {};
  if (!label || !agentType) {
    return res.status(400).json({ error: 'label and agentType are required.' });
  }
  const token = createPairingToken({
    label,
    agentType,
    capabilities: sanitizeCapabilities(capabilities)
  });
  recordAuditEvent('vault.token.created', {
    tokenId: token.tokenId,
    label: token.label,
    agentType: token.agentType,
    capabilities: token.capabilities
  }, req);
  res.status(201).json(publicPairingToken(token));
});

app.get('/api/vault/pairing-tokens', requireVaultAccess, (_req, res) => {
  res.json({
    tokens: Array.from(db.pairingTokens.values()).map(publicPairingToken)
  });
});

app.patch('/api/vault/pairing-tokens/:tokenId', requireVaultAccess, (req, res) => {
  const token = db.pairingTokens.get(req.params.tokenId);
  if (!token) {
    return res.status(404).json({ success: false, error: 'Pairing token not found.' });
  }
  const { label, agentType, capabilities } = req.body || {};
  if (typeof label === 'string' && label.trim()) {
    token.label = label.trim();
  }
  if (typeof agentType === 'string' && agentType.trim()) {
    token.agentType = agentType.trim();
  }
  if (Array.isArray(capabilities)) {
    token.capabilities = sanitizeCapabilities(capabilities);
  }
  recordAuditEvent('vault.token.updated', {
    tokenId: token.tokenId,
    label: token.label,
    agentType: token.agentType,
    capabilities: token.capabilities
  }, req);
  savePersistentStore();
  res.json({ success: true, token: publicPairingToken(token) });
});

app.post('/api/vault/pairing-tokens/:tokenId/regenerate', requireVaultAccess, (req, res) => {
  const token = db.pairingTokens.get(req.params.tokenId);
  if (!token) {
    return res.status(404).json({ success: false, error: 'Pairing token not found.' });
  }
  const secret = `um_${crypto.randomBytes(18).toString('base64url')}`;
  token.secret = secret;
  token.secretHash = crypto.createHash('sha256').update(secret).digest('hex');
  token.claimedAt = null;
  recordAuditEvent('vault.token.regenerated', {
    tokenId: token.tokenId,
    label: token.label,
    agentType: token.agentType
  }, req);
  savePersistentStore();
  res.json({ success: true, token: publicPairingToken(token) });
});

app.post('/api/vault/revoke', requireVaultAccess, (req, res) => {
  const { tokenId } = req.body || {};
  const token = db.pairingTokens.get(tokenId);
  if (!token) {
    return res.status(404).json({ success: false, error: 'Pairing token not found.' });
  }
  token.revokedAt = Date.now();
  db.pairingTokens.delete(tokenId);
  recordAuditEvent('vault.token.revoked', {
    tokenId,
    label: token.label,
    agentType: token.agentType
  }, req);
  savePersistentStore();
  res.json({ success: true });
});

app.post('/api/agents/claim', requireGatewayAuth, async (req, res) => {
  const { tokenId, secret, endpoint, name, description, type, capabilities = [] } = req.body || {};
  const token = db.pairingTokens.get(tokenId);
  if (!token) {
    return res.status(404).json({ success: false, error: 'Pairing token not found.' });
  }
  const providedHash = crypto.createHash('sha256').update(String(secret || '')).digest('hex');
  if (token.secretHash !== providedHash) {
    return res.status(401).json({ success: false, error: 'Invalid pairing secret.' });
  }
  if (token.revokedAt) {
    return res.status(410).json({ success: false, error: 'Pairing token was revoked.' });
  }
  if (token.claimedAt) {
    return res.status(409).json({ success: false, error: 'Pairing token has already been claimed.' });
  }
  let agent;
  try {
    agent = await validateAgentManifest({
      endpoint,
      apiKey: secret,
      displayName: name || token.label
    });
  } catch (error) {
    return res.status(400).json({
      success: false,
      error: error.message || 'Unable to validate the claiming agent manifest.'
    });
  }
  const scopedCapabilities = token.capabilities.length > 0
    ? token.capabilities
    : sanitizeCapabilities(capabilities);
  const stored = upsertAgent({
    ...agent,
    type: type || token.agentType,
    description: description || agent.description,
    capabilities: scopedCapabilities,
    status: 'connected',
    validatedAt: new Date().toISOString()
  });
  upsertDefaultSession(stored);
  token.claimedAt = Date.now();
  recordAuditEvent('agent.claimed', {
    tokenId: token.tokenId,
    agentId: stored.agentId,
    name: stored.name,
    type: stored.type
  }, req);
  savePersistentStore();
  res.status(201).json({ success: true, agent: stored });
});

function mockAgentForRequest(req, res) {
  const agentId = req.params.agentId;
  const expectedKey = `dev-${agentId}-key`;
  const auth = req.headers.authorization || '';
  if (auth !== `Bearer ${expectedKey}`) {
    res.status(401).json({ error: 'Invalid agent API key.' });
    return null;
  }
  const profiles = {
    hermes: {
      agentId: 'hermes',
      name: 'Hermes',
      type: 'hermes',
      description: 'Connected self-learning agent',
    capabilities: ['chat', 'thoughts', 'tools', 'commands']
    },
    openclaw: {
      agentId: 'openclaw',
      name: 'OpenClaw',
      type: 'openclaw',
      description: 'Connected systems and operations agent',
      capabilities: ['chat', 'thoughts', 'systems']
    },
    aether: {
      agentId: 'aether',
      name: 'Aether',
      type: 'aether',
      description: 'Connected budget and analytics agent',
      capabilities: ['chat', 'thoughts', 'analytics', 'genui']
    }
  };
  return profiles[agentId] || {
    agentId,
    name: agentId,
    type: 'hermes',
    description: 'Connected external agent',
    capabilities: ['chat']
  };
}

if (config.enableMockAgents) {
app.get('/api/mock-agents/:agentId/manifest', (req, res) => {
  const profile = mockAgentForRequest(req, res);
  if (!profile) return;
  res.json({
    ...profile,
    streamUrl: './stream',
    actionUrl: './action',
    frameSchema: ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME']
    ,
    commands: defaultCommandsForAgent(profile)
  });
});

app.post('/api/mock-agents/:agentId/commands/execute', async (req, res) => {
  const profile = mockAgentForRequest(req, res);
  if (!profile) return;
  const local = executeLocalCommand({
    agent: profile,
    command: req.body?.command,
    rawText: req.body?.rawText
  });
  res.status(local.status).json(local.body);
});

app.get('/api/mock-agents/:agentId/stream', async (req, res) => {
  const profile = mockAgentForRequest(req, res);
  if (!profile) return;
  const prompt = String(req.query.prompt || '');
  const lowPrompt = prompt.toLowerCase();

  res.writeHead(200, sseHeaders());

  const agentName = profile.name;
  if (isGreetingPrompt(prompt)) {
    sendSSE(res, 'TEXT_FRAME', {
      text: `Hi, I’m ${agentName}. I’m connected through the Awwal agent gateway and ready for this chat.`
    });
    res.end();
    return;
  }

  if (lowPrompt.includes('itinerary') || lowPrompt.includes('schedule') || lowPrompt.includes('flight')) {
    sendSSE(res, 'TEXT_FRAME', {
      text: `${agentName} prepared an itinerary view for this request.`
    });
    await delay(250);
    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'SUCCESS',
      activity: 'Resolved itinerary context',
      thought: 'The external agent returned a route map widget through the Hermes frame contract.',
      connector: profile.type
    });
    await delay(250);
    sendSSE(res, 'UI_FRAME', {
      cardId: `${profile.agentId}_map_itinerary`,
      schema: {
        type: 'map_itinerary',
        version: 1,
        payload: {
          origin: 'JFK',
          destination: 'LAX',
          duration: '6h 15m'
        }
      }
    });
    res.end();
    return;
  }

  if (lowPrompt.includes('email') || lowPrompt.includes('receipt')) {
    sendSSE(res, 'TEXT_FRAME', {
      text: `${agentName} found related workspace messages.`
    });
    await delay(250);
    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'SUCCESS',
      activity: 'Fetched workspace messages',
      thought: 'The external agent streamed a Gmail-style card without exposing its private runtime.',
      connector: profile.type
    });
    await delay(250);
    sendSSE(res, 'UI_FRAME', {
      cardId: `${profile.agentId}_gmail_list`,
      schema: {
        type: 'gmail_list',
        version: 1,
        payload: {
          emails: [
            {
              sender: `${agentName} Workspace`,
              avatar: agentName.slice(0, 1),
              avatarColor: '#3B82F6',
              subject: 'Connected agent receipt',
              snippet: 'This card was returned by a connected Awwal-compatible agent.',
              date: 'Now'
            }
          ]
        }
      }
    });
    res.end();
    return;
  }

  if (lowPrompt.includes('budget') || lowPrompt.includes('expense')) {
    sendSSE(res, 'TEXT_FRAME', {
      text: `${agentName} generated a budget summary.`
    });
    await delay(250);
    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'SUCCESS',
      activity: 'Computed budget breakdown',
      thought: 'The selected external agent returned analytics as a GenUI frame.',
      connector: profile.type
    });
    await delay(250);
    sendSSE(res, 'UI_FRAME', {
      cardId: `${profile.agentId}_expense_chart`,
      schema: {
        type: 'expense_chart',
        version: 1,
        payload: {
          total: '$1,240',
          categories: [
            { name: 'Flights', amount: '$640', color: '#3B82F6', ratio: 0.51 },
            { name: 'Hotels', amount: '$420', color: '#10B981', ratio: 0.34 },
            { name: 'Dining', amount: '$180', color: '#6B7280', ratio: 0.15 }
          ]
        }
      }
    });
    res.end();
    return;
  }

  sendSSE(res, 'THOUGHT_FRAME', {
    state: 'SUCCESS',
    activity: 'Routed to connected agent',
    thought: `Prompt delivered to ${agentName} through endpoint + API key routing.`,
    connector: profile.type
  });
  await delay(250);
  sendSSE(res, 'TEXT_FRAME', {
    text: `${agentName} received: "${prompt || 'empty prompt'}". This response came from the connected-agent contract, not a local model.`
  });
  res.end();
});

app.post('/api/mock-agents/:agentId/action', async (req, res) => {
  const profile = mockAgentForRequest(req, res);
  if (!profile) return;
  const { action, payload = {} } = req.body || {};
  res.json({
    success: true,
    text: `${profile.name} handled action "${action}" for ${payload.subject || payload.total || 'this chat'}.`
  });
});
}

// Stream endpoint routes client prompts to the selected connected external agent.
app.get('/api/chat/stream', chatStreamRateLimiter, requireGatewayAuth, async (req, res) => {
  const prompt = req.query.prompt || 'book a flight';
  const agentId = req.query.agentId || 'hermes';
  const sessionId = req.query.sessionId || 'default';
  
  res.writeHead(200, sseHeaders());

  seedDevAgents();
  const agent = db.agents.get(agentId);
  touchSession({
    agentId,
    sessionId,
    title: agent?.name || agentId,
    summary: prompt
  });
  console.log(`Starting stream for agent "${agentId}" with prompt: "${prompt}"`);

  if (!agent) {
    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'FAILED',
      activity: 'Agent connection missing',
      thought: `No connected agent exists for agentId "${agentId}". Connect an agent in the app first.`,
      connector: 'hermes_gateway'
    });
    endTextStream(res, 'No connected agent is available for this chat. Connect an Awwal-compatible agent with endpoint + API key first.');
    return;
  }

  try {
    await proxyAgentStream({ agent, prompt, sessionId, res });
  } catch (error) {
    console.error('[Gateway] Agent stream proxy failed:', error);
    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'FAILED',
      activity: 'Agent stream failed',
      thought: error.message || 'The selected connected agent could not stream a response.',
      connector: 'hermes_gateway'
    });
    endTextStream(res, `The selected agent could not respond: ${error.message}`);
  }
});

// Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
app.post('/api/chat/action', requireGatewayAuth, async (req, res) => {
  const { agentId = 'hermes', sessionId = 'default', action, payload } = req.body;
  console.log(`Received user action: "${action}" for agent "${agentId}" / session "${sessionId}" with payload:`, payload);

  seedDevAgents();
  const agent = db.agents.get(agentId);
  touchSession({
    agentId,
    sessionId,
    title: agent?.name || agentId,
    summary: action
  });
  if (agent?.actionUrl) {
    try {
      const response = await fetchWithTimeout(agent.actionUrl, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${agent.apiKey}`,
          'Content-Type': 'application/json',
          Accept: 'application/json'
        },
        body: JSON.stringify({ action, payload, sessionId })
      });
      const text = await response.text();
      res.status(response.status).type(response.headers.get('content-type') || 'application/json').send(text);
      return;
    } catch (error) {
      console.error('[Gateway] Agent action proxy failed:', error);
      res.status(502).json({
        success: false,
        error: error.message || 'The selected connected agent could not process this action.'
      });
      return;
    }
  }

  if (!agent) {
    res.status(404).json({
      success: false,
      error: `No connected agent exists for agentId "${agentId}".`
    });
    return;
  }

  if (action === 'summarize_email') {
    return res.status(200).json({
      success: true,
      text: `Email Summary from "${payload.sender}":\nThis email confirms your travel booking details for your upcoming trip. All conflicts are resolved and calendar items are up to date.`,
      updatedUi: {
        cardId: "email_summary_card",
        schema: {
          type: "card",
          title: "Email Summary",
          style: {
            border: "thin",
            padding: "medium",
            theme: "slate"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: `Summarized: ${payload.subject}`,
              subtitle: `Sender: ${payload.sender}`
            },
            {
              type: "text",
              text: "The sender confirms that your reservations have been successfully locked and verified. No action is required.",
              style: "body"
            }
          ]
        }
      }
    });
  }

  if (action === 'export_pdf_receipt') {
    return res.status(200).json({
      success: true,
      text: `Successfully exported travel budget receipt PDF (Total: ${payload.total}). A copy has been saved to your local downloads directory.`,
      updatedUi: {
        cardId: "pdf_export_success",
        schema: {
          type: "card",
          title: "PDF Export Complete",
          style: {
            border: "thick",
            padding: "medium",
            theme: "monochrome"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: "PDF Receipt Generated",
              subtitle: `Total Documented: ${payload.total}`
            },
            {
              type: "text",
              text: "The generated PDF contains itemized details of flights, hotel stays, and dining category costs.",
              style: "body"
            }
          ]
        }
      }
    });
  }

  if (action === 'book_flight') {
    const calendarResultText = "I have blocked out June 6th to June 8th on your Google Calendar (Sandbox) and sent the receipt to your Gmail.";
    const detailsStatus = "EVENT_CREATED_SANDBOX";

    // Return updated Server-Driven UI
    return res.status(200).json({
      success: true,
      text: `Booking initiated for ${payload.airline} (${payload.flightId}) at ${payload.price}.`,
      updatedUi: {
        cardId: "booking_confirmation_101",
        schema: {
          type: "card",
          title: "Booking Confirmed",
          style: {
            border: "thick",
            padding: "medium",
            theme: "monochrome"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: "Ticket Reserved Successfully",
              subtitle: `${payload.airline} ${payload.flightId} | JFK -> LAX`
            },
            {
              type: "text",
              text: calendarResultText,
              style: "body"
            },
            {
              type: "integration_badge",
              integrations: [
                { name: "Google Calendar", status: detailsStatus },
                { name: "Gmail", status: "RECEIPT_SENT" }
              ]
            },
            {
              type: "button",
              label: "View Flight Event",
              action: "open_calendar",
              payload: { eventId: "cal_evt_jfk_lax_668" }
            }
          ]
        }
      }
    });
  }

  res.status(400).json({ error: "Unknown action" });
});

// Serve interactive Web Console for quick testing
app.get('/', (req, res) => {
  res.send(`<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Universal AI Agent Messenger - Web Console</title>
    <link href="https://fonts.googleapis.com/css2?family=Outfit:wght@300;400;600;800&family=Inter:wght@300;400;600;700&display=swap" rel="stylesheet">
    <style>
        :root {
            --bg-obsidian: #0B0C0E;
            --bg-charcoal: #13151A;
            --accent-blue: #A5C3F4;
            --border-slate: #1E222B;
            --text-white: #F3F4F6;
            --text-grey: #9CA3AF;
            --tag-img: #2E333D;
            --tag-pdf: #3B2E2E;
            --tag-xlsx: #2D3C34;
        }
        * {
            box-sizing: border-box;
            margin: 0;
            padding: 0;
        }
        body {
            font-family: 'Inter', sans-serif;
            background-color: var(--bg-obsidian);
            color: var(--text-white);
            height: 100vh;
            display: flex;
            flex-direction: column;
            overflow: hidden;
        }
        header {
            font-family: 'Outfit', sans-serif;
            display: flex;
            justify-content: space-between;
            align-items: center;
            padding: 16px 24px;
            background-color: var(--bg-obsidian);
            border-bottom: 1px solid var(--border-slate);
        }
        .header-title {
            font-size: 14px;
            font-weight: 800;
            letter-spacing: 2px;
            color: var(--text-white);
        }
        .agent-pill {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 8px 16px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 20px;
            cursor: pointer;
            font-size: 11px;
            font-weight: 600;
            letter-spacing: 1px;
            color: var(--text-white);
            transition: border-color 0.2s;
        }
        .agent-pill:hover {
            border-color: var(--accent-blue);
        }
        .agent-indicator {
            width: 6px;
            height: 6px;
            background-color: var(--accent-blue);
            border-radius: 50%;
        }
        .chat-container {
            flex: 1;
            display: flex;
            flex-direction: column;
            overflow-y: auto;
            padding: 24px;
            gap: 20px;
            max-width: 800px;
            width: 100%;
            margin: 0 auto;
            scroll-behavior: smooth;
        }
        /* Message Bubbles */
        .bubble-wrapper {
            display: flex;
            width: 100%;
            animation: slideUp 0.4s cubic-bezier(0.16, 1, 0.3, 1) forwards;
        }
        .bubble-wrapper.user {
            justify-content: flex-end;
        }
        .bubble-wrapper.agent {
            justify-content: flex-start;
        }
        .bubble {
            max-width: 85%;
            padding: 14px 18px;
            border-radius: 16px;
            font-size: 14px;
            line-height: 1.5;
            border: 1px solid var(--border-slate);
        }
        .bubble-wrapper.user .bubble {
            background-color: var(--bg-charcoal);
            border-bottom-right-radius: 2px;
        }
        .bubble-wrapper.agent .bubble {
            background-color: var(--bg-obsidian);
            border-bottom-left-radius: 2px;
        }
        /* SDUI Cards */
        .sdui-card {
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 16px;
            padding: 20px;
            max-width: 85%;
            width: 100%;
            animation: slideUp 0.4s cubic-bezier(0.16, 1, 0.3, 1) forwards;
            display: flex;
            flex-direction: column;
            gap: 16px;
        }
        .sdui-title {
            font-family: 'Outfit', sans-serif;
            font-size: 16px;
            font-weight: 600;
            color: var(--text-white);
        }
        .sdui-body {
            font-size: 13px;
            color: var(--text-grey);
            line-height: 1.4;
        }
        .map-itinerary-card {
            gap: 18px;
        }
        .route-visual {
            display: grid;
            grid-template-columns: minmax(0, 1fr) 80px minmax(0, 1fr);
            align-items: center;
            gap: 12px;
            padding: 4px 0;
        }
        .route-stop {
            display: flex;
            flex-direction: column;
            gap: 4px;
            padding: 14px;
            border-radius: 14px;
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
        }
        .route-stop-end {
            align-items: flex-end;
            text-align: right;
        }
        .route-label {
            font-size: 10px;
            letter-spacing: 1px;
            text-transform: uppercase;
            color: var(--text-grey);
        }
        .route-code {
            font-family: 'Outfit', sans-serif;
            font-size: 22px;
            font-weight: 700;
            color: var(--text-white);
        }
        .route-line {
            position: relative;
            height: 2px;
            background: linear-gradient(90deg, rgba(165, 195, 244, 0.2), rgba(165, 195, 244, 0.85), rgba(165, 195, 244, 0.2));
            border-radius: 999px;
        }
        .route-line::before,
        .route-line::after {
            content: '';
            position: absolute;
            top: 50%;
            transform: translateY(-50%);
            width: 10px;
            height: 10px;
            border-radius: 50%;
            background-color: var(--accent-blue);
            box-shadow: 0 0 10px rgba(165, 195, 244, 0.55);
        }
        .route-line::before {
            left: -2px;
        }
        .route-line::after {
            right: -2px;
        }
        .route-duration {
            position: absolute;
            left: 50%;
            top: -26px;
            transform: translateX(-50%);
            padding: 4px 8px;
            border-radius: 999px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            color: var(--accent-blue);
            font-size: 10px;
            font-weight: 700;
            white-space: nowrap;
        }
        .gmail-list-card {
            gap: 14px;
        }
        .gmail-list {
            display: flex;
            flex-direction: column;
            gap: 10px;
        }
        .gmail-item {
            display: grid;
            grid-template-columns: 40px minmax(0, 1fr);
            gap: 12px;
            padding: 12px;
            border-radius: 14px;
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
        }
        .gmail-avatar {
            width: 40px;
            height: 40px;
            border-radius: 12px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-family: 'Outfit', sans-serif;
            font-weight: 700;
            color: var(--bg-obsidian);
            background: linear-gradient(135deg, #A5C3F4 0%, #D6B8FF 100%);
        }
        .gmail-meta {
            display: flex;
            justify-content: space-between;
            gap: 12px;
            align-items: baseline;
            margin-bottom: 4px;
        }
        .gmail-sender {
            font-weight: 600;
            color: var(--text-white);
            font-size: 13px;
        }
        .gmail-date {
            font-size: 10px;
            color: var(--text-grey);
            flex-shrink: 0;
        }
        .gmail-subject {
            font-size: 13px;
            font-weight: 600;
            color: var(--accent-blue);
            margin-bottom: 4px;
        }
        .gmail-snippet {
            font-size: 12px;
            line-height: 1.45;
            color: var(--text-grey);
        }
        .sdui-flight-option {
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
            border-radius: 12px;
            padding: 12px 16px;
            display: flex;
            justify-content: space-between;
            align-items: center;
        }
        .flight-airline {
            font-weight: 600;
            font-size: 13px;
        }
        .flight-details {
            font-size: 11px;
            color: var(--text-grey);
            margin-top: 4px;
        }
        .flight-price {
            font-family: 'Outfit', sans-serif;
            font-weight: 800;
            font-size: 16px;
            color: var(--accent-blue);
        }
        .sdui-btn-row {
            display: flex;
            gap: 12px;
            margin-top: 4px;
        }
        .sdui-btn {
            flex: 1;
            padding: 10px 16px;
            border-radius: 20px;
            border: none;
            font-size: 12px;
            font-weight: 600;
            cursor: pointer;
            transition: opacity 0.2s;
            text-align: center;
            text-decoration: none;
        }
        .sdui-btn.primary {
            background-color: var(--accent-blue);
            color: var(--bg-obsidian);
        }
        .sdui-btn.secondary {
            background-color: var(--bg-obsidian);
            color: var(--text-white);
            border: 1px solid var(--border-slate);
        }
        .sdui-btn:hover {
            opacity: 0.9;
        }
        /* Cognitive Pipeline Thoughts */
        .pipeline-container {
            width: 100%;
            border-left: 2px solid var(--border-slate);
            padding-left: 16px;
            margin: 8px 0;
            display: flex;
            flex-direction: column;
            gap: 12px;
        }
        .pipeline-header {
            font-size: 10px;
            font-weight: 700;
            letter-spacing: 1px;
            color: var(--text-grey);
            margin-bottom: 4px;
        }
        .thought-item {
            display: flex;
            align-items: flex-start;
            gap: 12px;
            animation: fadeIn 0.3s ease forwards;
        }
        .thought-dot {
            width: 8px;
            height: 8px;
            border-radius: 50%;
            margin-top: 4px;
            flex-shrink: 0;
        }
        .thought-dot.running {
            background-color: var(--accent-blue);
            box-shadow: 0 0 8px var(--accent-blue);
            animation: pulse 1.5s infinite;
        }
        .thought-dot.success {
            background-color: #10B981;
            box-shadow: 0 0 8px #10B981;
        }
        .thought-dot.failed {
            background-color: #EF4444;
            box-shadow: 0 0 8px #EF4444;
        }
        .thought-content {
            font-size: 12px;
            line-height: 1.4;
        }
        .thought-activity {
            font-weight: 600;
            color: var(--text-white);
        }
        .thought-body {
            color: var(--text-grey);
            margin-top: 2px;
        }
        .thought-connector {
            display: inline-block;
            font-size: 8px;
            font-weight: 700;
            padding: 1px 4px;
            border-radius: 4px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            color: var(--accent-blue);
            margin-top: 4px;
        }
        /* Bottom Input Bar */
        .bottom-bar {
            background-color: var(--bg-obsidian);
            border-top: 1px solid var(--border-slate);
            padding: 16px 24px;
            display: flex;
            flex-direction: column;
            gap: 12px;
            max-width: 800px;
            width: 100%;
            margin: 0 auto;
        }
        /* Attachment list */
        .attachments-strip {
            display: flex;
            gap: 8px;
            overflow-x: auto;
            padding-bottom: 4px;
            transition: all 0.3s ease;
        }
        .attachment-tag {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 6px 12px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 12px;
            font-size: 11px;
            flex-shrink: 0;
            animation: scaleIn 0.2s cubic-bezier(0.16, 1, 0.3, 1) forwards;
        }
        .tag-badge {
            font-size: 8px;
            font-weight: 700;
            padding: 2px 4px;
            border-radius: 4px;
            color: var(--text-white);
        }
        .tag-badge.img { background-color: var(--tag-img); }
        .tag-badge.pdf { background-color: var(--tag-pdf); }
        .tag-badge.xlsx { background-color: var(--tag-xlsx); }
        .tag-close {
            cursor: pointer;
            color: var(--text-grey);
            font-weight: 700;
            font-size: 10px;
            padding: 2px;
        }
        .tag-close:hover {
            color: var(--text-white);
        }
        .input-row {
            display: flex;
            align-items: center;
            gap: 12px;
        }
        .action-btn {
            width: 40px;
            height: 40px;
            border-radius: 50%;
            border: 1px solid var(--border-slate);
            background-color: var(--bg-charcoal);
            color: var(--accent-blue);
            font-size: 18px;
            font-weight: 600;
            cursor: pointer;
            display: flex;
            justify-content: center;
            align-items: center;
            transition: border-color 0.2s;
        }
        .action-btn:hover {
            border-color: var(--accent-blue);
        }
        .input-box {
            flex: 1;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 24px;
            padding: 12px 18px;
            color: var(--text-white);
            font-family: inherit;
            font-size: 14px;
            outline: none;
            transition: border-color 0.2s;
        }
        .input-box:focus {
            border-color: var(--accent-blue);
        }
        .send-btn {
            width: 40px;
            height: 40px;
            border-radius: 50%;
            border: none;
            background-color: var(--accent-blue);
            color: var(--bg-obsidian);
            cursor: pointer;
            display: flex;
            justify-content: center;
            align-items: center;
            transition: opacity 0.2s;
        }
        .send-btn:hover {
            opacity: 0.9;
        }
        .send-icon {
            border: solid var(--bg-obsidian);
            border-width: 0 2px 2px 0;
            display: inline-block;
            padding: 3px;
            transform: rotate(-45deg) translate(-2px, -2px);
        }
        /* Custom UI Card Renderers */
        .expense-chart-card {
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 16px;
            padding: 20px;
            width: 100%;
            max-width: 85%;
        }
        .expense-bar-container {
            display: flex;
            height: 24px;
            border-radius: 12px;
            overflow: hidden;
            background-color: var(--bg-obsidian);
            margin: 16px 0;
        }
        .expense-bar-segment {
            height: 100%;
            transition: width 0.5s ease;
        }
        .expense-legends {
            display: flex;
            flex-direction: column;
            gap: 8px;
        }
        .legend-item {
            display: flex;
            justify-content: space-between;
            align-items: center;
            font-size: 12px;
        }
        .legend-label {
            display: flex;
            align-items: center;
            gap: 8px;
            color: var(--text-grey);
        }
        .legend-color {
            width: 10px;
            height: 10px;
            border-radius: 50%;
        }
        .legend-value {
            font-weight: 600;
        }
        /* Keyframes */
        @keyframes slideUp {
            from { opacity: 0; transform: translateY(20px); }
            to { opacity: 1; transform: translateY(0); }
        }
        @keyframes scaleIn {
            from { opacity: 0; transform: scale(0.9); }
            to { opacity: 1; transform: scale(1); }
        }
        @keyframes fadeIn {
            from { opacity: 0; }
            to { opacity: 1; }
        }
        @keyframes pulse {
            0% { transform: scale(1); opacity: 0.8; }
            50% { transform: scale(1.1); opacity: 1; }
            100% { transform: scale(1); opacity: 0.8; }
        }
    </style>
</head>
<body>
    <header>
        <div class="header-title">UNIVERSAL MESSENGER WEB CONSOLE</div>
        <div class="agent-pill">
            <div class="agent-indicator"></div>
            <span id="activeAgentLabel">HERMES</span>
        </div>
    </header>

    <div class="chat-container" id="chatContainer">
        <!-- Initial Greetings -->
        <div class="bubble-wrapper agent">
            <div class="bubble">
                Welcome to the Awwal Web Console. I am <strong>Hermes</strong>, your travel and Workspace coordinator. Feel free to type a prompt (like "find me a flight") or attach files to test the MVI ingestion flow!
            </div>
        </div>
    </div>

    <div class="bottom-bar">
        <div class="attachments-strip" id="attachmentsStrip" style="display: none;"></div>
        <div class="input-row">
            <button class="action-btn" id="attachBtn" title="Attach file">+</button>
            <input type="text" class="input-box" id="messageInput" placeholder="Message Agent..." autocomplete="off">
            <button class="send-btn" id="sendBtn" title="Send message">
                <span class="send-icon"></span>
            </button>
        </div>
    </div>

    <script>
        const chatContainer = document.getElementById('chatContainer');
        const messageInput = document.getElementById('messageInput');
        const sendBtn = document.getElementById('sendBtn');
        const attachBtn = document.getElementById('attachBtn');
        const attachmentsStrip = document.getElementById('attachmentsStrip');
        
        const attachedFiles = [];
        const mockFiles = ["receipt_snapshot.jpg", "itinerary_lax.pdf", "expense_breakdown.xlsx"];
        let cycleCount = 0;

        // Attachment click
        attachBtn.addEventListener('click', () => {
            if (attachedFiles.length >= 5) return;
            const file = mockFiles[cycleCount % mockFiles.length];
            attachedFiles.push(file);
            cycleCount++;
            renderAttachments();
        });

        function renderAttachments() {
            if (attachedFiles.length === 0) {
                attachmentsStrip.style.display = 'none';
                return;
            }
            attachmentsStrip.style.display = 'flex';
            attachmentsStrip.innerHTML = '';
            attachedFiles.forEach((file, index) => {
                const badgeClass = file.endsWith('.jpg') ? 'img' : (file.endsWith('.pdf') ? 'pdf' : 'xlsx');
                const badgeLabel = badgeClass.toUpperCase();
                
                const tag = document.createElement('div');
                tag.className = 'attachment-tag';
                tag.innerHTML = \`
                    <span class="tag-badge \${badgeClass}">\${badgeLabel}</span>
                    <span>\${file}</span>
                    <span class="tag-close" onclick="removeAttachment(\${index})">✕</span>
                \`;
                attachmentsStrip.appendChild(tag);
            });
        }

        window.removeAttachment = function(index) {
            attachedFiles.splice(index, 1);
            renderAttachments();
        };

        // Send Click
        sendBtn.addEventListener('click', sendMessage);
        messageInput.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') sendMessage();
        });

        function sendMessage() {
            const prompt = messageInput.value.trim();
            if (!prompt && attachedFiles.length === 0) return;
            
            let fullText = prompt;
            if (attachedFiles.length > 0) {
                fullText += " [Attached: " + attachedFiles.join(', ') + "]";
            }

            // Render User Bubble
            appendUserBubble(fullText);
            messageInput.value = '';
            
            // If attachments are active, mock visual OCR ingestion instantly
            if (attachedFiles.length > 0) {
                mockAttachmentResponse([...attachedFiles]);
                attachedFiles.length = 0;
                renderAttachments();
                return;
            }

            // Stream from server SSE endpoint
            startSseStream(prompt);
        }

        function appendUserBubble(text) {
            const wrapper = document.createElement('div');
            wrapper.className = 'bubble-wrapper user';
            wrapper.innerHTML = \`<div class="bubble">\${escapeHtml(text)}</div>\`;
            chatContainer.appendChild(wrapper);
            scrollToBottom();
        }

        function scrollToBottom() {
            chatContainer.scrollTop = chatContainer.scrollHeight;
        }

        function escapeHtml(text) {
            return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
        }

        // Mock Attachment Action
        function mockAttachmentResponse(files) {
            const agentWrapper = document.createElement('div');
            agentWrapper.className = 'bubble-wrapper agent';
            
            const bubble = document.createElement('div');
            bubble.className = 'bubble';
            bubble.innerHTML = \`I see you have attached \${files.length} document(s): <strong>\${files.join(', ')}</strong>. Initializing OCR Vision parser...\`;
            agentWrapper.appendChild(bubble);
            chatContainer.appendChild(agentWrapper);

            // Add pipeline thoughts
            const pipeline = document.createElement('div');
            pipeline.className = 'pipeline-container';
            pipeline.innerHTML = \`
                <div class="pipeline-header">COGNITIVE PIPELINE LOGS</div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Multi-Modal Ingestion</span>
                        <div class="thought-body">Successfully ingested \${files.join(', ')}. Activating image enhancement...</div>
                        <span class="thought-connector">gemini_vision</span>
                    </div>
                </div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Extracting Tables</span>
                        <div class="thought-body">Extracted structural receipt metadata and invoice totals. Processing coordinates...</div>
                        <span class="thought-connector">gateway_orchestrator</span>
                    </div>
                </div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Recalculating Ledger</span>
                        <div class="thought-body">Adjusted budget sheets dynamically. Live ledger charts re-rendered on dashboard widget!</div>
                        <span class="thought-connector">analytics_engine</span>
                    </div>
                </div>
            \`;
            bubble.appendChild(pipeline);
            scrollToBottom();
        }

        // SSE connection
        function startSseStream(prompt) {
            const agentWrapper = document.createElement('div');
            agentWrapper.className = 'bubble-wrapper agent';
            const bubble = document.createElement('div');
            bubble.className = 'bubble';
            bubble.innerHTML = '<em>Agent is thinking...</em>';
            agentWrapper.appendChild(bubble);
            chatContainer.appendChild(agentWrapper);
            scrollToBottom();

            let activeThoughtContainer = null;
            let currentText = '';

            const es = new EventSource('/api/chat/stream?prompt=' + encodeURIComponent(prompt));
            
            es.onmessage = (event) => {
                const data = JSON.parse(event.data);
                
                if (data.type === 'TEXT_FRAME') {
                    if (bubble.innerHTML.startsWith('<em>')) {
                        bubble.innerHTML = '';
                    }
                    currentText += " " + data.payload.text;
                    bubble.innerHTML = escapeHtml(currentText.trim());
                    scrollToBottom();
                } 
                else if (data.type === 'THOUGHT_FRAME') {
                    if (!activeThoughtContainer) {
                        activeThoughtContainer = document.createElement('div');
                        activeThoughtContainer.className = 'pipeline-container';
                        activeThoughtContainer.innerHTML = '<div class="pipeline-header">COGNITIVE PIPELINE LOGS</div>';
                        bubble.appendChild(activeThoughtContainer);
                    }
                    
                    const p = data.payload;
                    const dotClass = p.state === 'RUNNING' ? 'running' : (p.state === 'SUCCESS' ? 'success' : 'failed');
                    
                    // Create or update thought item
                    const item = document.createElement('div');
                    item.className = 'thought-item';
                    item.innerHTML = \`
                        <div class="thought-dot \${dotClass}"></div>
                        <div class="thought-content">
                            <span class="thought-activity">\${escapeHtml(p.activity)}</span>
                            <div class="thought-body">\${escapeHtml(p.thought)}</div>
                            <span class="thought-connector">\${escapeHtml(p.connector)}</span>
                        </div>
                    \`;
                    activeThoughtContainer.appendChild(item);
                    scrollToBottom();
                }
                else if (data.type === 'UI_FRAME') {
                    es.close();
                    renderSduiCard(data.payload.schema);
                }
            };

            es.onerror = () => {
                es.close();
                if (bubble.innerHTML.includes('thinking')) {
                    bubble.innerHTML = '<span style="color:#EF4444;">Connection failed. Ensure the server is online.</span>';
                }
            };
        }

        // Render SDUI Cards
        function renderSduiCard(schema) {
            const card = document.createElement('div');
            const payload = schema.payload || schema;
            
            if (schema.type === 'card') {
                card.className = 'sdui-card';
                card.innerHTML = \`<div class="sdui-title">\${escapeHtml(schema.title)}</div>\`;
                
                schema.children.forEach(child => {
                    if (child.type === 'text') {
                        const t = document.createElement('div');
                        t.className = 'sdui-body';
                        t.textContent = child.text;
                        card.appendChild(t);
                    }
                    else if (child.type === 'flight_option') {
                        const opt = document.createElement('div');
                        opt.className = 'sdui-flight-option';
                        opt.innerHTML = \`
                            <div>
                                <div class="flight-airline">\${escapeHtml(child.airline)}</div>
                                <div class="flight-details">&bull; \${escapeHtml(child.departure)} to \${escapeHtml(child.arrival)} (\${child.duration})</div>
                            </div>
                            <div class="flight-price">\${escapeHtml(child.price)}</div>
                        \`;
                        card.appendChild(opt);
                    }
                    else if (child.type === 'button') {
                        const btn = document.createElement('a');
                        btn.className = 'sdui-btn primary';
                        btn.textContent = child.label;
                        
                        btn.href = '#';
                        btn.onclick = (e) => {
                            e.preventDefault();
                            triggerAction(child.action, child.payload, card);
                        };
                        card.appendChild(btn);
                    }
                    else if (child.type === 'row') {
                        const row = document.createElement('div');
                        row.className = 'sdui-btn-row';
                        child.children.forEach((c, idx) => {
                            const btn = document.createElement('button');
                            btn.className = 'sdui-btn ' + (idx === 0 ? 'primary' : 'secondary');
                            btn.textContent = c.label;
                            btn.onclick = () => triggerAction(c.action, c.payload, card);
                            row.appendChild(btn);
                        });
                        card.appendChild(row);
                    }
                });
            }
            else if (schema.type === 'map_itinerary') {
                card.className = 'sdui-card map-itinerary-card';
                card.innerHTML = \`
                    <div class="sdui-title">Interactive Route Map</div>
                    <div class="sdui-body">A premium route preview for \${escapeHtml(payload.origin)} to \${escapeHtml(payload.destination)}.</div>
                    <div class="route-visual">
                        <div class="route-stop">
                            <span class="route-label">Origin</span>
                            <span class="route-code">\${escapeHtml(payload.origin)}</span>
                        </div>
                        <div class="route-line">
                            <span class="route-duration">\${escapeHtml(payload.duration)}</span>
                        </div>
                        <div class="route-stop route-stop-end">
                            <span class="route-label">Destination</span>
                            <span class="route-code">\${escapeHtml(payload.destination)}</span>
                        </div>
                    </div>
                \`;
            }
            else if (schema.type === 'gmail_list') {
                card.className = 'sdui-card gmail-list-card';
                card.innerHTML = \`<div class="sdui-title">Recent Workspace Mail</div>\`;

                const list = document.createElement('div');
                list.className = 'gmail-list';

                (payload.emails || []).forEach((email) => {
                    const item = document.createElement('div');
                    item.className = 'gmail-item';
                    const avatarLabel = (email.avatar || email.sender || '?').toString().slice(0, 1).toUpperCase();
                    item.innerHTML = \`
                        <div class="gmail-avatar" style="background-color: \${email.avatarColor || '#A5C3F4'}">\${escapeHtml(avatarLabel)}</div>
                        <div>
                            <div class="gmail-meta">
                                <span class="gmail-sender">\${escapeHtml(email.sender || 'Unknown Sender')}</span>
                                <span class="gmail-date">\${escapeHtml(email.date || '')}</span>
                            </div>
                            <div class="gmail-subject">\${escapeHtml(email.subject || 'No subject')}</div>
                            <div class="gmail-snippet">\${escapeHtml(email.snippet || '')}</div>
                        </div>
                    \`;
                    list.appendChild(item);
                });

                card.appendChild(list);
            }
            else if (schema.type === 'expense_chart') {
                card.className = 'expense-chart-card';
                
                let barsHtml = '';
                let legendsHtml = '';
                
                (payload.categories || []).forEach(cat => {
                    const pct = (cat.ratio * 100).toFixed(0) + '%';
                    barsHtml += \`<div class="expense-bar-segment" style="width: \${pct}; background-color: \${cat.color};" title="\${cat.name}: \${cat.amount}"></div>\`;
                    legendsHtml += \`
                        <div class="legend-item">
                            <div class="legend-label">
                                <span class="legend-color" style="background-color: \${cat.color};"></span>
                                <span>\${cat.name}</span>
                            </div>
                            <span class="legend-value">\${cat.amount} (\${pct})</span>
                        </div>
                    \`;
                });

                card.innerHTML = \`
                    <div class="sdui-title">Expense Summary Indicator</div>
                    <div class="flight-details">Total expenditure analyzed: <strong style="color:var(--text-white);">\${escapeHtml(payload.total || '')}</strong></div>
                    <div class="expense-bar-container">\${barsHtml}</div>
                    <div class="expense-legends">\${legendsHtml}</div>
                \`;
            }

            chatContainer.appendChild(card);
            scrollToBottom();
        }

        // Trigger SDUI Action
        function triggerAction(action, payload, cardElement) {
            cardElement.style.opacity = '0.5';
            
            fetch('/api/chat/action', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ action, payload })
            })
            .then(res => res.json())
            .then(data => {
                cardElement.remove();
                if (data.payload && data.payload.schema) {
                    renderSduiCard(data.payload.schema);
                } else if (data.text) {
                    const confirmWrapper = document.createElement('div');
                    confirmWrapper.className = 'bubble-wrapper agent';
                    confirmWrapper.innerHTML = \`<div class="bubble">\${escapeHtml(data.text)}</div>\`;
                    chatContainer.appendChild(confirmWrapper);
                    scrollToBottom();
                }
            })
            .catch(err => {
                cardElement.style.opacity = '1';
                alert('Action execution failed: ' + err.message);
            });
        }

        function formatMarkdown(text) {
            return escapeHtml(text)
                .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
                .replace(/\*(.*?)\*/g, '<em>$1</em>')
                .replace(/_(.*?)_/g, '<em>$1</em>');
        }
    </script>
</body>
</html>`);
});

const startGateway = async () => {
  await loadPersistentStore();
  seedDevAgents();
  seedBridgeAgents();

  const tlsOptions = loadTlsOptions();
  const scheme = tlsOptions ? 'https' : 'http';
  const onReady = () => {
    console.log(`====================================================`);
    console.log(`Gateway Orchestrator running on: ${scheme}://localhost:${PORT}`);
    console.log(`Environment: ${config.nodeEnv}`);
    console.log(`Store: ${pairingStore?.kind || 'uninitialized'}`);
    console.log(`Mock agents: ${config.enableMockAgents ? 'enabled' : 'disabled'}`);
    console.log(`Agent bridges: ${mountedBridges.map((item) => item.type).join(', ') || 'none'}`);
    console.log(`Gateway auth: ${config.gatewayApiKey ? 'required' : 'open (dev)'}`);
    console.log(`Agent Registry Endpoint: ${scheme}://localhost:${PORT}/api/agents`);
    console.log(`SSE Stream Endpoint: ${scheme}://localhost:${PORT}/api/chat/stream`);
    console.log(`Action Endpoint: ${scheme}://localhost:${PORT}/api/chat/action`);
    console.log(`====================================================`);
  };

  if (tlsOptions) {
    https.createServer(tlsOptions, app).listen(PORT, '0.0.0.0', onReady);
  } else {
    // Bind all interfaces so Android emulators can reach the host via 10.0.2.2.
    app.listen(PORT, '0.0.0.0', onReady);
  }
};

startGateway().catch((error) => {
  console.error('[Gateway] Startup failed:', error);
  process.exit(1);
});

import { config } from '../config.js';
import { sendSSE, fetchWithTimeout as contractFetchWithTimeout } from '../adapters/awwalAgentContract.js';

export const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export const normalizeBaseUrl = (endpoint) => String(endpoint || '').trim().replace(/\/+$/, '');

export const allowedAgentProtocols = new Set(['http:', 'https:']);

export const fetchWithTimeout = (url, options = {}) =>
  contractFetchWithTimeout(url, options, config.requestTimeoutMs);

export const sanitizeCapabilities = (capabilities) => {
  if (!Array.isArray(capabilities)) return [];
  return capabilities
    .map((value) => String(value || '').trim())
    .filter(Boolean)
    .slice(0, 32);
};

export const sanitizeCommandName = (value) => String(value || '')
  .trim()
  .replace(/^\/+/, '')
  .toLowerCase()
  .replace(/[^a-z0-9_-]/g, '')
  .slice(0, 64);

export const redactAuditDetails = (details = {}) => Object.fromEntries(
  Object.entries(details).map(([key, value]) => {
    if (/secret|token|key|authorization/i.test(key)) return [key, '[redacted]'];
    return [key, value];
  })
);

export const sanitizeCommandArgs = (args) => {
  if (!Array.isArray(args)) return [];
  return args.slice(0, 12).map((arg) => ({
    name: sanitizeCommandName(arg?.name),
    description: String(arg?.description || '').trim().slice(0, 100),
    type: String(arg?.type || 'string').trim().toLowerCase(),
    required: Boolean(arg?.required)
  })).filter((arg) => arg.name);
};

const booleanCapabilityKeys = [
  'streaming',
  'chatCompletions',
  'responses',
  'runs',
  'runEventsSse',
  'runStop',
  'commands',
  'actions',
  'approvals',
  'sessions',
  'toolProgress',
  'tools',
  'skills',
  'toolsets',
  'memory',
  'sdui',
  // Native last-turn rewind (edit/regenerate). Only bridges that implement
  // POST /sessions/:sessionId/rewind advertise it; legacy manifests default to false.
  'rewind'
];

export const runtimeCapabilitiesForAgent = (agent = {}) => {
  const capabilities = sanitizeCapabilities(agent.capabilities);
  const has = (name) => capabilities.includes(name);
  return sanitizeRuntimeCapabilities({
    streaming: has('chat'),
    chatCompletions: has('chat'),
    responses: has('responses'),
    runs: has('runs'),
    runEventsSse: has('runs'),
    runStop: has('runs'),
    commands: has('commands'),
    actions: has('actions') || has('tools') || has('genui'),
    approvals: has('approvals'),
    sessions: has('sessions'),
    toolProgress: has('thoughts') || has('tools'),
    tools: has('tools'),
    skills: has('skills'),
    toolsets: has('toolsets') || has('tools'),
    memory: has('memory'),
    sdui: has('genui') || has('sdui'),
    rewind: false,
    attachments: {
      files: has('files'),
      images: has('images') || has('vision'),
      vision: has('vision')
    }
  });
};

export const sanitizeRuntimeCapabilities = (runtimeCapabilities = {}) => {
  const source = runtimeCapabilities && typeof runtimeCapabilities === 'object' && !Array.isArray(runtimeCapabilities)
    ? runtimeCapabilities
    : {};
  const sanitized = Object.fromEntries(
    booleanCapabilityKeys.map((key) => [key, Boolean(source[key])])
  );
  const attachments = source.attachments && typeof source.attachments === 'object' && !Array.isArray(source.attachments)
    ? source.attachments
    : {};
  sanitized.attachments = {
    files: Boolean(attachments.files),
    images: Boolean(attachments.images),
    vision: Boolean(attachments.vision)
  };
  sanitized.source = String(source.source || 'manifest').slice(0, 40);
  return sanitized;
};

export const sanitizeAgentCommands = (commands) => {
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

export const defaultCommandsForAgent = (agent) => {
  const base = [
    { name: 'start', description: `Start or reset ${agent.name}`, args: [], scope: ['chat'] },
    { name: 'help', description: `Show ${agent.name} commands`, args: [], scope: ['chat'] },
    { name: 'settings', description: `Open ${agent.name} settings`, args: [], scope: ['chat'] }
  ];
  const byType = {
    hermes: [
      { name: 'status', description: 'Show live Hermes API health', args: [], scope: ['chat', 'tools'] },
      { name: 'tools', description: 'List live Hermes API toolsets', args: [], scope: ['chat', 'tools'] },
      { name: 'skills', description: 'List live Hermes API skills', args: [], scope: ['chat', 'skills'] },
      { name: 'memory', description: 'Show Hermes memory availability', args: [], scope: ['chat', 'memory'] },
      { name: 'summarize', description: 'Ask Hermes to summarize chat context', args: [{ name: 'target', type: 'string', required: false }], scope: ['chat'] }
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

export const commandsForAgent = (agent) => {
  const explicit = sanitizeAgentCommands(agent?.commands);
  return explicit.length > 0 ? explicit : defaultCommandsForAgent(agent);
};

export const normalizeAgentUrl = (value) => {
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

export const sanitizeAgent = (agent) => ({
  agentId: agent.agentId,
  name: agent.name,
  avatarUrl: agent.avatarUrl || '',
  description: agent.description || '',
  endpoint: agent.endpoint,
  type: agent.type || 'hermes',
  status: agent.status || 'connected',
  capabilities: agent.capabilities || [],
  runtimeCapabilities: sanitizeRuntimeCapabilities(agent.runtimeCapabilities || runtimeCapabilitiesForAgent(agent)),
  commands: commandsForAgent(agent),
  streamUrl: agent.streamUrl,
  actionUrl: agent.actionUrl,
  commandUrl: agent.commandUrl,
  validatedAt: agent.validatedAt
});

export const buildAbsoluteAgentUrl = (baseUrl, pathOrUrl) => {
  if (!pathOrUrl) return null;
  try {
    return normalizeAgentUrl(new URL(pathOrUrl).toString());
  } catch (_) {
    return normalizeAgentUrl(new URL(pathOrUrl, `${baseUrl}/`).toString());
  }
};

export function endTextStream(res, text) {
  sendSSE(res, 'TEXT_FRAME', { text });
  res.end();
}

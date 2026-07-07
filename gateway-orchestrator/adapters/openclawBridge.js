import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';

const DEFAULT_RUNTIME_CAPABILITIES = {
  streaming: true,
  chatCompletions: true,
  responses: false,
  runs: false,
  runEventsSse: false,
  runStop: false,
  commands: true,
  actions: true,
  approvals: false,
  sessions: false,
  toolProgress: true,
  tools: true,
  skills: false,
  toolsets: true,
  memory: false,
  sdui: false,
  attachments: { files: false, images: false, vision: false },
  source: 'bridge'
};

const DEFAULT_COMMANDS = [
  { name: 'help', description: 'Show OpenClaw commands', args: [], scope: ['chat'] },
  { name: 'start', description: 'Start or reset OpenClaw', args: [], scope: ['chat'] }
];

export function createOpenclawBridge({
  bridgeKey,
  upstreamUrl,
  upstreamKey,
  requestTimeoutMs = 15000,
  publicBasePath = '/agents/openclaw'
}) {
  return createOpenAICompatibleBridge({
    agentId: 'openclaw',
    name: 'OpenClaw',
    type: 'openclaw',
    description: 'OpenClaw agent connected through the Awwal bridge',
    capabilities: ['chat', 'thoughts', 'systems', 'tools'],
    runtimeCapabilities: DEFAULT_RUNTIME_CAPABILITIES,
    commands: DEFAULT_COMMANDS,
    bridgeKey,
    upstreamUrl,
    upstreamKey,
    requestTimeoutMs,
    publicBasePath,
    model: 'openclaw/default',
    sessionHeaderName: 'x-openclaw-session-key',
    sessionValuePrefix: 'awwal:',
    includeSessionUser: true
  });
}

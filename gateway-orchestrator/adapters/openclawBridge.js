import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';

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

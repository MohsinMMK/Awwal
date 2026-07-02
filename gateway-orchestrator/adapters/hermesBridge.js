import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';

const DEFAULT_COMMANDS = [
  { name: 'start', description: 'Start or reset Hermes', args: [], scope: ['chat'] },
  { name: 'help', description: 'Show Hermes commands', args: [], scope: ['chat'] },
  { name: 'settings', description: 'Open Hermes settings', args: [], scope: ['chat'] },
  { name: 'status', description: 'Show current agent status', args: [], scope: ['chat', 'tools'] },
  { name: 'tools', description: 'List available Hermes tools', args: [], scope: ['chat', 'tools'] },
  { name: 'memory', description: 'Summarize learned context for this chat', args: [], scope: ['chat', 'memory'] },
  { name: 'summarize', description: 'Summarize the current chat or file', args: [{ name: 'target', type: 'string', required: false }], scope: ['chat'] }
];

const DEFAULT_CAPABILITIES = ['chat', 'thoughts', 'tools', 'commands'];

export function createHermesBridge({
  bridgeKey,
  upstreamUrl,
  upstreamKey,
  requestTimeoutMs = 15000,
  publicBasePath = '/agents/hermes'
}) {
  return createOpenAICompatibleBridge({
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Self-learning Hermes agent connected through the Awwal bridge',
    capabilities: DEFAULT_CAPABILITIES,
    commands: DEFAULT_COMMANDS,
    bridgeKey,
    upstreamUrl,
    upstreamKey,
    requestTimeoutMs,
    publicBasePath,
    model: 'hermes-agent',
    sessionHeaderName: 'X-Hermes-Session-Id',
    includeSessionUser: false,
    parseUpstreamEvent(eventName, data, emit) {
      if (eventName === 'hermes.tool.progress') {
        try {
          const payload = JSON.parse(data);
          emit.thought(
            'RUNNING',
            String(payload.tool || payload.name || 'tool'),
            String(payload.detail || payload.message || 'Tool in progress')
          );
        } catch (_) {
          emit.thought('RUNNING', 'tool', data);
        }
        return true;
      }
      return false;
    }
  });
}

import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';
import { db, savePersistentStore } from '../lib/sharedState.js';
import { HermesRpcClient } from './hermesRpcClient.js';
import { HermesNativeRuntime } from './hermesNativeRuntime.js';
import { setBridgeStatus } from '../lib/bridgeStatus.js';

const NATIVE_CAPABILITIES = ['chat', 'thoughts', 'tools', 'commands', 'sessions', 'approvals'];
const NATIVE_RUNTIME_CAPABILITIES = {
  streaming: true,
  chatCompletions: false,
  responses: false,
  runs: true,
  runEventsSse: true,
  runStop: true,
  commands: true,
  actions: true,
  approvals: true,
  sessions: true,
  toolProgress: true,
  tools: true,
  skills: true,
  toolsets: true,
  memory: true,
  // Hermes-native rewind of the last turn (POST /sessions/:sessionId/rewind) for edit/regenerate.
  rewind: true,
  sdui: false,
  attachments: { files: false, images: false, vision: false },
  source: 'native-hermes-rpc'
};

export function createHermesBridge({
  bridgeKey,
  rpcUrl = '',
  rpcToken = '',
  requestTimeoutMs = 15_000,
  publicBasePath = '/agents/hermes'
}) {
  const normalizedRpcUrl = String(rpcUrl || '').trim();
  const normalizedRpcToken = String(rpcToken || '').trim();
  const rpc = normalizedRpcUrl && normalizedRpcToken ? new HermesRpcClient({
    url: normalizedRpcUrl,
    token: normalizedRpcToken,
    requestTimeoutMs
  }) : null;
  if (rpc) {
    // Transitions only: the RPC client reconnects on its own after a close.
    rpc.on('connected', () => setBridgeStatus('hermes', 'connected'));
    rpc.on('disconnected', () => setBridgeStatus('hermes', rpc.closed ? 'disconnected' : 'reconnecting'));
  }
  const nativeRuntime = rpc ? new HermesNativeRuntime({
    rpc,
    bindings: db.hermesSessionBindings,
    persist: savePersistentStore
  }) : null;
  const requireNative = () => {
    if (!nativeRuntime) throw new Error('Native Hermes RPC requires HERMES_RPC_URL and HERMES_RPC_TOKEN.');
    return nativeRuntime;
  };

  const router = createOpenAICompatibleBridge({
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Native Hermes agent connected through the Awwal bridge',
    capabilities: NATIVE_CAPABILITIES,
    runtimeCapabilities: NATIVE_RUNTIME_CAPABILITIES,
    commands: [],
    bridgeKey,
    upstreamUrl: '',
    upstreamKey: '',
    requestTimeoutMs,
    publicBasePath,
    model: 'hermes-agent',
    sessionHeaderName: 'X-Hermes-Session-Id',
    includeSessionUser: false,
    isConfigured: () => Boolean(nativeRuntime),
    async getLiveManifest({ baseManifest }) {
      const catalog = await requireNative().commandCatalog();
      return {
        ...baseManifest,
        runtimeCapabilities: NATIVE_RUNTIME_CAPABILITIES,
        commands: catalog.commands
      };
    },
    async getRunStatus({ runId }) {
      return requireNative().getRunStatus(runId);
    },
    async customStreamHandler(ctx) {
      return requireNative().streamPrompt(ctx);
    },
    async executeAction({ action, payload = {}, sessionId }) {
      return requireNative().executeAction({ action, payload, sessionId });
    },
    async listSessions() {
      return requireNative().listSessions();
    },
    async executeCommand({ command, rawText, body }) {
      return requireNative().executeCommand({
        command,
        rawText,
        sessionId: String(body?.sessionId || 'default')
      });
    },
    async listCommands() {
      const catalog = await requireNative().commandCatalog();
      return { commands: catalog.commands, warning: catalog.warning };
    },
    async completeCommands({ query }) {
      return requireNative().completeCommand({
        text: String(query?.text || ''),
        sessionId: String(query?.sessionId || '')
      });
    },
    async createSession({ body }) {
      const session = await requireNative().createSession({ title: String(body?.title || '') });
      return { success: true, session };
    },
    async activateSession({ sessionId }) {
      return requireNative().activateSession(sessionId);
    },
    async rewindSession({ sessionId, body, requestId }) {
      return requireNative().rewindLastTurn(sessionId, { ...body, requestId });
    },
    async sessionMessages({ sessionId, query }) {
      return requireNative().sessionMessages(sessionId, {
        offset: query?.offset,
        limit: query?.limit
      });
    }
  });
  router.closeNativeRpc = () => {
    const closing = rpc?.close();
    if (rpc) setBridgeStatus('hermes', 'disconnected');
    return closing;
  };
  return router;
}

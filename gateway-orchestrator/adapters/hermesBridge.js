import express from 'express';
import {
  buildManifest,
  fetchWithTimeout,
  isGreetingPrompt,
  parseSseLines,
  requireBridgeAuth,
  sendSSE,
  sseHeaders
} from './awwalAgentContract.js';
import { getOrCreateSessionKey } from './sessionStore.js';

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
  const router = express.Router({ mergeParams: true });
  const normalizedUpstream = String(upstreamUrl || '').replace(/\/+$/, '');

  router.use(requireBridgeAuth(bridgeKey));

  router.get('/manifest', (_req, res) => {
    res.json(buildManifest({
      agentId: 'hermes',
      name: 'Hermes',
      type: 'hermes',
      description: 'Self-learning Hermes agent connected through the Awwal bridge',
      capabilities: DEFAULT_CAPABILITIES,
      commands: DEFAULT_COMMANDS
    }));
  });

  router.get('/stream', async (req, res) => {
    const prompt = String(req.query.prompt || '');
    const sessionId = String(req.query.sessionId || 'default');

    res.writeHead(200, sseHeaders());

    if (isGreetingPrompt(prompt)) {
      sendSSE(res, 'TEXT_FRAME', {
        text: 'Hi, I\'m Hermes. I\'m connected through the Awwal bridge and ready for this chat.'
      });
      res.end();
      return;
    }

    if (!normalizedUpstream || !upstreamKey) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Hermes bridge misconfigured',
        thought: 'Set HERMES_UPSTREAM_URL and HERMES_UPSTREAM_KEY on the gateway host.',
        connector: 'hermes'
      });
      sendSSE(res, 'TEXT_FRAME', { text: 'Hermes bridge is not configured on the server.' });
      res.end();
      return;
    }

    const session = getOrCreateSessionKey('hermes', sessionId);

    try {
      const response = await fetchWithTimeout(
        `${normalizedUpstream}/v1/chat/completions`,
        {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${upstreamKey}`,
            'Content-Type': 'application/json',
            Accept: 'text/event-stream',
            'X-Hermes-Session-Id': session.sessionId
          },
          body: JSON.stringify({
            model: 'hermes-agent',
            messages: [{ role: 'user', content: prompt }],
            stream: true
          })
        },
        requestTimeoutMs
      );

      if (!response.ok || !response.body) {
        const errorText = await response.text().catch(() => '');
        throw new Error(`Hermes upstream returned HTTP ${response.status}. ${errorText}`.trim());
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'RUNNING',
        activity: 'Hermes is working',
        thought: 'Streaming from the Hermes API server.',
        connector: 'hermes'
      });

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let pending = '';
      let emittedText = false;

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        pending += decoder.decode(value, { stream: true });
        const chunks = pending.split('\n\n');
        pending = chunks.pop() || '';
        for (const chunk of chunks) {
          parseSseLines(chunk, (eventName, data) => {
            if (eventName === 'hermes.tool.progress') {
              try {
                const payload = JSON.parse(data);
                sendSSE(res, 'THOUGHT_FRAME', {
                  state: 'RUNNING',
                  activity: String(payload.tool || payload.name || 'tool'),
                  thought: String(payload.detail || payload.message || 'Tool in progress'),
                  connector: 'hermes'
                });
              } catch (_) {
                sendSSE(res, 'THOUGHT_FRAME', {
                  state: 'RUNNING',
                  activity: 'tool',
                  thought: data,
                  connector: 'hermes'
                });
              }
              return;
            }
            try {
              const payload = JSON.parse(data);
              const delta = payload?.choices?.[0]?.delta?.content;
              if (delta) {
                sendSSE(res, 'TEXT_FRAME', { text: delta });
                emittedText = true;
              }
            } catch (_) {
              // ignore malformed chunks
            }
          });
        }
      }

      if (!emittedText) {
        sendSSE(res, 'TEXT_FRAME', { text: 'Hermes completed the request without text output.' });
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'Hermes finished',
        thought: 'Response streamed from the VPS Hermes agent.',
        connector: 'hermes'
      });
      res.end();
    } catch (error) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Hermes stream failed',
        thought: error.message || 'Unable to reach Hermes upstream.',
        connector: 'hermes'
      });
      sendSSE(res, 'TEXT_FRAME', {
        text: `Hermes could not respond: ${error.message || 'unknown error'}`
      });
      res.end();
    }
  });

  router.post('/action', async (req, res) => {
    const { action, payload = {} } = req.body || {};
    res.json({
      success: true,
      text: `Hermes received action "${action}" for ${payload.subject || payload.total || 'this chat'}.`
    });
  });

  router.post('/commands/execute', async (req, res) => {
    const command = String(req.body?.command || '').replace(/^\/+/, '').toLowerCase();
    const rawText = String(req.body?.rawText || '');
    if (command === 'help') {
      return res.json({
        success: true,
        text: DEFAULT_COMMANDS.map((item) => `/${item.name} - ${item.description}`).join('\n')
      });
    }
    if (command === 'start') {
      return res.json({
        success: true,
        text: 'Hermes session reset through the Awwal bridge.',
        prompt: 'Hello'
      });
    }
    return res.json({
      success: true,
      text: `Hermes accepted /${command || 'command'}.`,
      prompt: rawText || `/${command}`
    });
  });

  router.get('/', (_req, res) => {
    res.json({ bridge: 'hermes', basePath: publicBasePath, status: 'ready' });
  });

  return router;
}
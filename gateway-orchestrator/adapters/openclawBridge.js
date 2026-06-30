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
  const router = express.Router({ mergeParams: true });
  const normalizedUpstream = String(upstreamUrl || '').replace(/\/+$/, '');

  router.use(requireBridgeAuth(bridgeKey));

  router.get('/manifest', (_req, res) => {
    res.json(buildManifest({
      agentId: 'openclaw',
      name: 'OpenClaw',
      type: 'openclaw',
      description: 'OpenClaw agent connected through the Awwal bridge',
      capabilities: ['chat', 'thoughts', 'systems', 'tools'],
      commands: DEFAULT_COMMANDS
    }));
  });

  router.get('/stream', async (req, res) => {
    const prompt = String(req.query.prompt || '');
    const sessionId = String(req.query.sessionId || 'default');

    res.writeHead(200, sseHeaders());

    if (isGreetingPrompt(prompt)) {
      sendSSE(res, 'TEXT_FRAME', {
        text: 'Hi, I\'m OpenClaw. I\'m connected through the Awwal bridge and ready for this chat.'
      });
      res.end();
      return;
    }

    if (!normalizedUpstream || !upstreamKey) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'OpenClaw bridge misconfigured',
        thought: 'Set OPENCLAW_UPSTREAM_URL and OPENCLAW_UPSTREAM_KEY on the gateway host.',
        connector: 'openclaw'
      });
      sendSSE(res, 'TEXT_FRAME', { text: 'OpenClaw bridge is not configured on the server.' });
      res.end();
      return;
    }

    const session = getOrCreateSessionKey('openclaw', sessionId);

    try {
      const response = await fetchWithTimeout(
        `${normalizedUpstream}/v1/chat/completions`,
        {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${upstreamKey}`,
            'Content-Type': 'application/json',
            Accept: 'text/event-stream',
            'x-openclaw-session-key': `awwal:${session.sessionId}`
          },
          body: JSON.stringify({
            model: 'openclaw/default',
            user: `awwal:${session.sessionId}`,
            messages: [{ role: 'user', content: prompt }],
            stream: true
          })
        },
        requestTimeoutMs
      );

      if (!response.ok || !response.body) {
        const errorText = await response.text().catch(() => '');
        throw new Error(`OpenClaw upstream returned HTTP ${response.status}. ${errorText}`.trim());
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'RUNNING',
        activity: 'OpenClaw is working',
        thought: 'Streaming from the OpenClaw gateway.',
        connector: 'openclaw'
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
          parseSseLines(chunk, (_eventName, data) => {
            if (data === '[DONE]') return;
            try {
              const payload = JSON.parse(data);
              const delta = payload?.choices?.[0]?.delta?.content;
              const toolCalls = payload?.choices?.[0]?.delta?.tool_calls;
              if (toolCalls?.length) {
                const toolName = toolCalls[0]?.function?.name || 'tool';
                sendSSE(res, 'THOUGHT_FRAME', {
                  state: 'RUNNING',
                  activity: `Running ${toolName}`,
                  thought: 'OpenClaw requested a tool call.',
                  connector: 'openclaw'
                });
              }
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
        sendSSE(res, 'TEXT_FRAME', { text: 'OpenClaw completed the request without text output.' });
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'OpenClaw finished',
        thought: 'Response streamed from the VPS OpenClaw agent.',
        connector: 'openclaw'
      });
      res.end();
    } catch (error) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'OpenClaw stream failed',
        thought: error.message || 'Unable to reach OpenClaw upstream.',
        connector: 'openclaw'
      });
      sendSSE(res, 'TEXT_FRAME', {
        text: `OpenClaw could not respond: ${error.message || 'unknown error'}`
      });
      res.end();
    }
  });

  router.post('/action', async (req, res) => {
    const { action, payload = {} } = req.body || {};
    res.json({
      success: true,
      text: `OpenClaw received action "${action}" for ${payload.subject || payload.total || 'this chat'}.`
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
        text: 'OpenClaw session reset through the Awwal bridge.',
        prompt: 'Hello'
      });
    }
    return res.json({
      success: true,
      text: `OpenClaw accepted /${command || 'command'}.`,
      prompt: rawText || `/${command}`
    });
  });

  router.get('/', (_req, res) => {
    res.json({ bridge: 'openclaw', basePath: publicBasePath, status: 'ready' });
  });

  return router;
}
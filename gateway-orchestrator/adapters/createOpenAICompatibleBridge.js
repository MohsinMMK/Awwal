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

/**
 * Unified factory for OpenAI-compatible agent bridges (Hermes, OpenClaw, future agents).
 *
 * Per-agent behaviour is supplied via `bridgeConfig`:
 *  - parseUpstreamEvent(eventName, data, emit): optional hook for agent-specific SSE
 *    events. `emit` exposes { thought(state, activity, thought), text(content) }.
 *    Return true to suppress default delta parsing for this event.
 *  - sessionHeaderName / sessionValuePrefix: per-agent session header.
 *  - includeSessionUser: whether to add `user` to the upstream request body.
 *
 * Default delta parsing handles `choices[0].delta.content` -> TEXT_FRAME and
 * `choices[0].delta.tool_calls` -> THOUGHT_FRAME (used by OpenClaw), and skips `[DONE]`.
 */
export function createOpenAICompatibleBridge(bridgeConfig) {
  const {
    agentId,
    name,
    type,
    description,
    capabilities,
    commands,
    bridgeKey,
    upstreamUrl,
    upstreamKey,
    requestTimeoutMs = 15000,
    publicBasePath,
    model,
    sessionHeaderName,
    sessionValuePrefix = '',
    includeSessionUser = false,
    parseUpstreamEvent = null,
    runningThought = { activity: `${name} is working`, thought: `Streaming from the ${name} API server.` },
    successThought = { activity: `${name} finished`, thought: `Response streamed from the VPS ${name} agent.` },
    emptyText = `${name} completed the request without text output.`
  } = bridgeConfig;

  const router = express.Router({ mergeParams: true });
  const normalizedUpstream = String(upstreamUrl || '').replace(/\/+$/, '');
  const connector = agentId;

  router.use(requireBridgeAuth(bridgeKey));

  router.get('/manifest', (_req, res) => {
    res.json(buildManifest({ agentId, name, type, description, capabilities, commands }));
  });

  const handleStream = async ({ prompt, sessionId, attachments = [], res }) => {
    res.writeHead(200, sseHeaders());

    if (isGreetingPrompt(prompt)) {
      sendSSE(res, 'TEXT_FRAME', {
        text: `Hi, I'm ${name}. I'm connected through the Awwal bridge and ready for this chat.`
      });
      res.end();
      return;
    }

    if (!normalizedUpstream || !upstreamKey) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: `${name} bridge misconfigured`,
        thought: `Set the ${name.toUpperCase()}_UPSTREAM_URL and ${name.toUpperCase()}_UPSTREAM_KEY on the gateway host.`,
        connector
      });
      sendSSE(res, 'TEXT_FRAME', { text: `${name} bridge is not configured on the server.` });
      res.end();
      return;
    }

    const session = getOrCreateSessionKey(agentId, sessionId);
    const sessionValue = `${sessionValuePrefix}${session.sessionId}`;

    try {
      const response = await fetchWithTimeout(
        `${normalizedUpstream}/v1/chat/completions`,
        {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${upstreamKey}`,
            'Content-Type': 'application/json',
            Accept: 'text/event-stream',
            [sessionHeaderName]: sessionValue
          },
          body: JSON.stringify({
            model,
            ...(includeSessionUser ? { user: sessionValue } : {}),
            messages: [{ role: 'user', content: prompt }],
            ...(attachments.length > 0 ? { metadata: { awwal: { attachments } } } : {}),
            stream: true
          })
        },
        requestTimeoutMs
      );

      if (!response.ok || !response.body) {
        const errorText = await response.text().catch(() => '');
        throw new Error(`${name} upstream returned HTTP ${response.status}. ${errorText}`.trim());
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'RUNNING',
        activity: runningThought.activity,
        thought: runningThought.thought,
        connector
      });

      const emit = {
        thought(state, activity, thought) {
          sendSSE(res, 'THOUGHT_FRAME', { state, activity, thought, connector });
        },
        text(content) {
          sendSSE(res, 'TEXT_FRAME', { text: content });
        }
      };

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
            if (data === '[DONE]') return;
            if (parseUpstreamEvent && parseUpstreamEvent(eventName, data, emit)) return;
            try {
              const payload = JSON.parse(data);
              const delta = payload?.choices?.[0]?.delta;
              const toolCalls = delta?.tool_calls;
              if (toolCalls?.length) {
                const toolName = toolCalls[0]?.function?.name || 'tool';
                emit.thought('RUNNING', `Running ${toolName}`, `${name} requested a tool call.`);
              }
              if (delta?.content) {
                emit.text(delta.content);
                emittedText = true;
              }
            } catch (_) {
              // ignore malformed chunks
            }
          });
        }
      }

      if (!emittedText) {
        sendSSE(res, 'TEXT_FRAME', { text: emptyText });
      }

      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: successThought.activity,
        thought: successThought.thought,
        connector
      });
      res.end();
    } catch (error) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: `${name} stream failed`,
        thought: error.message || `Unable to reach ${name} upstream.`,
        connector
      });
      sendSSE(res, 'TEXT_FRAME', {
        text: `${name} could not respond: ${error.message || 'unknown error'}`
      });
      res.end();
    }
  };

  router.get('/stream', async (req, res) => {
    await handleStream({
      prompt: String(req.query.prompt || ''),
      sessionId: String(req.query.sessionId || 'default'),
      attachments: [],
      res
    });
  });

  router.post('/stream', async (req, res) => {
    await handleStream({
      prompt: String(req.body?.prompt || ''),
      sessionId: String(req.body?.sessionId || 'default'),
      attachments: Array.isArray(req.body?.attachments) ? req.body.attachments : [],
      res
    });
  });

  router.post('/action', async (req, res) => {
    const { action, payload = {} } = req.body || {};
    res.json({
      success: true,
      text: `${name} received action "${action}" for ${payload.subject || payload.total || 'this chat'}.`
    });
  });

  router.post('/commands/execute', async (req, res) => {
    const command = String(req.body?.command || '').replace(/^\/+/, '').toLowerCase();
    const rawText = String(req.body?.rawText || '');
    const helpText = commands.map((item) => `/${item.name} - ${item.description}`).join('\n');
    if (command === 'help') {
      return res.json({ success: true, text: helpText });
    }
    if (command === 'start') {
      return res.json({ success: true, text: `${name} session reset through the Awwal bridge.`, prompt: 'Hello' });
    }
    return res.json({ success: true, text: `${name} accepted /${command || 'command'}.`, prompt: rawText || `/${command}` });
  });

  router.get('/', (_req, res) => {
    res.json({ bridge: agentId, basePath: publicBasePath, status: 'ready' });
  });

  return router;
}

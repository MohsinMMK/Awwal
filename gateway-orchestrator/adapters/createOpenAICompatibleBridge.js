import express from 'express';
import {
  buildManifest,
  fetchWithTimeout,
  parseSseLines,
  requireBridgeAuth,
  sendSSE,
  sseHeaders,
  startSseHeartbeat
} from './awwalAgentContract.js';
import { getOrCreateSessionKey } from './sessionStore.js';
import { redactSecrets } from '../lib/awwalFrameNormalizer.js';
import { sendJsonStatus, sendServiceUnavailable } from '../lib/httpErrors.js';

// Same idempotency-key grammar as the T1 chat clientRequestId.
const REWIND_CLIENT_REQUEST_ID = /^[A-Za-z0-9._:-]{8,128}$/;
const MAX_EXPECTED_MESSAGE_ID_LENGTH = 200;
const REWIND_RETRY_AFTER_SECONDS = 15;

/**
 * Unified factory for OpenAI-compatible agent bridges (Hermes, OpenClaw, future agents).
 *
 * Per-agent behaviour is supplied via `bridgeConfig`:
 *  - parseUpstreamEvent(eventName, data, emit): optional hook for agent-specific SSE
 *    events. `emit` exposes { thought(state, activity, thought), text(content) }.
 *    Return true to suppress default delta parsing for this event.
 *  - customStreamHandler(ctx): optional hook that can fully handle /stream and return true.
 *  - executeAction(ctx): optional hook for bridge /action.
 *  - listSessions(ctx): optional hook for bridge /sessions.
 *  - getLiveManifest(ctx): optional hook for capability-probed manifest fields.
 *  - rewindSession(ctx): optional hook for POST /sessions/:sessionId/rewind (Hermes-native
 *    edit/regenerate). Without it the route answers 501 REWIND_UNSUPPORTED.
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
    runtimeCapabilities = {},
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
    customStreamHandler = null,
    executeCommand = null,
    executeAction = null,
    listSessions = null,
    getLiveManifest = null,
    getRunStatus = null,
    listCommands = null,
    completeCommands = null,
    createSession = null,
    activateSession = null,
    sessionMessages = null,
    rewindSession = null,
    isConfigured = null,
    runningThought = { activity: `${name} is working`, thought: `Streaming from the ${name} API server.` },
    successThought = { activity: `${name} finished`, thought: `Response streamed from the VPS ${name} agent.` },
    emptyText = `${name} completed the request without text output.`
  } = bridgeConfig;

  const router = express.Router({ mergeParams: true });
  const normalizedUpstream = String(upstreamUrl || '').replace(/\/+$/, '');
  const connector = agentId;
  const bridgeConfigured = typeof isConfigured === 'function'
    ? Boolean(isConfigured())
    : Boolean(normalizedUpstream && upstreamKey);

  router.use(requireBridgeAuth(bridgeKey));
  router.use(express.json({ limit: '1mb' }));

  const baseManifest = () => buildManifest({ agentId, name, type, description, capabilities, runtimeCapabilities, commands });

  router.get('/manifest', async (_req, res) => {
    try {
      const live = getLiveManifest ? await getLiveManifest({ baseManifest: baseManifest() }) : null;
      res.json({ ...baseManifest(), ...(live || {}) });
    } catch (error) {
      res.json({
        ...baseManifest(),
        runtimeCapabilities: { ...runtimeCapabilities, source: 'bridge-fallback' },
        statusDetail: 'Live manifest probe failed.'
      });
    }
  });

  router.get('/stream', async (req, res) => {
    const prompt = String(req.query.prompt || '');
    const sessionId = String(req.query.sessionId || 'default');

    res.writeHead(200, sseHeaders());
    startSseHeartbeat(res);

    if (!bridgeConfigured) {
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

    const emit = {
      thought(state, activity, thought, extra = {}) {
        sendSSE(res, 'THOUGHT_FRAME', { state, activity, thought, connector, ...extra });
      },
      text(content, extra = {}) {
        sendSSE(res, 'TEXT_FRAME', { text: content, ...extra });
      },
      action(payload) {
        sendSSE(res, 'ACTION_FRAME', redactSecrets(payload));
      },
      ui(cardId, schema, extra = {}) {
        sendSSE(res, 'UI_FRAME', { cardId, schema, ...extra });
      }
    };

    const controller = new AbortController();
    const abort = () => controller.abort();
    res.once('close', abort);
    if (res.destroyed || res.writableEnded) controller.abort();
    try {
      if (customStreamHandler) {
        const handled = await customStreamHandler({
          req,
          res,
          prompt,
          sessionId,
          session,
          sessionValue,
          emit,
          normalizedUpstream,
          upstreamKey,
          requestTimeoutMs,
          connector,
          name
        });
        if (handled) return;
      }

      const response = await fetchWithTimeout(
        `${normalizedUpstream}/v1/chat/completions`,
        {
          method: 'POST',
          signal: controller.signal,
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
            stream: true
          })
        },
        requestTimeoutMs
      );

      if (!response.ok || !response.body) {
        throw new Error(`${name} upstream returned HTTP ${response.status}.`);
      }

      emit.thought('RUNNING', runningThought.activity, runningThought.thought);

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let pending = '';
      let emittedText = false;

      const processChunk = (chunk) => {
        parseSseLines(chunk, (eventName, data) => {
          if (parseUpstreamEvent && parseUpstreamEvent(eventName, data, emit)) return;
          try {
            const payload = JSON.parse(data);
            const delta = payload?.choices?.[0]?.delta;
            const toolCalls = delta?.tool_calls;
            if (toolCalls?.length) {
              const toolName = toolCalls[0]?.function?.name || 'tool';
              emit.thought('RUNNING', `Running ${toolName}`, `${name} requested a tool call.`, { category: 'tool', toolName });
            }
            if (delta?.content) {
              emit.text(delta.content);
              emittedText = true;
            }
          } catch (error) {
            console.warn(`[Bridge] Invalid upstream SSE JSON agent=${agentId} error=${error?.name || 'Error'}`);
          }
        });
      };
      const disconnect = () => {
        reader.cancel().catch((error) => {
          console.warn(`[Bridge] Reader cancellation failed error=${error?.name || 'Error'}`);
        });
      };
      res.once('close', disconnect);
      try {
        while (!res.destroyed && !res.writableEnded) {
          const { done, value } = await reader.read();
          if (done) break;
          pending += decoder.decode(value, { stream: true });
          const chunks = pending.split(/\r?\n\r?\n/);
          pending = chunks.pop() || '';
          for (const chunk of chunks) processChunk(chunk);
        }
        if (res.destroyed || res.writableEnded) return;
        pending += decoder.decode();
        if (pending.trim()) processChunk(pending);
     } finally {
        res.off('close', disconnect);
        reader.releaseLock();
      }

      if (!emittedText) {
        sendSSE(res, 'TEXT_FRAME', { text: emptyText });
      }

      emit.thought('SUCCESS', successThought.activity, successThought.thought);
      res.end();
    } catch (error) {
      if (res.destroyed || res.writableEnded) return;
      console.error(
        `[Bridge] requestId=${req.awwalRequestId || 'unknown'} stream failed agent=${agentId} error=${error?.name || 'Error'}`
      );
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: `${name} stream failed`,
        thought: `Unable to reach ${name} upstream.`,
        connector,
        code: 'AGENT_STREAM_FAILED',
        requestId: req.awwalRequestId
      });
      sendSSE(res, 'TEXT_FRAME', {
        text: `${name} could not respond. Try again.`,
        code: 'AGENT_STREAM_FAILED',
        requestId: req.awwalRequestId
      });
      res.end();
    } finally {
      res.off('close', abort);
    }
  });

  router.get('/runs/:runId', async (req, res) => {
    if (!getRunStatus) {
      return res.status(501).json({ success: false, error: `${name} does not expose run status.` });
    }
    try {
      const result = await getRunStatus({ runId: String(req.params.runId || '') });
      const httpStatus = Number.isInteger(result?.httpStatus)
        ? result.httpStatus
        : Number.isInteger(result?.status) && result?.body
          ? result.status
          : 200;
      return sendJsonStatus(res, httpStatus, result.body || result, { retryAfterSeconds: result?.retryAfterSeconds });
    } catch (error) {
      const status = Number(error.status) || 502;
      return sendJsonStatus(res, status, {
        success: false,
        error: status === 404 ? 'Run not found.' : `${name} run status is unavailable.`
      }, { retryAfterSeconds: error?.retryAfterSeconds });
    }
  });

  router.post('/action', async (req, res) => {
    const { action, payload = {}, sessionId = 'default' } = req.body || {};
    if (executeAction) {
      try {
        const result = await executeAction({ action, payload, sessionId, body: req.body || {} });
        return sendJsonStatus(res, result.status || 200, result.body || result, { retryAfterSeconds: result?.retryAfterSeconds });
      } catch (error) {
        console.error(
          `[Bridge] requestId=${req.awwalRequestId || 'unknown'} action failed agent=${agentId} action=${action || 'unknown'} error=${error?.name || 'Error'}`
        );
        return res.status(502).json({
          success: false,
          error: `${name} could not process this action.`,
          code: 'ACTION_PROXY_FAILED',
          requestId: req.awwalRequestId
        });
      }
    }
    return res.status(501).json({
      success: false,
      error: `${name} does not expose an action endpoint.`,
      code: 'ACTION_UNSUPPORTED',
      requestId: req.awwalRequestId
    });
  });

  router.post('/commands/execute', async (req, res) => {
    const command = String(req.body?.command || '').replace(/^\/+/, '').toLowerCase();
    const rawText = String(req.body?.rawText || '');
    let availableCommands = commands;
    if (listCommands) {
      try {
        const listed = await listCommands({ query: req.query || {}, body: req.body || {} });
        availableCommands = Array.isArray(listed?.commands) ? listed.commands : availableCommands;
      } catch (_) {
        // Execution reports the live RPC failure through executeCommand below.
      }
    }
    const knownCommand = availableCommands.some((item) => (
      item.name === command || (Array.isArray(item.aliases) && item.aliases.includes(command))
    ));
    if (!knownCommand) {
      return res.status(404).json({ success: false, error: `${name} does not expose /${command || 'command'} through this bridge.` });
    }
    if (executeCommand) {
      try {
        const result = await executeCommand({ command, rawText, body: req.body || {} });
        return sendJsonStatus(res, result.status || 200, result.body || result, { retryAfterSeconds: result?.retryAfterSeconds });
      } catch (error) {
        console.warn(`[Bridge:${agentId}] command failed error=${error?.name || 'Error'}`);
        return res.status(502).json({ success: false, error: `${name} command execution failed.`, code: 'COMMAND_FAILED' });
      }
    }
    const helpText = commands.map((item) => `/${item.name} - ${item.description}`).join('\n');
    if (command === 'help') {
      return res.json({ success: true, text: helpText });
    }
    return res.status(501).json({
      success: false,
      error: `${name} does not execute /${command}.`,
      code: 'COMMAND_UNSUPPORTED',
      requestId: req.awwalRequestId
    });
  });

  router.get('/commands', async (req, res) => {
    if (!listCommands) return res.json({ commands });
    try {
      return res.json(await listCommands({ query: req.query || {} }));
    } catch (error) {
      console.warn(`[Bridge:${agentId}] command catalog failed error=${error?.name || 'Error'}`);
      return res.status(502).json({ success: false, error: `${name} command catalog is unavailable.`, code: 'COMMAND_CATALOG_UNAVAILABLE' });
    }
  });

  router.get('/commands/complete', async (req, res) => {
    if (!completeCommands) return res.json({ items: [], replaceFrom: 1 });
    try {
      return res.json(await completeCommands({ query: req.query || {} }));
    } catch (error) {
      console.warn(`[Bridge:${agentId}] command completion failed error=${error?.name || 'Error'}`);
      return res.status(502).json({ success: false, error: `${name} command completion is unavailable.`, code: 'COMMAND_COMPLETION_UNAVAILABLE' });
    }
  });

  router.get('/sessions', async (req, res) => {
    if (!listSessions) return res.json({ sessions: [] });
    try {
      const result = await listSessions({ query: req.query || {} });
      return res.json(result);
    } catch (error) {
      console.warn(`[Bridge:${agentId}] session list failed error=${error?.name || 'Error'}`);
      return res.status(502).json({ success: false, error: `${name} sessions are unavailable.`, code: 'SESSIONS_UNAVAILABLE' });
    }
  });

  router.post('/sessions', async (req, res) => {
    if (!createSession) return res.status(501).json({ success: false, error: `${name} does not create native sessions.` });
    try {
      const result = await createSession({ body: req.body || {} });
      return res.status(201).json(result);
    } catch (error) {
      console.warn(`[Bridge:${agentId}] session creation failed error=${error?.name || 'Error'}`);
      return res.status(502).json({ success: false, error: `${name} session creation failed.`, code: 'SESSION_CREATE_FAILED' });
    }
  });

  router.post('/sessions/:sessionId/activate', async (req, res) => {
    if (!activateSession) return res.status(501).json({ success: false, error: `${name} does not activate native sessions.` });
    try {
      return res.json(await activateSession({ sessionId: String(req.params.sessionId || ''), body: req.body || {} }));
    } catch (error) {
      const status = Number(error.status) === 404 || Number(error.code) === 4007 ? 404 : 502;
      return sendJsonStatus(res, status, { success: false, error: status === 404 ? 'Session not found.' : `${name} session activation failed.`, code: status === 404 ? 'SESSION_NOT_FOUND' : 'SESSION_ACTIVATION_FAILED' });
    }
  });

  router.get('/sessions/:sessionId/messages', async (req, res) => {
    if (!sessionMessages) return res.status(501).json({ success: false, error: `${name} does not expose native session history.` });
    try {
      return res.json(await sessionMessages({ sessionId: String(req.params.sessionId || ''), query: req.query || {} }));
    } catch (error) {
      const status = Number(error.status) === 404 || Number(error.code) === 4007 ? 404 : 502;
      return sendJsonStatus(res, status, { success: false, error: status === 404 ? 'Session not found.' : `${name} session history is unavailable.`, code: status === 404 ? 'SESSION_NOT_FOUND' : 'SESSION_HISTORY_UNAVAILABLE' });
    }
  });

  router.post('/sessions/:sessionId/rewind', async (req, res) => {
    const requestId = req.awwalRequestId;
    const fail = (status, code, error) => sendJsonStatus(res, status, {
      success: false,
      error,
      code,
      ...(requestId ? { requestId } : {})
    });
    if (!rewindSession) {
      return fail(501, 'REWIND_UNSUPPORTED', `${name} can't replace messages in this conversation.`);
    }
    const body = req.body && typeof req.body === 'object' && !Array.isArray(req.body) ? req.body : null;
    const sessionId = String(req.params.sessionId || '').trim();
    if (!body || !sessionId) {
      return fail(400, 'INVALID_REQUEST', 'The rewind request is missing required fields.');
    }
    // `turns` defaults to 1 when omitted (kotlinx.serialization drops default values);
    // anything other than exactly 1 is rejected: only the last turn can be rewound.
    if (body.turns !== undefined && body.turns !== 1) {
      return fail(400, 'INVALID_TURNS', 'Only the last turn can be rewound.');
    }
    const expectedLastUserMessageId = body.expectedLastUserMessageId;
    const clientRequestId = body.clientRequestId;
    if (
      typeof expectedLastUserMessageId !== 'string' ||
      !expectedLastUserMessageId.trim() ||
      expectedLastUserMessageId.length > MAX_EXPECTED_MESSAGE_ID_LENGTH ||
      typeof clientRequestId !== 'string' ||
      !REWIND_CLIENT_REQUEST_ID.test(clientRequestId)
    ) {
      return fail(400, 'INVALID_REQUEST', 'The rewind request is missing required fields.');
    }
    try {
      const result = await rewindSession({
        sessionId,
        body: { turns: 1, expectedLastUserMessageId, clientRequestId },
        requestId
      });
      return res.status(200).json(result);
    } catch (error) {
      const status = Number(error?.status);
      const code = typeof error?.code === 'string' && /^[A-Z_]+$/.test(error.code) ? error.code : '';
      if (!code || !Number.isInteger(status) || status < 400 || status > 599) {
        console.warn(`[Bridge:${agentId}] requestId=${requestId || 'unknown'} rewind failed error=${error?.name || 'Error'}`);
        return fail(502, 'REWIND_FAILED', `${name} could not update this conversation. Nothing is known to have changed.`);
      }
      if (status === 503) {
        return sendServiceUnavailable(res, {
          error: String(error.message || `${name} conversation history is temporarily unavailable.`),
          code,
          retryAfterSeconds: error.retryAfterSeconds ?? REWIND_RETRY_AFTER_SECONDS,
          requestId
        });
      }
      return fail(status, code, String(error.message || `${name} could not update this conversation.`));
    }
  });

  router.get('/', (_req, res) => {
    res.json({ bridge: agentId, basePath: publicBasePath, status: 'ready' });
  });

  return router;
}

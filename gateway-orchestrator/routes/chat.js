import { requirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { chatStreamRateLimiter } from '../middleware/rateLimit.js';
import { db } from '../lib/sharedState.js';
import { config } from '../config.js';
import { fetchAgentRunStatus, seedDevAgents, touchSession, proxyAgentStream } from '../lib/agentRegistry.js';
import { attachmentStore } from '../lib/attachmentStore.js';
import { attachmentPrincipalId } from './attachments.js';
import { sseHeaders } from '../adapters/awwalAgentContract.js';
import { fetchWithTimeout } from '../lib/helpers.js';
import { proxyStatus, sendJsonStatus } from '../lib/httpErrors.js';
import {
  CLIENT_REQUEST_ID_PATTERN,
  LAST_EVENT_ID_PATTERN_SOURCE,
  parseLastEventId,
  streamRuns
} from '../lib/streamRuns.js';
import { PluginRejectedError, getPluginHost } from '../lib/pluginHost.js';

const CONFLICT_ERROR = 'This request id was already used for a different message.';

const sendResumeStatus = (res, status) => {
  // RFC 9110 §15.3.5: 204 has no content. WHATWG SSE: 204 tells the client to stop reconnecting.
  res.setHeader('Awwal-Resume-Status', status);
  res.setHeader('Cache-Control', 'no-store');
  res.status(204).end();
};

const sendStreamError = (req, res, httpStatus, code, error) => {
  res.setHeader('Cache-Control', 'no-store');
  return sendJsonStatus(res, httpStatus, { success: false, error, code, requestId: req.awwalRequestId });
};

const openStream = (res, run, afterSeq) => {
  res.writeHead(200, { ...sseHeaders(), 'Awwal-Stream-Id': run.streamId });
  streamRuns.attach(run, res, { afterSeq });
};

const failRun = (run, frames, errorCode = null) => {
  for (const [type, payload] of frames) streamRuns.appendFrame(run, type, payload);
  streamRuns.finish(run, { outcome: 'failed', error: errorCode });
};

/**
 * Shared GET/POST handler. `input` = { prompt, agentId, sessionId, attachmentIds,
 * clientRequestId, method }. Resume and idempotent-retry rules are a frozen
 * contract with the phone; test/stream-resumption.test.js covers it.
 */
async function handleChatStream(req, res, input) {
  const { prompt, agentId, sessionId, attachmentIds, clientRequestId, method } = input;
  const principalId = attachmentPrincipalId(req);
  if (clientRequestId !== null && !CLIENT_REQUEST_ID_PATTERN.test(clientRequestId)) {
    return sendStreamError(req, res, 400, 'CLIENT_REQUEST_ID_INVALID', 'clientRequestId must match ^[A-Za-z0-9._:-]{8,128}$.');
  }
  const fingerprint = streamRuns.fingerprint({ agentId, prompt, attachmentIds });
  const conflict = (stored) => Boolean(clientRequestId && stored?.requestFingerprint && stored.requestFingerprint !== fingerprint);

  const lastEventIdHeader = req.get('last-event-id');
  if (lastEventIdHeader !== undefined) {
    const parsed = parseLastEventId(lastEventIdHeader);
    if (!parsed) {
      return sendStreamError(req, res, 400, 'LAST_EVENT_ID_INVALID', `Last-Event-ID must match ${LAST_EVENT_ID_PATTERN_SOURCE}.`);
    }
    const run = streamRuns.get({ principalId, streamId: parsed.streamId });
    if (!run) {
      const tombstone = streamRuns.getTombstone({ principalId, streamId: parsed.streamId });
      if (!tombstone || (clientRequestId && tombstone.clientRequestId !== clientRequestId)) {
        return sendResumeStatus(res, 'unknown');
      }
      if (conflict(tombstone)) return sendStreamError(req, res, 422, 'CLIENT_REQUEST_ID_CONFLICT', CONFLICT_ERROR);
      return sendResumeStatus(res, 'expired');
    }
    if (clientRequestId && run.clientRequestId !== clientRequestId) return sendResumeStatus(res, 'unknown');
    if (conflict(run)) return sendStreamError(req, res, 422, 'CLIENT_REQUEST_ID_CONFLICT', CONFLICT_ERROR);
    if (parsed.seq < run.firstRetainedSeq - 1) return sendResumeStatus(res, 'gap');
    if (run.terminal && parsed.seq >= run.lastSeq) return sendResumeStatus(res, 'complete');
    if (parsed.seq > run.lastSeq) return sendResumeStatus(res, 'unknown');
    if (!streamRuns.canAttach(run)) {
      return sendStreamError(req, res, 409, 'STREAM_SUBSCRIBERS_EXCEEDED', 'Too many readers are attached to this stream.');
    }
    console.log(`[Gateway] requestId=${req.awwalRequestId} stream resumed stream=${run.streamId} afterSeq=${parsed.seq}`);
    return openStream(res, run, parsed.seq);
  }

  if (clientRequestId) {
    const retained = streamRuns.getByClientRequestId({ principalId, clientRequestId });
    if (retained) {
      if (conflict(retained)) return sendStreamError(req, res, 422, 'CLIENT_REQUEST_ID_CONFLICT', CONFLICT_ERROR);
      if (!streamRuns.canAttach(retained)) {
        return sendStreamError(req, res, 409, 'STREAM_SUBSCRIBERS_EXCEEDED', 'Too many readers are attached to this stream.');
      }
      // A replay from seq 0 needs every frame; once the bounds dropped the oldest ones, a 200 would
      // silently lose the start of the answer, so report the gap and let the client reconcile.
      if (retained.firstRetainedSeq > 1) return sendResumeStatus(res, 'gap');
      console.log(`[Gateway] requestId=${req.awwalRequestId} idempotent replay stream=${retained.streamId}`);
      return openStream(res, retained, 0);
    }
    const tombstone = streamRuns.getTombstoneByClientRequestId({ principalId, clientRequestId });
    if (tombstone) {
      if (conflict(tombstone)) return sendStreamError(req, res, 422, 'CLIENT_REQUEST_ID_CONFLICT', CONFLICT_ERROR);
      return sendResumeStatus(res, 'expired');
    }
  }

  const run = streamRuns.create({
    principalId,
    clientRequestId,
    agentId,
    sessionId,
    requestId: req.awwalRequestId,
    requestFingerprint: fingerprint
  });
  openStream(res, run, 0);

  seedDevAgents();
  const agent = db.agents.get(agentId);
  if (method === 'GET') {
    touchSession({ agentId, sessionId, title: agent?.name || agentId, summary: prompt });
  }
  if (!agent) {
    return failRun(run, [
      ['THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent connection missing',
        thought: method === 'GET'
          ? `No connected agent exists for agentId "${agentId}". Connect an agent in the app first.`
          : `No connected agent exists for agentId "${agentId}".`,
        connector: 'hermes_gateway'
      }],
      ['TEXT_FRAME', {
        text: method === 'GET'
          ? 'No connected agent is available for this chat. Connect an Awwal-compatible agent with endpoint + API key first.'
          : 'No connected agent is available for this chat.'
      }]
    ], 'AGENT_NOT_FOUND');
  }
  if (method === 'POST') {
    const resolved = attachmentStore.resolveFor({
      ids: attachmentIds,
      principalId,
      agentId,
      sessionId,
      ttlMs: config.attachmentUpload.ttlMs
    });
    if (attachmentIds.length !== resolved.length) {
      return failRun(run, [
        ['THOUGHT_FRAME', {
          state: 'FAILED',
          activity: 'Attachment reference rejected',
          thought: 'One or more attachment references were not found or expired.',
          connector: 'hermes_gateway'
        }],
        ['TEXT_FRAME', { text: 'Attachment upload reference is missing or expired. Re-upload and try again.' }]
      ], 'ATTACHMENT_REJECTED');
    }
    if (resolved.length > 0) {
      return failRun(run, [
        ['THOUGHT_FRAME', {
          state: 'FAILED',
          activity: 'Attachment streaming unsupported',
          thought: 'Gateway upload exists, but live Hermes attachment streaming is not enabled for this build.',
          connector: 'hermes_gateway',
          category: 'attachment'
        }],
        ['TEXT_FRAME', { text: 'Awwal uploaded the file but cannot pass it to the connected agent yet. Text-only chat is still available.' }]
      ], 'ATTACHMENT_UNSUPPORTED');
    }
    touchSession({ agentId, sessionId, title: agent.name || agentId, summary: prompt });
  }
  let outboundPrompt = prompt;
  try {
    const filtered = await getPluginHost().beforeAgentRequest({
      kind: 'chat',
      agentId,
      agentName: agent.name || agentId,
      sessionId,
      prompt,
      requestId: req.awwalRequestId,
      streamId: run.streamId,
      principalType: req.awwalAuth?.type === 'device' ? 'device' : 'operator'
    });
    outboundPrompt = filtered.prompt;
    for (const notice of filtered.notices) {
      streamRuns.appendFrame(run, 'THOUGHT_FRAME', {
        state: 'RUNNING',
        category: 'plugin',
        activity: notice.activity,
        thought: notice.thought,
        plugin: notice.plugin
      });
    }
  } catch (error) {
    if (!(error instanceof PluginRejectedError)) throw error;
    console.warn(`[Gateway] requestId=${req.awwalRequestId} plugin rejected stream plugin=${error.plugin} reason=${error.reason}`);
    return failRun(run, [
      ['THOUGHT_FRAME', {
        state: 'FAILED',
        category: 'plugin',
        code: 'PLUGIN_REJECTED',
        activity: 'Message blocked by gateway policy',
        thought: 'A gateway plugin could not process this message, so it was not sent.',
        connector: 'hermes_gateway'
      }],
      ['TEXT_FRAME', { text: 'Awwal Gateway blocked this message because a gateway policy plugin could not process it.' }]
    ], 'PLUGIN_REJECTED');
  }
  if (run.terminal) return undefined;
  console.log(
    `[Gateway] requestId=${req.awwalRequestId} stream started stream=${run.streamId} agent=${agentId} session=${sessionId} promptBytes=${Buffer.byteLength(String(prompt))}`
  );
  try {
    await proxyAgentStream({
      agent,
      prompt: outboundPrompt,
      sessionId,
      signal: run.signal,
      onFrame: (frame) => streamRuns.append(run, frame)
    });
    streamRuns.finish(run);
  } catch (error) {
    if (run.terminal) return undefined;
    console.error(
      `[Gateway] requestId=${req.awwalRequestId} stream proxy failed agent=${agentId} error=${error?.name || 'Error'}`
    );
    failRun(run, [
      ['THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent stream failed',
        thought: 'The selected connected agent could not stream a response.',
        connector: 'hermes_gateway',
        code: 'AGENT_STREAM_FAILED',
        requestId: req.awwalRequestId
      }],
      ['TEXT_FRAME', { text: 'The selected agent could not respond. Try again.' }]
    ], 'AGENT_STREAM_FAILED');
  }
  return undefined;
}

const optionalId = (value) => {
  if (value === undefined || value === null || value === '') return null;
  return String(value);
};

export function registerChatRoutes(app) {
  const requireChatWrite = requirePhoneScope('chat:write');
  // Stream endpoint routes client prompts to the selected connected external agent.
  app.get('/api/chat/stream', requireChatWrite, chatStreamRateLimiter, (req, res) => handleChatStream(req, res, {
    prompt: String(req.query.prompt || 'book a flight'),
    agentId: String(req.query.agentId || 'hermes'),
    sessionId: String(req.query.sessionId || 'default'),
    attachmentIds: [],
    clientRequestId: optionalId(req.query.clientRequestId),
    method: 'GET'
  }));

  app.post('/api/chat/stream', requireChatWrite, chatStreamRateLimiter, (req, res) => {
    const { prompt = '', agentId = 'hermes', sessionId = 'default', attachments = [], clientRequestId } = req.body || {};
    return handleChatStream(req, res, {
      prompt: String(prompt ?? ''),
      agentId: String(agentId || 'hermes'),
      sessionId: String(sessionId || 'default'),
      attachmentIds: Array.isArray(attachments) ? attachments.map(String) : [],
      clientRequestId: optionalId(clientRequestId),
      method: 'POST'
    });
  });

  app.get('/api/chat/streams/:streamId', requireChatWrite, (req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    const run = streamRuns.get({ principalId: attachmentPrincipalId(req), streamId: req.params.streamId });
    if (!run) {
      return res.status(404).json({
        success: false,
        error: 'Stream not found.',
        code: 'STREAM_NOT_FOUND',
        requestId: req.awwalRequestId
      });
    }
    return res.json(streamRuns.describe(run));
  });

  app.get('/api/chat/runs/:runId', requireChatWrite, async (req, res) => {
    const runId = String(req.params.runId || '');
    const agentId = String(req.query.agentId || 'hermes');
    if (!/^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$/.test(runId)) {
      return res.status(400).json({ success: false, error: 'Invalid run id.' });
    }
    seedDevAgents();
    const agent = db.agents.get(agentId);
    if (!agent) return res.status(404).json({ success: false, error: 'Agent not found.' });
    try {
      const result = await fetchAgentRunStatus({ agent, runId });
      return sendJsonStatus(res, result.status, result.body, { retryAfterSeconds: result.retryAfterSeconds ?? undefined });
    } catch (error) {
      console.error('[Gateway] Agent run status proxy failed:', error);
      return res.status(502).json({ success: false, error: 'Run status is unavailable.' });
    }
  });

  // Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
  app.post('/api/chat/action', requireChatWrite, async (req, res) => {
    const {
      agentId = 'hermes',
      sessionId = 'default',
      action,
      payload = {}
    } = req.body || {};
    const normalizedAction = String(action || '').trim();
    if (!normalizedAction || normalizedAction.length > 128) {
      return res.status(400).json({
        success: false,
        error: 'A valid action is required.',
        code: 'ACTION_INVALID',
        requestId: req.awwalRequestId
      });
    }
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
      return res.status(400).json({
        success: false,
        error: 'Action payload must be an object.',
        code: 'ACTION_PAYLOAD_INVALID',
        requestId: req.awwalRequestId
      });
    }
    console.log(
      `[Gateway] requestId=${req.awwalRequestId} action received action=${normalizedAction} agent=${agentId} session=${sessionId}`
    );

    seedDevAgents();
    const agent = db.agents.get(agentId);
    touchSession({
      agentId,
      sessionId,
      title: agent?.name || agentId,
      summary: normalizedAction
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
          body: JSON.stringify({ action: normalizedAction, payload, sessionId })
        });
        const text = await response.text();
        if (!response.ok) {
          console.warn(
            `[Gateway] requestId=${req.awwalRequestId} action upstream rejected action=${normalizedAction} agent=${agentId} status=${response.status}`
          );
          return res.status(502).json({
            success: false,
            error: 'The connected agent could not process this action.',
            code: 'ACTION_UPSTREAM_REJECTED',
            requestId: req.awwalRequestId
          });
        }
        proxyStatus(res, response).type(response.headers.get('content-type') || 'application/json').send(text);
        return;
      } catch (error) {
        console.error(
          `[Gateway] requestId=${req.awwalRequestId} action proxy failed action=${normalizedAction} agent=${agentId} error=${error?.name || 'Error'}`
        );
        res.status(502).json({
          success: false,
          error: 'The selected connected agent could not process this action.',
          code: 'ACTION_PROXY_FAILED',
          requestId: req.awwalRequestId
        });
        return;
      }
    }

    if (!agent) {
      res.status(404).json({
        success: false,
        error: `No connected agent exists for agentId "${agentId}".`,
        code: 'AGENT_NOT_FOUND',
        requestId: req.awwalRequestId
      });
      return;
    }

    return res.status(501).json({
      success: false,
      error: 'The connected agent does not expose an action endpoint.',
      code: 'ACTION_UNSUPPORTED',
      requestId: req.awwalRequestId
    });
  });
}

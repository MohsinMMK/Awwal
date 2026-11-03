import { requirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { chatStreamRateLimiter } from '../middleware/rateLimit.js';
import { db } from '../lib/sharedState.js';
import { config } from '../config.js';
import { fetchAgentRunStatus, seedDevAgents, touchSession, proxyAgentStream } from '../lib/agentRegistry.js';
import { attachmentStore } from '../lib/attachmentStore.js';
import { attachmentPrincipalId } from './attachments.js';
import { sendSSE, sseHeaders, startSseHeartbeat } from '../adapters/awwalAgentContract.js';
import { endTextStream, fetchWithTimeout } from '../lib/helpers.js';
import { proxyStatus, sendJsonStatus } from '../lib/httpErrors.js';

export function registerChatRoutes(app) {
  const requireChatWrite = requirePhoneScope('chat:write');
  // Stream endpoint routes client prompts to the selected connected external agent.
  app.get('/api/chat/stream', requireChatWrite, chatStreamRateLimiter, async (req, res) => {
    const prompt = req.query.prompt || 'book a flight';
    const agentId = req.query.agentId || 'hermes';
    const sessionId = req.query.sessionId || 'default';

    res.writeHead(200, sseHeaders());
    startSseHeartbeat(res);

    seedDevAgents();
    const agent = db.agents.get(agentId);
    touchSession({
      agentId,
      sessionId,
      title: agent?.name || agentId,
      summary: prompt
    });
    console.log(
      `[Gateway] requestId=${req.awwalRequestId} stream started agent=${agentId} session=${sessionId} promptBytes=${Buffer.byteLength(String(prompt))}`
    );

    if (!agent) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent connection missing',
        thought: `No connected agent exists for agentId "${agentId}". Connect an agent in the app first.`,
        connector: 'hermes_gateway'
      });
      endTextStream(res, 'No connected agent is available for this chat. Connect an Awwal-compatible agent with endpoint + API key first.');
      return;
    }

    try {
      await proxyAgentStream({ agent, prompt, sessionId, res });
    } catch (error) {
      console.error(
        `[Gateway] requestId=${req.awwalRequestId} stream proxy failed agent=${agentId} error=${error?.name || 'Error'}`
      );
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent stream failed',
        thought: 'The selected connected agent could not stream a response.',
        connector: 'hermes_gateway',
        code: 'AGENT_STREAM_FAILED',
        requestId: req.awwalRequestId
      });
      endTextStream(res, 'The selected agent could not respond. Try again.');
    }
  });

  app.post('/api/chat/stream', requireChatWrite, chatStreamRateLimiter, async (req, res) => {
    const { prompt = '', agentId = 'hermes', sessionId = 'default', attachments = [] } = req.body || {};
    res.writeHead(200, sseHeaders());
    startSseHeartbeat(res);
    seedDevAgents();
    const agent = db.agents.get(agentId);
    if (!agent) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent connection missing',
        thought: `No connected agent exists for agentId "${agentId}".`,
        connector: 'hermes_gateway'
      });
      endTextStream(res, 'No connected agent is available for this chat.');
      return;
    }
    const attachmentIds = Array.isArray(attachments) ? attachments.map(String) : [];
    const resolved = attachmentStore.resolveFor({
      ids: attachmentIds,
      principalId: attachmentPrincipalId(req),
      agentId,
      sessionId,
      ttlMs: config.attachmentUpload.ttlMs
    });
    if (attachmentIds.length !== resolved.length) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Attachment reference rejected',
        thought: 'One or more attachment references were not found or expired.',
        connector: 'hermes_gateway'
      });
      endTextStream(res, 'Attachment upload reference is missing or expired. Re-upload and try again.');
      return;
    }
    if (resolved.length > 0) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Attachment streaming unsupported',
        thought: 'Gateway upload exists, but live Hermes attachment streaming is not enabled for this build.',
        connector: 'hermes_gateway',
        category: 'attachment'
      });
      endTextStream(res, 'Awwal uploaded the file but cannot pass it to the connected agent yet. Text-only chat is still available.');
      return;
    }
    touchSession({ agentId, sessionId, title: agent.name || agentId, summary: prompt });
    console.log(
      `[Gateway] requestId=${req.awwalRequestId} stream started agent=${agentId} session=${sessionId} promptBytes=${Buffer.byteLength(String(prompt))}`
    );
    try {
      await proxyAgentStream({ agent, prompt, sessionId, res });
    } catch (error) {
      console.error(
        `[Gateway] requestId=${req.awwalRequestId} stream proxy failed agent=${agentId} error=${error?.name || 'Error'}`
      );
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent stream failed',
        thought: 'The selected connected agent could not stream a response.',
        connector: 'hermes_gateway',
        code: 'AGENT_STREAM_FAILED',
        requestId: req.awwalRequestId
      });
      endTextStream(res, 'The selected agent could not respond. Try again.');
    }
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

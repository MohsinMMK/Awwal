import crypto from 'node:crypto';
import { requireOperatorAuth, requireOwnerAuth, requirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { requireTrustedOrigin } from '../middleware/requireTrustedOrigin.js';
import { db, recordAuditEvent, savePersistentStore } from '../lib/sharedState.js';
import { redactSecretKeys } from '../lib/awwalFrameNormalizer.js';
import { proxyStatus, sendJsonStatus, sendProxiedJson } from '../lib/httpErrors.js';
import { PluginRejectedError, getPluginHost } from '../lib/pluginHost.js';
import {
  seedDevAgents,
  validateAgentManifest,
  upsertAgent,
  upsertDefaultSession,
  touchSession,
  createPairingToken,
  publicPairingToken
} from '../lib/agentRegistry.js';
import {
  sanitizeAgent,
  sanitizeCapabilities,
  sanitizeCommandName,
  sanitizeRuntimeCapabilities,
  runtimeCapabilitiesForAgent,
  fetchWithTimeout
} from '../lib/helpers.js';

export function registerAgentRoutes(app) {
  const requireAgentsRead = requirePhoneScope('agents:read');
  const requireAgentsExecute = requirePhoneScope('agents:execute');
  const proxyAgentJson = async (agent, path, options = {}) => {
    const response = await fetchWithTimeout(`${String(agent.endpoint).replace(/\/+$/, '')}${path}`, {
      method: options.method || 'GET',
      headers: {
        Authorization: `Bearer ${agent.apiKey}`,
        Accept: 'application/json',
        ...(options.requestId ? { 'X-Request-Id': options.requestId } : {}),
        ...(options.body !== undefined ? { 'Content-Type': 'application/json' } : {})
      },
      ...(options.body !== undefined ? { body: JSON.stringify(options.body) } : {})
    });
    let payload = {};
    try { payload = await response.json(); } catch (_) { payload = {}; }
    return { response, payload: redactSecretKeys(payload) };
  };

  app.get('/api/agents', requireAgentsRead, (_req, res) => {
    seedDevAgents();
    res.json({
      agents: Array.from(db.agents.values()).map(sanitizeAgent)
    });
  });

  app.get('/api/audit/events', requireOwnerAuth, (req, res) => {
    const limit = Math.min(Math.max(Number(req.query.limit) || 50, 1), 250);
    res.json({ events: db.auditEvents.slice(0, limit) });
  });

  app.post('/api/agents/connect', requireTrustedOrigin, requireOperatorAuth, async (req, res) => {
    const { name, endpoint, apiKey } = req.body || {};
    try {
      const agent = await validateAgentManifest({
        endpoint,
        apiKey,
        displayName: name
      });
      const sanitized = upsertAgent(agent);
      recordAuditEvent('agent.connected', {
        agentId: sanitized.agentId,
        name: sanitized.name,
        type: sanitized.type,
        endpoint: sanitized.endpoint
      }, req);
      res.status(201).json({ success: true, agent: sanitized });
    } catch (error) {
      console.error(`[Agents] Connection failed error=${error?.name || 'Error'}`);
      res.status(400).json({
        success: false,
        error: 'Unable to validate or connect the agent.',
        code: 'AGENT_CONNECTION_FAILED',
        requestId: req.awwalRequestId
      });
    }
  });

  // Owner phones (devices holding `owner:manage`) may remove agents, matching the
  // trust level already required for device management. The trusted-origin check
  // stays: native clients send no Origin header, while it still blocks cross-site
  // browser requests against an operator session.
  app.delete('/api/agents/:agentId', requireTrustedOrigin, requireOwnerAuth, (req, res) => {
    seedDevAgents();
    const deleted = db.agents.delete(req.params.agentId);
    if (deleted) {
      const auth = req.awwalAuth || {};
      recordAuditEvent('agent.deleted', {
        agentId: req.params.agentId,
        actorType: auth.type || 'unknown',
        ...(auth.type === 'device' ? { deviceId: auth.deviceId } : {})
      }, req);
      savePersistentStore();
    }
    res.json({ success: deleted });
  });

  app.get('/api/agents/:agentId/sessions', requireAgentsRead, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    const localSessions = Array.from(db.sessions.values()).filter((session) => session.agentId === req.params.agentId);
    if (agent?.endpoint && agent?.apiKey) {
      try {
        const response = await fetchWithTimeout(`${String(agent.endpoint).replace(/\/+$/, '')}/sessions`, {
          headers: {
            Authorization: `Bearer ${agent.apiKey}`,
            Accept: 'application/json'
          }
        });
        if (response.ok) {
          const payload = await response.json();
          const liveSessions = Array.isArray(payload?.sessions) ? payload.sessions : [];
          return res.json({
            sessions: liveSessions.map((session) => ({
              agentId: agent.agentId,
              sessionId: String(session.sessionId || session.session_id || session.id || 'default'),
              title: String(session.title || session.name || agent.name),
              summary: String(session.summary || session.description || ''),
              status: String(session.status || 'active'),
              source: String(session.source || 'gateway'),
              ...(session.parentSessionId || session.parent_session_id
                ? { parentSessionId: String(session.parentSessionId || session.parent_session_id) }
                : {}),
              messageCount: Number(session.messageCount || session.message_count) || 0,
              ...(session.createdAt || session.created_at ? { createdAt: session.createdAt || session.created_at } : {}),
              ...(session.lastActivityAt || session.updated_at || session.last_activity_at
                ? { lastActivityAt: session.lastActivityAt || session.updated_at || session.last_activity_at }
                : {}),
              isRemote: session.isRemote !== false,
              canDelete: Boolean(session.canDelete)
            }))
          });
        }
      } catch (_) {
        // Fall back to local session cache when agent session sync is unavailable.
      }
    }
    res.json({ sessions: localSessions });
  });

  app.post('/api/agents/:agentId/sessions', requireTrustedOrigin, requireAgentsExecute, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent?.endpoint || !agent?.apiKey) return res.status(404).json({ success: false, error: 'Agent not found.' });
    try {
      const { response, payload } = await proxyAgentJson(agent, '/sessions', {
        method: 'POST',
        body: { title: String(req.body?.title || '') }
      });
      return sendProxiedJson(res, response, payload);
    } catch (error) {
      return res.status(502).json({ success: false, error: `${agent.name} session creation is unavailable.` });
    }
  });

  app.post('/api/agents/:agentId/sessions/:sessionId/activate', requireTrustedOrigin, requireAgentsExecute, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent?.endpoint || !agent?.apiKey) return res.status(404).json({ success: false, error: 'Agent not found.' });
    try {
      const path = `/sessions/${encodeURIComponent(String(req.params.sessionId || ''))}/activate`;
      const { response, payload } = await proxyAgentJson(agent, path, { method: 'POST', body: {} });
      return sendProxiedJson(res, response, payload);
    } catch (_) {
      return res.status(502).json({ success: false, error: `${agent.name} session activation is unavailable.` });
    }
  });

  // Hermes-native rewind of the last turn (edit last message / regenerate). Carries no
  // message text: only the opaque remote id precondition and an idempotency key.
  app.post('/api/agents/:agentId/sessions/:sessionId/rewind', requireTrustedOrigin, requireAgentsExecute, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent?.endpoint || !agent?.apiKey) {
      return res.status(404).json({ success: false, error: 'Agent not found.', code: 'AGENT_NOT_FOUND' });
    }
    const body = req.body && typeof req.body === 'object' && !Array.isArray(req.body) ? req.body : {};
    const sessionId = String(req.params.sessionId || '');
    try {
      const path = `/sessions/${encodeURIComponent(sessionId)}/rewind`;
      const { response, payload } = await proxyAgentJson(agent, path, {
        method: 'POST',
        requestId: req.awwalRequestId,
        body: {
          turns: body.turns,
          expectedLastUserMessageId: body.expectedLastUserMessageId,
          clientRequestId: body.clientRequestId
        }
      });
      if ([404, 405].includes(response.status) && !payload?.code) {
        // An agent endpoint that predates the route answers a bare 404/405.
        return res.status(501).json({
          success: false,
          error: `${agent.name} can't replace messages in this conversation.`,
          code: 'REWIND_UNSUPPORTED',
          requestId: req.awwalRequestId
        });
      }
      if (response.ok) {
        recordAuditEvent('agent.session.rewound', { agentId: agent.agentId, sessionId, rewoundTurns: 1 }, req);
      }
      return sendProxiedJson(res, response, payload);
    } catch (_) {
      return res.status(502).json({
        success: false,
        error: `${agent.name} conversation update is unavailable.`,
        code: 'REWIND_FAILED',
        requestId: req.awwalRequestId
      });
    }
  });

  app.get('/api/agents/:agentId/sessions/:sessionId/messages', requireAgentsRead, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent?.endpoint || !agent?.apiKey) return res.status(404).json({ success: false, error: 'Agent not found.' });
    const query = new URLSearchParams({
      offset: String(Math.max(0, Number(req.query.offset) || 0)),
      limit: String(Math.min(200, Math.max(1, Number(req.query.limit) || 50)))
    });
    try {
      const path = `/sessions/${encodeURIComponent(String(req.params.sessionId || ''))}/messages?${query}`;
      const { response, payload } = await proxyAgentJson(agent, path);
      return sendProxiedJson(res, response, payload);
    } catch (_) {
      return res.status(502).json({ success: false, error: `${agent.name} session history is unavailable.` });
    }
  });

  app.get('/api/agents/:agentId/capabilities', requireAgentsRead, (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent) {
      return res.status(404).json({ error: 'Agent not found.' });
    }
    res.json({
      agentId: agent.agentId,
      capabilities: agent.capabilities || [],
      runtimeCapabilities: sanitizeRuntimeCapabilities(agent.runtimeCapabilities || runtimeCapabilitiesForAgent(agent)),
      status: agent.status || 'connected',
      type: agent.type || 'hermes'
    });
  });

  app.get('/api/agents/:agentId/commands', requireAgentsRead, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent) {
      return res.status(404).json({ error: 'Agent not found.' });
    }
    if (agent.endpoint && agent.apiKey) {
      try {
        const { response, payload } = await proxyAgentJson(agent, '/commands');
        if (response.ok && Array.isArray(payload?.commands)) {
          return res.json({ agentId: agent.agentId, commands: payload.commands, ...(payload.warning ? { warning: payload.warning } : {}) });
        }
        return sendJsonStatus(res, response.status >= 400 ? response.status : 502, {
          success: false,
          error: `${agent.name} command catalog is unavailable.`,
          code: 'COMMAND_CATALOG_UNAVAILABLE',
          requestId: req.awwalRequestId
        });
      } catch (error) {
        console.warn(
          `[Gateway] requestId=${req.awwalRequestId} command catalog failed agent=${agent.agentId} error=${error?.name || 'Error'}`
        );
        return res.status(502).json({
          success: false,
          error: `${agent.name} command catalog is unavailable.`,
          code: 'COMMAND_CATALOG_UNAVAILABLE',
          requestId: req.awwalRequestId
        });
      }
    }
    return res.status(501).json({
      success: false,
      error: `${agent.name} does not expose a command catalog.`,
      code: 'COMMANDS_UNSUPPORTED',
      requestId: req.awwalRequestId
    });
  });

  app.get('/api/agents/:agentId/commands/complete', requireAgentsRead, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent?.endpoint || !agent?.apiKey) return res.status(404).json({ error: 'Agent not found.' });
    const query = new URLSearchParams({
      text: String(req.query.text || ''),
      sessionId: String(req.query.sessionId || '')
    });
    try {
      const { response, payload } = await proxyAgentJson(agent, `/commands/complete?${query}`);
      return sendProxiedJson(res, response, payload);
    } catch (_) {
      return res.status(502).json({ success: false, error: `${agent.name} command completion is unavailable.` });
    }
  });

  app.post('/api/agents/:agentId/commands/execute', requireTrustedOrigin, requireAgentsExecute, async (req, res) => {
    seedDevAgents();
    const agent = db.agents.get(req.params.agentId);
    if (!agent) {
      return res.status(404).json({
        success: false,
        error: `No connected agent exists for agentId "${req.params.agentId}".`
      });
    }

    const command = sanitizeCommandName(req.body?.command);
    if (!command) {
      return res.status(400).json({
        success: false,
        error: 'Command is required.'
      });
    }

    const sessionId = String(req.body?.sessionId || 'default');
    let rawText = String(req.body?.rawText || `/${command}`);
    try {
      const filtered = await getPluginHost().beforeAgentRequest({
        kind: 'command',
        agentId: agent.agentId,
        agentName: agent.name || agent.agentId,
        sessionId,
        prompt: rawText,
        requestId: req.awwalRequestId,
        streamId: null,
        principalType: req.awwalAuth?.type === 'device' ? 'device' : 'operator'
      });
      rawText = filtered.prompt;
    } catch (error) {
      if (!(error instanceof PluginRejectedError)) throw error;
      console.warn(`[Gateway] requestId=${req.awwalRequestId} plugin rejected command plugin=${error.plugin} reason=${error.reason}`);
      return res.status(422).json({
        success: false,
        error: 'A gateway plugin could not process this command, so it was not sent.',
        code: 'PLUGIN_REJECTED',
        requestId: req.awwalRequestId
      });
    }
    touchSession({
      agentId: agent.agentId,
      sessionId,
      title: agent.name,
      summary: rawText
    });

    if (agent.commandUrl) {
      try {
        const response = await fetchWithTimeout(agent.commandUrl, {
          method: 'POST',
          headers: {
            Authorization: `Bearer ${agent.apiKey}`,
            'Content-Type': 'application/json',
            Accept: 'application/json'
          },
          body: JSON.stringify({
            sessionId,
            command,
            args: req.body?.args || {},
            rawText
          })
        });
        const text = await response.text();
        proxyStatus(res, response).type(response.headers.get('content-type') || 'application/json').send(text);
        return;
      } catch (error) {
        console.warn(`[Gateway] Agent command proxy failed error=${error?.name || 'Error'}`);
        return res.status(502).json({
          success: false,
          error: `Unable to reach ${agent.name} command endpoint for /${command}.`
        });
      }
    }

    return res.status(501).json({
      success: false,
      error: `${agent.name} does not expose command execution.`,
      code: 'COMMAND_UNSUPPORTED',
      requestId: req.awwalRequestId
    });
  });

  app.post('/api/agents/claim', requireOperatorAuth, async (req, res) => {
    const { tokenId, secret, endpoint, name, description, type, capabilities = [] } = req.body || {};
    const token = db.pairingTokens.get(tokenId);
    if (!token) {
      return res.status(404).json({ success: false, error: 'Pairing token not found.' });
    }
    const providedHash = crypto.createHash('sha256').update(String(secret || '')).digest('hex');
    if (token.secretHash !== providedHash) {
      return res.status(401).json({ success: false, error: 'Invalid pairing secret.' });
    }
    if (token.revokedAt) {
      return res.status(410).json({ success: false, error: 'Pairing token was revoked.' });
    }
    if (token.claimedAt) {
      return res.status(409).json({ success: false, error: 'Pairing token has already been claimed.' });
    }
    let agent;
    try {
      agent = await validateAgentManifest({
        endpoint,
        apiKey: secret,
        displayName: name || token.label
      });
    } catch (error) {
      console.warn(`[Agents] Claim manifest validation failed error=${error?.name || 'Error'}`);
      return res.status(400).json({
        success: false,
        error: 'Unable to validate the claiming agent manifest.',
        code: 'AGENT_MANIFEST_INVALID',
        requestId: req.awwalRequestId
      });
    }
    const scopedCapabilities = token.capabilities.length > 0
      ? token.capabilities
      : sanitizeCapabilities(capabilities);
    const stored = upsertAgent({
      ...agent,
      type: type || token.agentType,
      description: description || agent.description,
      capabilities: scopedCapabilities,
      runtimeCapabilities: runtimeCapabilitiesForAgent({ ...agent, capabilities: scopedCapabilities }),
      status: 'connected',
      validatedAt: new Date().toISOString()
    });
    upsertDefaultSession(stored);
    token.claimedAt = Date.now();
    recordAuditEvent('agent.claimed', {
      tokenId: token.tokenId,
      agentId: stored.agentId,
      name: stored.name,
      type: stored.type
    }, req);
    savePersistentStore();
    res.status(201).json({ success: true, agent: stored });
  });
}

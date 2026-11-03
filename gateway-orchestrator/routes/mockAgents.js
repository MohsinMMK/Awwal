import { config } from '../config.js';
import { sendSSE, sseHeaders, isGreetingPrompt } from '../adapters/awwalAgentContract.js';
import { delay, defaultCommandsForAgent } from '../lib/helpers.js';
import { executeLocalCommand } from '../lib/agentRegistry.js';
import { sendJsonStatus } from '../lib/httpErrors.js';

const AGENT_PROFILES = {
  hermes: {
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Connected self-learning agent',
    capabilities: ['chat', 'thoughts', 'tools', 'commands']
  },
  openclaw: {
    agentId: 'openclaw',
    name: 'OpenClaw',
    type: 'openclaw',
    description: 'Connected systems and operations agent',
    capabilities: ['chat', 'thoughts', 'systems']
  },
  aether: {
    agentId: 'aether',
    name: 'Aether',
    type: 'aether',
    description: 'Connected budget and analytics agent',
    capabilities: ['chat', 'thoughts', 'analytics', 'genui']
  }
};

function mockAgentForRequest(req, res) {
  const agentId = req.params.agentId;
  const expectedKey = `dev-${agentId}-key`;
  const auth = req.headers.authorization || '';
  if (auth !== `Bearer ${expectedKey}`) {
    res.status(401).json({ error: 'Invalid agent API key.' });
    return null;
  }
  return AGENT_PROFILES[agentId] || {
    agentId,
    name: agentId,
    type: 'hermes',
    description: 'Connected external agent',
    capabilities: ['chat']
  };
}

// Dev-only request counters so tests can prove a resumed stream never re-submits a prompt.
const mockStats = new Map();
const countStreamRequest = (agentId, prompt) => {
  const stats = mockStats.get(agentId) || { streamRequests: 0, lastPrompt: '' };
  stats.streamRequests += 1;
  stats.lastPrompt = String(prompt || '').slice(0, 2000);
  mockStats.set(agentId, stats);
};

export function registerMockAgentRoutes(app) {
  if (!config.enableMockAgents) return;

  app.get('/api/mock-agents/:agentId/_stats', (req, res) => {
    const stats = mockStats.get(req.params.agentId) || { streamRequests: 0, lastPrompt: '' };
    res.setHeader('Cache-Control', 'no-store');
    res.json({ agentId: req.params.agentId, ...stats });
  });

  app.get('/api/mock-agents/:agentId/manifest', (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    res.json({
      ...profile,
      streamUrl: './stream',
      actionUrl: './action',
      frameSchema: ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME'],
      commands: defaultCommandsForAgent(profile)
    });
  });

  app.post('/api/mock-agents/:agentId/commands/execute', async (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    const local = executeLocalCommand({
      agent: profile,
      command: req.body?.command,
      rawText: req.body?.rawText
    });
    sendJsonStatus(res, local.status, local.body);
  });

  app.get('/api/mock-agents/:agentId/commands', (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    res.json({ agentId: profile.agentId, commands: defaultCommandsForAgent(profile) });
  });

  // Mock agents have no authoritative history to rewind, so edit/regenerate is
  // honestly unsupported (Android falls back to "Edit as new message").
  app.post('/api/mock-agents/:agentId/sessions/:sessionId/rewind', (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    res.status(501).json({
      success: false,
      error: `${profile.name} can't replace messages in this conversation.`,
      code: 'REWIND_UNSUPPORTED'
    });
  });

  app.get('/api/mock-agents/:agentId/stream', async (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    const prompt = String(req.query.prompt || '');
    const lowPrompt = prompt.toLowerCase();
    countStreamRequest(profile.agentId, prompt);

    res.writeHead(200, sseHeaders());

    if (lowPrompt.includes('slow stream')) {
      // Deterministic multi-frame stream for disconnect/resume tests.
      const runId = `mock_run_${Date.now().toString(36)}`;
      for (let index = 1; index <= 6; index += 1) {
        if (res.destroyed || res.writableEnded) return;
        sendSSE(res, 'TEXT_FRAME', { text: `chunk-${index} `, runId });
        await delay(300);
      }
      if (res.destroyed || res.writableEnded) return;
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        category: 'run',
        activity: 'Run completed',
        thought: `${profile.name} finished the slow stream for: "${prompt}".`,
        connector: profile.type,
        runId
      });
      res.end();
      return;
    }

    const agentName = profile.name;
    if (isGreetingPrompt(prompt)) {
      sendSSE(res, 'TEXT_FRAME', {
        text: `Hi, I’m ${agentName}. I’m connected through the Awwal agent gateway and ready for this chat.`
      });
      res.end();
      return;
    }

    if (lowPrompt.includes('itinerary') || lowPrompt.includes('schedule') || lowPrompt.includes('flight')) {
      sendSSE(res, 'TEXT_FRAME', { text: `${agentName} prepared an itinerary view for this request.` });
      await delay(250);
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'Resolved itinerary context',
        thought: 'The external agent returned a route map widget through the Hermes frame contract.',
        connector: profile.type
      });
      await delay(250);
      sendSSE(res, 'UI_FRAME', {
        cardId: `${profile.agentId}_map_itinerary`,
        schema: {
          type: 'map_itinerary',
          version: 1,
          payload: { origin: 'JFK', destination: 'LAX', duration: '6h 15m' }
        }
      });
      res.end();
      return;
    }

    if (lowPrompt.includes('email') || lowPrompt.includes('receipt')) {
      sendSSE(res, 'TEXT_FRAME', { text: `${agentName} returned a development-only connector result.` });
      await delay(250);
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'Checked connector simulation',
        thought: 'The development agent streamed a generic status widget.',
        connector: profile.type
      });
      await delay(250);
      sendSSE(res, 'UI_FRAME', {
        cardId: `${profile.agentId}_connector_status`,
        schema: {
          type: 'status_banner',
          version: 1,
          payload: {
            title: 'Development connector result',
            detail: 'No external workspace operation was performed.',
            status: 'simulated'
          }
        }
      });
      res.end();
      return;
    }

    if (lowPrompt.includes('budget') || lowPrompt.includes('expense')) {
      sendSSE(res, 'TEXT_FRAME', { text: `${agentName} generated a budget summary.` });
      await delay(250);
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'Computed budget breakdown',
        thought: 'The selected external agent returned analytics as a GenUI frame.',
        connector: profile.type
      });
      await delay(250);
      sendSSE(res, 'UI_FRAME', {
        cardId: `${profile.agentId}_expense_chart`,
        schema: {
          type: 'expense_chart',
          version: 1,
          payload: {
            total: '$1,240',
            categories: [
              { name: 'Flights', amount: '$640', color: '#3B82F6', ratio: 0.51 },
              { name: 'Hotels', amount: '$420', color: '#10B981', ratio: 0.34 },
              { name: 'Dining', amount: '$180', color: '#6B7280', ratio: 0.15 }
            ]
          }
        }
      });
      res.end();
      return;
    }

    sendSSE(res, 'THOUGHT_FRAME', {
      state: 'SUCCESS',
      activity: 'Routed to connected agent',
      thought: `Prompt delivered to ${agentName} through endpoint + API key routing.`,
      connector: profile.type
    });
    await delay(250);
    sendSSE(res, 'TEXT_FRAME', {
      text: `${agentName} received: "${prompt || 'empty prompt'}". This response came from the connected-agent contract, not a local model.`
    });
    res.end();
  });

  app.post('/api/mock-agents/:agentId/action', async (req, res) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    const { action, payload = {} } = req.body || {};
    res.json({
      success: true,
      text: `${profile.name} handled action "${action}" for ${payload.subject || payload.total || 'this chat'}.`
    });
  });
}

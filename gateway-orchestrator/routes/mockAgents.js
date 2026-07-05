import { config } from '../config.js';
import { sendSSE, sseHeaders, isGreetingPrompt } from '../adapters/awwalAgentContract.js';
import { delay, defaultCommandsForAgent } from '../lib/helpers.js';
import { executeLocalCommand } from '../lib/agentRegistry.js';

const AGENT_PROFILES = {
  hermes: {
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Connected self-learning agent',
    capabilities: ['chat', 'thoughts', 'tools', 'commands', 'files', 'images', 'audio']
  },
  openclaw: {
    agentId: 'openclaw',
    name: 'OpenClaw',
    type: 'openclaw',
    description: 'Connected systems and operations agent',
    capabilities: ['chat', 'thoughts', 'systems', 'files', 'images']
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

export function registerMockAgentRoutes(app) {
  if (!config.enableMockAgents) return;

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
    res.status(local.status).json(local.body);
  });

  const streamMockAgent = async (req, res, prompt) => {
    const profile = mockAgentForRequest(req, res);
    if (!profile) return;
    const lowPrompt = prompt.toLowerCase();

    res.writeHead(200, sseHeaders());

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
      sendSSE(res, 'TEXT_FRAME', { text: `${agentName} found related workspace messages.` });
      await delay(250);
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'SUCCESS',
        activity: 'Fetched workspace messages',
        thought: 'The external agent streamed a Gmail-style card without exposing its private runtime.',
        connector: profile.type
      });
      await delay(250);
      sendSSE(res, 'UI_FRAME', {
        cardId: `${profile.agentId}_gmail_list`,
        schema: {
          type: 'gmail_list',
          version: 1,
          payload: {
            emails: [
              {
                sender: `${agentName} Workspace`,
                avatar: agentName.slice(0, 1),
                avatarColor: '#3B82F6',
                subject: 'Connected agent receipt',
                snippet: 'This card was returned by a connected Awwal-compatible agent.',
                date: 'Now'
              }
            ]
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
  };

  app.get('/api/mock-agents/:agentId/stream', async (req, res) => {
    await streamMockAgent(req, res, String(req.query.prompt || ''));
  });

  app.post('/api/mock-agents/:agentId/stream', async (req, res) => {
    const attachmentNames = Array.isArray(req.body?.attachments)
      ? req.body.attachments.map((item) => item?.displayName).filter(Boolean).join(', ')
      : '';
    const prompt = String(req.body?.prompt || '');
    await streamMockAgent(
      req,
      res,
      attachmentNames ? `${prompt}\n\nAttached: ${attachmentNames}` : prompt
    );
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

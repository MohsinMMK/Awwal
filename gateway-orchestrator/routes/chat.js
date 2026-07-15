import { requirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { chatStreamRateLimiter } from '../middleware/rateLimit.js';
import { db } from '../lib/sharedState.js';
import { config } from '../config.js';
import { fetchAgentRunStatus, seedDevAgents, touchSession, proxyAgentStream } from '../lib/agentRegistry.js';
import { attachmentStore } from '../lib/attachmentStore.js';
import { sendSSE, sseHeaders, startSseHeartbeat } from '../adapters/awwalAgentContract.js';
import { endTextStream, fetchWithTimeout } from '../lib/helpers.js';

export function registerChatRoutes(app) {
  const requireChatWrite = requirePhoneScope('chat:write');
  // Stream endpoint routes client prompts to the selected connected external agent.
  app.get('/api/chat/stream', chatStreamRateLimiter, requireChatWrite, async (req, res) => {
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
    console.log(`Starting stream for agent "${agentId}" with prompt: "${prompt}"`);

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
      console.error('[Gateway] Agent stream proxy failed:', error);
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent stream failed',
        thought: error.message || 'The selected connected agent could not stream a response.',
        connector: 'hermes_gateway'
      });
      endTextStream(res, `The selected agent could not respond: ${error.message}`);
    }
  });

  app.post('/api/chat/stream', chatStreamRateLimiter, requireChatWrite, async (req, res) => {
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
    const resolved = attachmentStore.resolveFor({ ids: attachmentIds, agentId, sessionId, ttlMs: config.attachmentUpload.ttlMs });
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
    try {
      await proxyAgentStream({ agent, prompt, sessionId, res });
    } catch (error) {
      sendSSE(res, 'THOUGHT_FRAME', {
        state: 'FAILED',
        activity: 'Agent stream failed',
        thought: error.message || 'The selected connected agent could not stream a response.',
        connector: 'hermes_gateway'
      });
      endTextStream(res, `The selected agent could not respond: ${error.message}`);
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
      return res.status(result.status).json(result.body);
    } catch (error) {
      console.error('[Gateway] Agent run status proxy failed:', error);
      return res.status(502).json({ success: false, error: 'Run status is unavailable.' });
    }
  });

  // Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
  app.post('/api/chat/action', requireChatWrite, async (req, res) => {
    const { agentId = 'hermes', sessionId = 'default', action, payload } = req.body;
    console.log(`Received user action: "${action}" for agent "${agentId}" / session "${sessionId}" with payload:`, payload);

    seedDevAgents();
    const agent = db.agents.get(agentId);
    touchSession({
      agentId,
      sessionId,
      title: agent?.name || agentId,
      summary: action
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
          body: JSON.stringify({ action, payload, sessionId })
        });
        const text = await response.text();
        res.status(response.status).type(response.headers.get('content-type') || 'application/json').send(text);
        return;
      } catch (error) {
        console.error('[Gateway] Agent action proxy failed:', error);
        res.status(502).json({
          success: false,
          error: error.message || 'The selected connected agent could not process this action.'
        });
        return;
      }
    }

    if (!agent) {
      res.status(404).json({
        success: false,
        error: `No connected agent exists for agentId "${agentId}".`
      });
      return;
    }

    if (action === 'summarize_email') {
      return res.status(200).json({
        success: true,
        text: `Email Summary from "${payload.sender}":\nThis email confirms your travel booking details for your upcoming trip. All conflicts are resolved and calendar items are up to date.`,
        updatedUi: {
          cardId: "email_summary_card",
          schema: {
            type: "card",
            title: "Email Summary",
            style: { border: "thin", padding: "medium", theme: "slate" },
            children: [
              {
                type: "status_banner",
                status: "SUCCESS",
                title: `Summarized: ${payload.subject}`,
                subtitle: `Sender: ${payload.sender}`
              },
              {
                type: "text",
                text: "The sender confirms that your reservations have been successfully locked and verified. No action is required.",
                style: "body"
              }
            ]
          }
        }
      });
    }

    if (action === 'export_pdf_receipt') {
      return res.status(200).json({
        success: true,
        text: `Successfully exported travel budget receipt PDF (Total: ${payload.total}). A copy has been saved to your local downloads directory.`,
        updatedUi: {
          cardId: "pdf_export_success",
          schema: {
            type: "card",
            title: "PDF Export Complete",
            style: { border: "thick", padding: "medium", theme: "monochrome" },
            children: [
              {
                type: "status_banner",
                status: "SUCCESS",
                title: "PDF Receipt Generated",
                subtitle: `Total Documented: ${payload.total}`
              },
              {
                type: "text",
                text: "The generated PDF contains itemized details of flights, hotel stays, and dining category costs.",
                style: "body"
              }
            ]
          }
        }
      });
    }

    if (action === 'book_flight') {
      const calendarResultText = "I have blocked out June 6th to June 8th on your Google Calendar (Sandbox) and sent the receipt to your Gmail.";
      const detailsStatus = "EVENT_CREATED_SANDBOX";

      return res.status(200).json({
        success: true,
        text: `Booking initiated for ${payload.airline} (${payload.flightId}) at ${payload.price}.`,
        updatedUi: {
          cardId: "booking_confirmation_101",
          schema: {
            type: "card",
            title: "Booking Confirmed",
            style: { border: "thick", padding: "medium", theme: "monochrome" },
            children: [
              {
                type: "status_banner",
                status: "SUCCESS",
                title: "Ticket Reserved Successfully",
                subtitle: `${payload.airline} ${payload.flightId} | JFK -> LAX`
              },
              {
                type: "text",
                text: calendarResultText,
                style: "body"
              },
              {
                type: "integration_badge",
                integrations: [
                  { name: "Google Calendar", status: detailsStatus },
                  { name: "Gmail", status: "RECEIPT_SENT" }
                ]
              },
              {
                type: "button",
                label: "View Flight Event",
                action: "open_calendar",
                payload: { eventId: "cal_evt_jfk_lax_668" }
              }
            ]
          }
        }
      });
    }

    res.status(400).json({ error: "Unknown action" });
  });
}

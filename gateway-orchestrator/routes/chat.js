import crypto from 'node:crypto';
import { requireGatewayAuth } from '../middleware/requireGatewayAuth.js';
import { chatStreamRateLimiter } from '../middleware/rateLimit.js';
import { config } from '../config.js';
import { db } from '../lib/sharedState.js';
import { seedDevAgents, touchSession, proxyAgentStream } from '../lib/agentRegistry.js';
import { sendSSE, sseHeaders } from '../adapters/awwalAgentContract.js';
import { endTextStream, fetchWithTimeout } from '../lib/helpers.js';

export function registerChatRoutes(app) {
  app.post('/api/chat/requests', requireGatewayAuth, (req, res) => {
    seedDevAgents();
    const agentId = String(req.body?.agentId || 'hermes').trim() || 'hermes';
    const sessionId = String(req.body?.sessionId || 'default').trim() || 'default';
    const prompt = String(req.body?.prompt || '').trim();
    const agent = db.agents.get(agentId);
    if (!agent) {
      return res.status(404).json({ error: `No connected agent exists for agentId "${agentId}".` });
    }
    if (!prompt) {
      return res.status(400).json({ error: 'Prompt is required.' });
    }

    let attachments;
    try {
      attachments = sanitizeChatAttachments(req.body?.attachments || []);
      validateAttachmentCapabilities(agent, attachments);
    } catch (error) {
      const status = error.statusCode || 400;
      return res.status(status).json({ error: error.message });
    }

    const requestId = `chatreq_${crypto.randomBytes(12).toString('base64url')}`;
    const createdAt = Date.now();
    db.chatRequests.set(requestId, {
      requestId,
      agentId,
      sessionId,
      prompt,
      attachments,
      createdAt
    });
    pruneChatRequests();
    touchSession({
      agentId,
      sessionId,
      title: agent.name || agentId,
      summary: prompt
    });
    res.status(201).json({
      requestId,
      agentId,
      sessionId,
      attachmentCount: attachments.length,
      expiresAt: createdAt + CHAT_REQUEST_TTL_MS
    });
  });

  // Stream endpoint routes client prompts to the selected connected external agent.
  app.get('/api/chat/stream', chatStreamRateLimiter, requireGatewayAuth, async (req, res) => {
    pruneChatRequests();
    const requestId = String(req.query.requestId || '').trim();
    const storedRequest = requestId ? db.chatRequests.get(requestId) : null;
    if (requestId && !storedRequest) {
      return res.status(404).json({ error: 'Chat request is invalid or expired.' });
    }
    const prompt = storedRequest?.prompt || req.query.prompt || 'book a flight';
    const agentId = storedRequest?.agentId || req.query.agentId || 'hermes';
    const sessionId = storedRequest?.sessionId || req.query.sessionId || 'default';
    const attachments = storedRequest?.attachments || [];

    res.writeHead(200, sseHeaders());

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
      await proxyAgentStream({ agent, prompt, sessionId, attachments, res });
      if (requestId) db.chatRequests.delete(requestId);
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

  // Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
  app.post('/api/chat/action', requireGatewayAuth, async (req, res) => {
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

const CHAT_REQUEST_TTL_MS = 10 * 60 * 1000;

function pruneChatRequests() {
  const now = Date.now();
  for (const [requestId, request] of db.chatRequests.entries()) {
    if (!request || now - request.createdAt > CHAT_REQUEST_TTL_MS) {
      db.chatRequests.delete(requestId);
    }
  }
}

function sanitizeChatAttachments(rawAttachments) {
  if (!Array.isArray(rawAttachments)) {
    throw Object.assign(new Error('Attachments must be an array.'), { statusCode: 400 });
  }
  if (rawAttachments.length > config.maxAttachmentsPerRequest) {
    throw Object.assign(
      new Error(`A chat request can include at most ${config.maxAttachmentsPerRequest} attachments.`),
      { statusCode: 413 }
    );
  }
  return rawAttachments.map((attachment, index) => {
    const displayName = String(attachment?.displayName || `attachment-${index + 1}`).trim().slice(0, 160);
    const mimeType = String(attachment?.mimeType || 'application/octet-stream').trim().slice(0, 120);
    const kind = normalizeAttachmentKind(attachment?.kind, mimeType);
    const dataBase64 = String(attachment?.dataBase64 || '').trim();
    if (!dataBase64) {
      throw Object.assign(new Error(`${displayName} is missing upload data.`), { statusCode: 400 });
    }
    const sizeBytes = decodedBase64ByteLength(dataBase64, displayName);
    if (sizeBytes > config.maxAttachmentBytes) {
      throw Object.assign(
        new Error(`${displayName} is too large. Max attachment size is ${config.maxAttachmentBytes} bytes.`),
        { statusCode: 413 }
      );
    }
    return {
      id: String(attachment?.id || crypto.randomUUID()).trim().slice(0, 120),
      displayName,
      mimeType,
      kind,
      sizeBytes,
      dataBase64
    };
  });
}

function decodedBase64ByteLength(dataBase64, displayName) {
  const normalized = dataBase64.replace(/\s+/g, '');
  const invalidBase64 =
    normalized.length % 4 === 1 ||
    !/^[A-Za-z0-9+/]*={0,2}$/.test(normalized);
  if (invalidBase64) {
    throw Object.assign(new Error(`${displayName} contains invalid upload data.`), { statusCode: 400 });
  }
  const decoded = Buffer.from(normalized, 'base64');
  const canonical = decoded.toString('base64').replace(/=+$/, '');
  const input = normalized.replace(/=+$/, '');
  if (canonical !== input) {
    throw Object.assign(new Error(`${displayName} contains invalid upload data.`), { statusCode: 400 });
  }
  return decoded.length;
}

function normalizeAttachmentKind(kind, mimeType) {
  const normalized = String(kind || '').trim().toLowerCase();
  if (['image', 'file', 'audio'].includes(normalized)) return normalized;
  if (mimeType.startsWith('image/')) return 'image';
  if (mimeType.startsWith('audio/')) return 'audio';
  return 'file';
}

function validateAttachmentCapabilities(agent, attachments) {
  const capabilities = new Set((agent.capabilities || []).map((capability) => String(capability).toLowerCase()));
  for (const attachment of attachments) {
    const required = attachment.kind === 'image'
      ? 'images'
      : attachment.kind === 'audio'
        ? 'audio'
        : 'files';
    if (!capabilities.has(required)) {
      throw Object.assign(
        new Error(`${agent.name || agent.agentId} does not support ${attachment.kind} attachments.`),
        { statusCode: 400 }
      );
    }
  }
}

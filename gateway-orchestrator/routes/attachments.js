import express from 'express';
import { requirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { config } from '../config.js';
import { db, recordAuditEvent } from '../lib/sharedState.js';
import { attachmentStore } from '../lib/attachmentStore.js';
import { sanitizeRuntimeCapabilities } from '../lib/helpers.js';

export function attachmentCapabilitiesFor(agent, mimeType = '') {
  const runtime = sanitizeRuntimeCapabilities(agent?.runtimeCapabilities || {});
  const isImage = mimeType.startsWith('image/');
  const capabilities = [];
  if (isImage && (runtime.attachments.images || runtime.attachments.vision)) capabilities.push('vision');
  if (!isImage && runtime.attachments.files) capabilities.push('files');
  return capabilities;
}

export function registerAttachmentRoutes(app) {
  const requireAttachmentWrite = requirePhoneScope('attachments:write');
  app.post(
    '/api/chat/attachments',
    requireAttachmentWrite,
    expressRawAttachmentBody,
    async (req, res) => {
      const agentId = String(req.query.agentId || req.get('x-awwal-agent-id') || '').trim();
      const sessionId = String(req.query.sessionId || req.get('x-awwal-session-id') || 'default').trim();
      const clientAttachmentId = String(req.query.clientAttachmentId || req.get('x-awwal-client-attachment-id') || '').trim();
      const displayName = String(req.query.displayName || req.get('x-awwal-display-name') || 'attachment').trim();
      const mimeType = String(req.get('content-type') || req.query.mimeType || '').split(';')[0].trim().toLowerCase();
      const body = Buffer.isBuffer(req.body) ? req.body : Buffer.alloc(0);
      const principalId = attachmentPrincipalId(req);

      if (!agentId) return res.status(400).json({ success: false, error: 'agentId is required.' });
      if (!clientAttachmentId) return res.status(400).json({ success: false, error: 'clientAttachmentId is required.' });
      const agent = db.agents.get(agentId);
      if (!agent) return res.status(404).json({ success: false, error: 'Agent not found.' });
      const supported = attachmentCapabilitiesFor(agent, mimeType);
      if (supported.length === 0) {
        return res.status(415).json({ success: false, error: 'Selected agent does not advertise attachment support for this MIME type.' });
      }
      if (!body.length) return res.status(400).json({ success: false, error: 'Attachment body is required.' });
      if (body.length > config.attachmentUpload.maxBytes) {
        return res.status(413).json({ success: false, error: 'Attachment exceeds gateway size limit.' });
      }
      if (!config.attachmentUpload.allowedMimeTypes.includes(mimeType)) {
        return res.status(415).json({ success: false, error: 'Attachment MIME type is not allowed.' });
      }

      const uploaded = await attachmentStore.create({
        principalId,
        agentId,
        sessionId,
        clientAttachmentId,
        displayName,
        mimeType,
        bytes: body,
        capabilities: supported
      });
      recordAuditEvent('chat.attachment.uploaded', {
        agentId,
        sessionId,
        attachmentId: uploaded.attachmentId,
        mimeType,
        sizeBytes: uploaded.sizeBytes
      }, req);
      res.status(201).json(uploaded);
    }
  );

  app.delete('/api/chat/attachments/:attachmentId', requireAttachmentWrite, async (req, res) => {
    const deleted = await attachmentStore.delete(req.params.attachmentId, attachmentPrincipalId(req));
    if (!deleted) return res.status(404).json({ success: false, error: 'Attachment not found.' });
    recordAuditEvent('chat.attachment.deleted', { attachmentId: req.params.attachmentId }, req);
    res.json({ success: true });
  });
}

export function attachmentPrincipalId(req) {
  const authenticated = req.awwalAuth;
  if (authenticated?.type === 'device' && authenticated.deviceId) {
    return `device:${authenticated.deviceId}`;
  }
  return 'operator';
}

// body-parser rejects an oversized Content-Length before reading and stops buffering
// once the streamed size passes the limit, so the 413 reaches the client intact.
const rawAttachmentParser = express.raw({
  type: () => true,
  limit: config.attachmentUpload.maxBytes
});

function expressRawAttachmentBody(req, res, next) {
  rawAttachmentParser(req, res, (error) => {
    if (error?.type === 'entity.too.large') {
      return res.status(413).json({ success: false, error: 'Attachment exceeds gateway size limit.' });
    }
    return next(error);
  });
}

import crypto from 'node:crypto';
import { mkdir, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { tmpdir } from 'node:os';

const attachments = new Map();
const storageDir = join(tmpdir(), 'awwal-gateway-attachments');

export const attachmentStore = {
  async create({ principalId, agentId, sessionId, clientAttachmentId, displayName, mimeType, bytes, capabilities = [] }) {
    await mkdir(storageDir, { recursive: true, mode: 0o700 });
    const attachmentId = `att_${crypto.randomBytes(18).toString('base64url')}`;
    const safeName = String(displayName || 'attachment').replace(/[^a-zA-Z0-9._ -]/g, '_').slice(0, 120);
    const filePath = join(storageDir, attachmentId);
    await writeFile(filePath, bytes, { mode: 0o600 });
    const record = {
      attachmentId,
      principalId,
      agentId,
      sessionId,
      clientAttachmentId,
      displayName: safeName,
      mimeType,
      sizeBytes: bytes.length,
      status: 'uploaded',
      capabilities,
      filePath,
      createdAt: Date.now()
    };
    attachments.set(attachmentId, record);
    return publicAttachment(record);
  },

  get(attachmentId) {
    return attachments.get(attachmentId) || null;
  },

  resolveFor({ ids = [], principalId, agentId, sessionId, ttlMs }) {
    const now = Date.now();
    return ids.map((id) => {
      const record = attachments.get(id);
      if (!record) return null;
      if (ttlMs <= 0 || now - record.createdAt > ttlMs) return null;
      if (record.principalId !== principalId) return null;
      if (record.agentId !== agentId || record.sessionId !== sessionId) return null;
      return record;
    }).filter(Boolean);
  },

  async delete(attachmentId, principalId) {
    const record = attachments.get(attachmentId);
    if (!record || record.principalId !== principalId) return false;
    attachments.delete(attachmentId);
    await rm(record.filePath, { force: true });
    return true;
  },

  resolve(ids = []) {
    return ids.map((id) => attachments.get(id)).filter(Boolean);
  },

  async deleteExpired(ttlMs, now = Date.now()) {
    if (ttlMs <= 0) return 0;
    const expired = Array.from(attachments.values())
      .filter((record) => now - record.createdAt > ttlMs);
    await Promise.all(expired.map((record) => this.delete(record.attachmentId, record.principalId)));
    return expired.length;
  },

  _clearForTests() {
    attachments.clear();
  }
};

export function publicAttachment(record) {
  return {
    attachmentId: record.attachmentId,
    clientAttachmentId: record.clientAttachmentId,
    displayName: record.displayName,
    mimeType: record.mimeType,
    sizeBytes: record.sizeBytes,
    status: record.status,
    capabilities: record.capabilities
  };
}

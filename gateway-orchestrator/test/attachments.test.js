import assert from 'node:assert/strict';
import { test, afterEach } from 'node:test';
import { attachmentStore } from '../lib/attachmentStore.js';
import { attachmentCapabilitiesFor } from '../routes/attachments.js';

afterEach(() => attachmentStore._clearForTests());

test('attachment public response omits server file path and resolve enforces owner plus ttl', async () => {
  const uploaded = await attachmentStore.create({
    agentId: 'hermes',
    sessionId: 's1',
    clientAttachmentId: 'local-1',
    displayName: 'receipt.jpg',
    mimeType: 'image/jpeg',
    bytes: Buffer.from('image'),
    capabilities: ['vision']
  });

  assert.equal(uploaded.filePath, undefined);
  assert.equal(uploaded.attachmentId.startsWith('att_'), true);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], agentId: 'hermes', sessionId: 's1', ttlMs: 60_000 }).length, 1);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], agentId: 'openclaw', sessionId: 's1', ttlMs: 60_000 }).length, 0);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], agentId: 'hermes', sessionId: 'other', ttlMs: 60_000 }).length, 0);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], agentId: 'hermes', sessionId: 's1', ttlMs: -1 }).length, 0);
});

test('attachment MIME support is gated by matching runtime capability', () => {
  const visionOnly = { runtimeCapabilities: { attachments: { images: true, vision: true, files: false } } };
  const filesOnly = { runtimeCapabilities: { attachments: { images: false, vision: false, files: true } } };

  assert.deepEqual(attachmentCapabilitiesFor(visionOnly, 'image/jpeg'), ['vision']);
  assert.deepEqual(attachmentCapabilitiesFor(visionOnly, 'application/pdf'), []);
  assert.deepEqual(attachmentCapabilitiesFor(filesOnly, 'application/pdf'), ['files']);
  assert.deepEqual(attachmentCapabilitiesFor(filesOnly, 'image/png'), []);
});

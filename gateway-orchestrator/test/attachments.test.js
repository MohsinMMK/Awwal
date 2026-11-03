import assert from 'node:assert/strict';
import { test, afterEach } from 'node:test';
import express from 'express';
import { attachmentStore } from '../lib/attachmentStore.js';
import { db } from '../lib/sharedState.js';
import { attachmentCapabilitiesFor, registerAttachmentRoutes } from '../routes/attachments.js';

afterEach(() => attachmentStore._clearForTests());

test('attachment public response omits server file path and resolve enforces owner plus ttl', async () => {
  const uploaded = await attachmentStore.create({
    principalId: 'device:test-phone',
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
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], principalId: 'device:test-phone', agentId: 'hermes', sessionId: 's1', ttlMs: 60_000 }).length, 1);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], principalId: 'device:other-phone', agentId: 'hermes', sessionId: 's1', ttlMs: 60_000 }).length, 0);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], principalId: 'device:test-phone', agentId: 'openclaw', sessionId: 's1', ttlMs: 60_000 }).length, 0);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], principalId: 'device:test-phone', agentId: 'hermes', sessionId: 'other', ttlMs: 60_000 }).length, 0);
  assert.equal(attachmentStore.resolveFor({ ids: [uploaded.attachmentId], principalId: 'device:test-phone', agentId: 'hermes', sessionId: 's1', ttlMs: -1 }).length, 0);
  assert.equal(await attachmentStore.delete(uploaded.attachmentId, 'device:other-phone'), false);
  assert.equal(await attachmentStore.delete(uploaded.attachmentId, 'device:test-phone'), true);
});

test('attachment MIME support is gated by matching runtime capability', () => {
  const visionOnly = { runtimeCapabilities: { attachments: { images: true, vision: true, files: false } } };
  const filesOnly = { runtimeCapabilities: { attachments: { images: false, vision: false, files: true } } };

  assert.deepEqual(attachmentCapabilitiesFor(visionOnly, 'image/jpeg'), ['vision']);
  assert.deepEqual(attachmentCapabilitiesFor(visionOnly, 'application/pdf'), []);
  assert.deepEqual(attachmentCapabilitiesFor(filesOnly, 'application/pdf'), ['files']);
  assert.deepEqual(attachmentCapabilitiesFor(filesOnly, 'image/png'), []);
});

test('expired attachment bytes are removed by cleanup', async () => {
  const uploaded = await attachmentStore.create({
    principalId: 'device:test-phone',
    agentId: 'hermes',
    sessionId: 's1',
    clientAttachmentId: 'local-expired',
    displayName: 'expired.pdf',
    mimeType: 'application/pdf',
    bytes: Buffer.from('expired'),
    capabilities: ['files']
  });

  assert.equal(await attachmentStore.deleteExpired(1, Date.now() + 10_000), 1);
  assert.equal(attachmentStore.resolve([uploaded.attachmentId]).length, 0);
});

test('attachment upload route stores raw bytes for a vision-capable agent', async (t) => {
  db.agents.set('vision-agent', {
    agentId: 'vision-agent',
    name: 'Vision',
    runtimeCapabilities: { attachments: { images: true, vision: true, files: false } }
  });
  t.after(() => db.agents.delete('vision-agent'));
  const app = express();
  app.use(express.json());
  registerAttachmentRoutes(app);
  const server = app.listen(0, '127.0.0.1');
  await new Promise((resolve) => server.once('listening', resolve));
  t.after(() => new Promise((resolve) => server.close(resolve)));
  const { port } = server.address();

  const response = await fetch(`http://127.0.0.1:${port}/api/chat/attachments?agentId=vision-agent&sessionId=s1&clientAttachmentId=local-2&displayName=photo.png`, {
    method: 'POST',
    headers: { 'Content-Type': 'image/png' },
    body: Buffer.from('png-bytes')
  });
  assert.equal(response.status, 201);
  const body = await response.json();
  assert.equal(body.sizeBytes, 9);
  assert.equal(body.mimeType, 'image/png');
  assert.deepEqual(body.capabilities, ['vision']);
  assert.equal(attachmentStore.get(body.attachmentId).principalId, 'operator');
});

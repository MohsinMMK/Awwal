import assert from 'node:assert/strict';
import test from 'node:test';
import express from 'express';
import { registerWebConsoleRoute } from '../routes/webConsole.js';

test('web console uses a nonce CSP and authenticated fetch streaming', async () => {
  const app = express();
  registerWebConsoleRoute(app);
  const server = app.listen(0);
  try {
    const response = await fetch(`http://127.0.0.1:${server.address().port}/`);
    const html = await response.text();
    assert.match(response.headers.get('content-security-policy'), /script-src 'nonce-/);
    assert.doesNotMatch(html, /new EventSource|fonts\.googleapis\.com/);
    assert.match(html, /Authorization = 'Bearer '/);
    assert.match(html, /type="password" id="gatewayAccessKey"/);
    assert.match(html, /<title>Awwal Web Console<\/title>/);
    assert.doesNotMatch(html, /prompt\('Gateway|mockAttachmentResponse|mockFiles|OCR Vision/);
    assert.match(html, /fetch\('\/api\/chat\/stream'/);
  } finally {
    server.close();
  }
});

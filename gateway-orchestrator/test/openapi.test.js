import assert from 'node:assert/strict';
import express from 'express';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { buildOpenApiDocument } from '../lib/openapi.js';
import { WEBHOOK_EVENT_TYPE_NAMES } from '../lib/webhooks/eventTypes.js';
import { registerSystemRoutes } from '../routes/system.js';

const doc = buildOpenApiDocument({ serverUrl: 'https://gateway.example', gatewayVersion: 'test' });
const METHODS = ['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace', 'query'];

const resolvePointer = (root, pointer) => {
  assert.ok(pointer.startsWith('#/'), `only local refs: ${pointer}`);
  return pointer.slice(2).split('/').reduce((node, raw) => {
    const key = raw.replace(/~1/g, '/').replace(/~0/g, '~');
    return node === undefined ? undefined : node[key];
  }, root);
};

const deref = (node) => (node && node.$ref ? deref(resolvePointer(doc, node.$ref)) : node);

const collectRefs = (node, found = []) => {
  if (Array.isArray(node)) node.forEach((item) => collectRefs(item, found));
  else if (node && typeof node === 'object') {
    if (typeof node.$ref === 'string') found.push(node.$ref);
    Object.values(node).forEach((item) => collectRefs(item, found));
  }
  return found;
};

const operations = (container) => Object.entries(container).flatMap(([path, item]) => METHODS
  .filter((method) => item[method])
  .map((method) => ({ path, method, operation: item[method] })));

test('the document is OpenAPI 3.2.0 with bearer security and the dated API version', () => {
  assert.equal(doc.openapi, '3.2.0');
  assert.equal(doc.info.title, 'Awwal Gateway API');
  assert.equal(doc.info.version, '2026-07-15');
  assert.deepEqual(doc.servers, [{ url: 'https://gateway.example' }]);
  assert.deepEqual(doc.security, [{ bearerAuth: [] }]);
  assert.deepEqual(doc.components.securitySchemes.bearerAuth.type, 'http');
  assert.deepEqual(doc.components.securitySchemes.bearerAuth.scheme, 'bearer');
  assert.equal(doc.components.parameters.LastEventId.name, 'Last-Event-ID');
  assert.equal(doc.components.parameters.LastEventId.in, 'header');
  for (const name of ['AgentFrame', 'SseEvent', 'ChatStreamRequest', 'StreamStatus', 'RunStatus', 'Agent', 'RuntimeCapabilities', 'Session', 'Command',
    'ErrorResponse', 'RateLimitedResponse', 'ServiceUnavailableResponse', 'SystemStatus', 'WebhookEndpoint', 'WebhookDelivery', 'WebhookEvent']) {
    assert.ok(doc.components.schemas[name], `schema ${name}`);
  }
  for (const name of ['RateLimit', 'RateLimit-Policy', 'Retry-After', 'Awwal-Stream-Id', 'Awwal-Resume-Status', 'X-Request-Id']) {
    assert.ok(doc.components.headers[name], `header ${name}`);
  }
});

test('every $ref resolves', () => {
  const refs = collectRefs(doc);
  assert.ok(refs.length > 50);
  for (const pointer of refs) assert.notEqual(resolvePointer(doc, pointer), undefined, pointer);
});

test('operationIds are unique and every operation declares x-awwal-scope and responses', () => {
  const all = [...operations(doc.paths), ...operations(doc.webhooks)];
  const ids = all.map(({ operation }) => operation.operationId);
  assert.equal(new Set(ids).size, ids.length);
  for (const { path, method, operation } of all) {
    assert.ok(operation.operationId, `${method} ${path} operationId`);
    assert.equal(typeof operation['x-awwal-scope'], 'string', `${method} ${path} x-awwal-scope`);
    assert.ok(Object.keys(operation.responses || {}).length > 0, `${method} ${path} responses`);
  }
});

test('every 429 and 503 response requires Retry-After', () => {
  let checked = 0;
  for (const { path, method, operation } of operations(doc.paths)) {
    for (const status of ['429', '503']) {
      const response = deref(operation.responses[status]);
      if (!response) continue;
      checked += 1;
      const header = deref(response.headers?.['Retry-After']);
      assert.ok(header, `${method} ${path} ${status} declares Retry-After`);
      assert.equal(header.required, true, `${method} ${path} ${status} Retry-After required`);
    }
  }
  assert.ok(checked > 40);
  for (const { path, method, operation } of operations(doc.paths)) {
    if (path.startsWith('/api/')) assert.ok(operation.responses['429'], `${method} ${path} documents 429`);
  }
});

test('contract sync: every README Android Phone Contract row exists in paths', async () => {
  const readme = await readFile(new URL('../README.md', import.meta.url), 'utf8');
  const section = readme.split('## Android Phone Contract')[1].split('\n## ')[0];
  const rows = section.split('\n').filter((line) => /^\|\s*`[A-Z]+`/.test(line));
  assert.ok(rows.length >= 20, 'README table parsed');
  const missing = [];
  for (const row of rows) {
    const [, methodsCell, pathCell] = row.split('|').map((cell) => cell.trim());
    const methods = [...methodsCell.matchAll(/`([A-Z]+)`/g)].map((match) => match[1].toLowerCase());
    const path = pathCell.replace(/`/g, '').replace(/:([A-Za-z]+)/g, '{$1}');
    for (const method of methods) {
      if (!doc.paths[path]?.[method]) missing.push(`${method.toUpperCase()} ${path}`);
    }
  }
  assert.deepEqual(missing, []);
  for (const path of ['/api/chat/streams/{streamId}', '/api/system/status', '/api/openapi.json', '/api/webhooks/endpoints', '/.well-known/awwal-gateway', '/healthz', '/readyz']) {
    assert.ok(doc.paths[path], path);
  }
  // Called by the Android vault screen (StreamProcessor) with an owner:manage device token.
  assert.ok(doc.paths['/api/vault/pairing-tokens/{tokenId}']?.patch, 'PATCH pairing token');
  assert.ok(doc.paths['/api/vault/pairing-tokens/{tokenId}/regenerate']?.post, 'POST regenerate pairing token');
  for (const operatorOnly of ['/admin', '/setup', '/api/setup/local-codes', '/api/setup/codes', '/api/mock-agents/{agentId}/stream']) {
    assert.equal(doc.paths[operatorOnly], undefined, `${operatorOnly} is not part of the phone contract`);
  }
});

test('webhooks match the event catalog and carry the Standard Webhooks headers', () => {
  assert.deepEqual(Object.keys(doc.webhooks), WEBHOOK_EVENT_TYPE_NAMES);
  for (const [type, item] of Object.entries(doc.webhooks)) {
    const names = item.post.parameters.map((parameter) => parameter.name);
    assert.deepEqual(names, ['webhook-id', 'webhook-timestamp', 'webhook-signature'], type);
    const schema = deref(item.post.requestBody.content['application/json'].schema);
    assert.equal(schema.properties.type.const, type);
  }
  const union = doc.components.schemas.WebhookEvent;
  assert.equal(union.oneOf.length, WEBHOOK_EVENT_TYPE_NAMES.length);
});

test('/api/chat/stream models SSE with itemSchema and documents resume outcomes', () => {
  for (const method of ['get', 'post']) {
    const responses = doc.paths['/api/chat/stream'][method].responses;
    const media = responses['200'].content['text/event-stream'];
    assert.equal(media.itemSchema.$ref, '#/components/schemas/SseEvent');
    assert.equal(media.itemSchema.properties.data.contentMediaType, 'application/json');
    assert.equal(media.itemSchema.properties.data.contentSchema.$ref, '#/components/schemas/AgentFrame');
    assert.equal(deref(responses['204'].headers['Awwal-Resume-Status']).required, true);
    for (const status of ['400', '409', '422', '429']) assert.ok(responses[status], `${method} ${status}`);
    assert.ok(doc.paths['/api/chat/stream'][method].parameters.some((parameter) => parameter.$ref === '#/components/parameters/LastEventId'));
  }
  assert.deepEqual(doc.components.schemas.SseEvent.properties.retry, { type: 'integer', minimum: 0 });
});

test('the route serves the document with servers from the request origin', async () => {
  const app = express();
  registerSystemRoutes(app, {
    config: { publicGatewayBaseUrl: '', gatewayVersion: 'test' },
    getStore: () => null,
    db: { agents: new Map(), devices: new Map(), gatewayIdentity: {} },
    requirePhoneScope: () => (_req, _res, next) => next()
  });
  const server = app.listen(0);
  try {
    const origin = `http://127.0.0.1:${server.address().port}`;
    const response = await fetch(`${origin}/api/openapi.json`);
    assert.equal(response.status, 200);
    assert.match(response.headers.get('content-type'), /^application\/json/);
    assert.equal(response.headers.get('cache-control'), 'no-cache');
    const served = await response.json();
    assert.equal(served.openapi, '3.2.0');
    assert.deepEqual(served.servers, [{ url: origin }]);
  } finally {
    server.close();
  }
});

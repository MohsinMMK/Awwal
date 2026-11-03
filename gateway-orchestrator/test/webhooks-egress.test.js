import assert from 'node:assert/strict';
import http from 'node:http';
import test from 'node:test';
import {
  WebhookUrlError,
  createGuardedLookup,
  deliver,
  isBlockedAddress,
  validateWebhookUrl
} from '../lib/webhooks/egress.js';

test('validateWebhookUrl enforces https, no userinfo, no fragment and blocked hostnames', () => {
  assert.equal(validateWebhookUrl('https://hooks.example.com/awwal').hostname, 'hooks.example.com');
  const rejects = [
    ['http://hooks.example.com/awwal', /must use https/],
    ['https://user:pass@hooks.example.com/', /credentials/],
    ['https://hooks.example.com/awwal#frag', /fragment/],
    ['https://localhost/hook', /local or internal/],
    ['https://api.localhost/hook', /local or internal/],
    ['https://metadata.google.internal/computeMetadata', /local or internal/],
    ['https://metadata.amazonaws.com/latest', /local or internal/],
    ['https://service.internal/hook', /local or internal/],
    ['https://127.0.0.1/hook', /private or reserved/],
    ['https://[::1]/hook', /private or reserved/],
    ['https://169.254.169.254/latest/meta-data', /private or reserved/],
    ['ftp://hooks.example.com/', /must use https/],
    ['not a url', /not a valid absolute URL/],
    [`https://hooks.example.com/${'a'.repeat(2050)}`, /2048/],
    ['', /required/]
  ];
  for (const [url, message] of rejects) {
    assert.throws(() => validateWebhookUrl(url), (error) => error instanceof WebhookUrlError && message.test(error.message), url);
  }
  assert.equal(validateWebhookUrl('http://hooks.example.com/', { allowHttp: true }).protocol, 'http:');
  assert.equal(validateWebhookUrl('http://127.0.0.1:9/x', { allowHttp: true, allowPrivate: true }).hostname, '127.0.0.1');
});

const lookupWith = (addresses, options = {}) => {
  const resolver = (_host, _opts, callback) => callback(null, addresses.map((address) => ({ address, family: address.includes(':') ? 6 : 4 })));
  const lookup = createGuardedLookup({ resolver, ...options });
  return (opts = {}) => new Promise((resolve, reject) => {
    lookup('hooks.example.com', opts, (error, address, family) => (error ? reject(error) : resolve({ address, family })));
  });
};

test('the guarded lookup rejects any private address, including mixed and IPv4-mapped sets', async () => {
  for (const address of ['127.0.0.1', '10.1.2.3', '169.254.169.254', '::1', 'fd00::1', '::ffff:10.0.0.1', '100.64.1.1', '198.18.0.5', '192.168.1.10', '172.16.4.4', 'fe80::1', '224.0.0.1', '0.0.0.0']) {
    await assert.rejects(lookupWith([address])(), (error) => error.code === 'DNS_BLOCKED', address);
  }
  await assert.rejects(lookupWith(['93.184.216.34', '10.0.0.1'])(), (error) => error.code === 'DNS_BLOCKED');
  assert.deepEqual(await lookupWith(['93.184.216.34'])(), { address: '93.184.216.34', family: 4 });
  const all = await lookupWith(['93.184.216.34', '2606:2800:220:1:248:1893:25c8:1946'])({ all: true });
  assert.deepEqual(all.address.map((entry) => entry.address), ['93.184.216.34', '2606:2800:220:1:248:1893:25c8:1946']);
});

test('allowPrivate lets every address through', async () => {
  assert.deepEqual(await lookupWith(['127.0.0.1'], { allowPrivate: true })(), { address: '127.0.0.1', family: 4 });
  assert.equal(isBlockedAddress('8.8.8.8'), false);
  assert.equal(isBlockedAddress('not-an-ip'), true);
});

const receiver = (handler) => new Promise((resolve) => {
  const server = http.createServer(handler);
  server.listen(0, '127.0.0.1', () => resolve({ server, url: `http://127.0.0.1:${server.address().port}/hook` }));
});

test('deliver posts once, never follows redirects and reports Retry-After', async () => {
  const seen = [];
  const { server, url } = await receiver((req, res) => {
    let body = '';
    req.on('data', (chunk) => { body += chunk; });
    req.on('end', () => {
      seen.push({ path: req.url, headers: req.headers, body });
      if (req.url === '/hook') {
        res.writeHead(302, { Location: '/elsewhere' });
        res.end();
        return;
      }
      res.writeHead(429, { 'Retry-After': '120' });
      res.end('x'.repeat(10_000));
    });
  });
  try {
    const redirected = await deliver({ url, body: '{"a":1}', headers: { 'webhook-id': 'msg_1' }, allowPrivate: true, timeoutMs: 2000 });
    assert.equal(redirected.statusCode, 302);
    assert.equal(seen.length, 1, 'redirect not followed');
    assert.equal(seen[0].headers['content-type'], 'application/json');
    assert.equal(seen[0].headers['user-agent'], 'Awwal-Gateway-Webhooks/1');
    assert.equal(seen[0].headers['webhook-id'], 'msg_1');
    assert.equal(seen[0].body, '{"a":1}');
    const throttled = await deliver({ url: url.replace('/hook', '/throttle'), body: '{}', allowPrivate: true, timeoutMs: 2000 });
    assert.equal(throttled.statusCode, 429);
    assert.equal(throttled.retryAfterSeconds, 120);
    assert.ok(Number.isFinite(throttled.durationMs));
  } finally {
    server.close();
  }
});

test('deliver classifies blocked, timed-out and refused targets', async () => {
  await assert.rejects(deliver({ url: 'http://127.0.0.1:9/x', body: '{}', timeoutMs: 500 }), (error) => error.code === 'DNS_BLOCKED');
  const { server, url } = await receiver(() => { /* never answers */ });
  try {
    await assert.rejects(deliver({ url, body: '{}', allowPrivate: true, timeoutMs: 200 }), (error) => error.code === 'TIMEOUT');
  } finally {
    server.closeAllConnections();
    server.close();
  }
  await assert.rejects(deliver({ url: 'http://127.0.0.1:1/x', body: '{}', allowPrivate: true, timeoutMs: 1000 }), (error) => error.code === 'CONNECTION');
});

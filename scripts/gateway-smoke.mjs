import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export function validateSmokeStream(source) {
  const frames = source.split(/\r?\n\r?\n/).flatMap((record) => {
    const data = record.split(/\r?\n/).filter((line) => line.startsWith('data:'))
      .map((line) => line.slice(5).trimStart()).join('\n');
    return data ? [JSON.parse(data)] : [];
  });
  assert.ok(frames.length, 'Gateway returned no SSE data frames.');
  assert.ok(frames.every((frame) => ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME'].includes(frame.type) &&
    frame.payload && typeof frame.payload === 'object'), 'Gateway returned invalid SSE frames.');
  assert.ok(!frames.some((frame) => frame.payload.state === 'FAILED' || frame.payload.status === 'FAILED'), 'Agent reported a failed stream.');
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && typeof frame.payload.text === 'string' && frame.payload.text.trim()), 'Agent returned no response text.');
  return frames.length;
}

export async function runGatewaySmoke(environment = process.env) {
  const origin = (environment.GATEWAY_URL || 'http://localhost:3000').replace(/\/+$/, '');
  const headers = environment.GATEWAY_API_KEY ? { Authorization: `Bearer ${environment.GATEWAY_API_KEY}` } : {};
  const request = async (path, options = {}, timeout = 10_000) => {
    const response = await fetch(`${origin}${path}`, {
      ...options, headers: { ...headers, ...options.headers }, signal: AbortSignal.timeout(timeout)
    });
    return response;
  };
  for (const [path, expected] of [['/healthz', 'ok'], ['/readyz', 'ready']]) {
    const response = await request(path);
    assert.equal(response.status, 200, `${path} returned HTTP ${response.status}.`);
    assert.equal((await response.json()).status, expected);
    console.log(`PASS ${path}`);
  }
  const agentsResponse = await request('/api/agents');
  assert.equal(agentsResponse.status, 200);
  const { agents } = await agentsResponse.json();
  assert.ok(Array.isArray(agents), 'Agents endpoint returned an invalid payload.');
  const agent = environment.SSE_AGENT_ID
    ? agents.find((candidate) => candidate.agentId === environment.SSE_AGENT_ID)
    : agents.find((candidate) => candidate.status === 'connected');
  assert.ok(agent, 'No connected agent is available for the smoke test.');
  console.log('PASS connected agents');
  const query = new URLSearchParams({ prompt: environment.SSE_PROMPT || 'hi', agentId: agent.agentId, sessionId: `smoke-${crypto.randomUUID()}` });
  const stream = await request(`/api/chat/stream?${query}`, {}, Number(environment.SSE_TIMEOUT || 60) * 1000);
  assert.equal(stream.status, 200);
  assert.match(stream.headers.get('content-type') || '', /text\/event-stream/);
  console.log(`PASS agent response (${validateSmokeStream(await stream.text())} valid frames)`);
  const action = await request('/api/chat/action', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ agentId: agent.agentId, action: '' })
  });
  assert.equal(action.status, 400);
  assert.equal((await action.json()).code, 'ACTION_INVALID');
  console.log('PASS action validation');
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  runGatewaySmoke().catch((error) => {
    console.error(`FAIL Gateway smoke: ${error.message}`);
    process.exitCode = 1;
  });
}

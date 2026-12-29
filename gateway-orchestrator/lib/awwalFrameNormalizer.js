import { FRAME_TYPES, buildFrame, sendSSE } from '../adapters/awwalAgentContract.js';

const FRAME_TYPE_SET = new Set(FRAME_TYPES);
const SECRET_KEY_PATTERN = /secret|token|key|authorization|password|credential/i;
const MAX_STRING_LENGTH = 8000;
const MAX_ARRAY_LENGTH = 100;

function redact(value, maxItems, maxStringLength) {
  if (Array.isArray(value)) {
    return value.slice(0, maxItems).map((item) => redact(item, maxItems, maxStringLength));
  }
  if (typeof value === 'string') return value.slice(0, maxStringLength);
  if (!value || typeof value !== 'object') return value;
  return Object.fromEntries(
    Object.entries(value).map(([key, item]) => [
      key,
      SECRET_KEY_PATTERN.test(key) ? '[redacted]' : redact(item, maxItems, maxStringLength)
    ])
  );
}

/** Masks secret-like keys and caps size. For tool, activity and approval metadata only. */
export const redactSecrets = (value) => redact(value, MAX_ARRAY_LENGTH, MAX_STRING_LENGTH);

/** Masks secret-like keys and keeps the data whole. For history pages, catalogs and replies. */
export const redactSecretKeys = (value) => redact(value, Infinity, Infinity);

function parseSseRecord(record) {
  let eventName = 'message';
  const dataLines = [];
  for (const rawLine of record.split(/\r?\n/)) {
    const line = rawLine.trimEnd();
    if (!line || line.startsWith(':')) continue;
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim() || 'message';
      continue;
    }
    if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart());
    }
  }
  return { eventName, data: dataLines.join('\n').trim() };
}

function framePayloadFromNamedEvent(eventName, parsed) {
  if (!FRAME_TYPE_SET.has(eventName)) return null;
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return null;
  return {
    type: eventName,
    timestamp: new Date().toISOString(),
    payload: parsed
  };
}

function normalizeFrameShape(parsed, eventName = 'message') {
  const namedFrame = framePayloadFromNamedEvent(eventName, parsed);
  const eventFieldFrame = parsed && typeof parsed === 'object' && FRAME_TYPE_SET.has(parsed.event)
    ? { type: parsed.event, timestamp: parsed.timestamp, payload: parsed.payload }
    : null;
  const frame = namedFrame || eventFieldFrame || parsed;
  if (!frame || typeof frame !== 'object' || Array.isArray(frame)) {
    throw new Error('Frame is not a JSON object.');
  }
  if (!FRAME_TYPE_SET.has(frame.type)) {
    throw new Error('Unsupported frame type.');
  }
  if (!frame.payload || typeof frame.payload !== 'object' || Array.isArray(frame.payload)) {
    throw new Error('Frame payload must be a JSON object.');
  }
  const payload = frame.type === 'TEXT_FRAME' ? redactSecretKeys(frame.payload) : redactSecrets(frame.payload);
  switch (frame.type) {
    case 'TEXT_FRAME':
      if (typeof payload.text !== 'string') throw new Error('TEXT_FRAME payload.text must be a string.');
      break;
    case 'THOUGHT_FRAME':
      if (typeof payload.state !== 'string') throw new Error('THOUGHT_FRAME payload.state must be a string.');
      if (typeof payload.activity !== 'string') throw new Error('THOUGHT_FRAME payload.activity must be a string.');
      break;
    case 'UI_FRAME':
      if (typeof payload.cardId !== 'string') throw new Error('UI_FRAME payload.cardId must be a string.');
      if (!payload.schema || typeof payload.schema !== 'object' || Array.isArray(payload.schema)) {
        throw new Error('UI_FRAME payload.schema must be a JSON object.');
      }
      break;
    case 'ACTION_FRAME':
      if (typeof payload.actionId !== 'string') throw new Error('ACTION_FRAME payload.actionId must be a string.');
      if (typeof payload.status !== 'string') throw new Error('ACTION_FRAME payload.status must be a string.');
      break;
    default:
      throw new Error('Unsupported frame type.');
  }
  return {
    type: frame.type,
    timestamp: typeof frame.timestamp === 'string' ? frame.timestamp : new Date().toISOString(),
    payload
  };
}

export function normalizeAwwalFrameData(data, eventName = 'message') {
  if (!data || data === '[DONE]') return null;
  const parsed = JSON.parse(data);
  return normalizeFrameShape(parsed, eventName);
}

export function emitFrame(res, frame) {
  sendSSE(res, frame.type, frame.payload);
}

export function malformedFramePair(error, connector = 'agent_stream') {
  const detail = String(error?.message || error || 'Malformed agent stream frame.').slice(0, 280);
  return [
    buildFrame('THOUGHT_FRAME', {
      state: 'FAILED',
      activity: 'Malformed agent stream frame',
      thought: detail,
      connector
    }),
    buildFrame('TEXT_FRAME', {
      text: 'The connected agent sent a malformed stream frame. Awwal blocked it instead of forwarding unsafe data.'
    })
  ];
}

export function emitMalformedFrame(res, error, connector = 'agent_stream') {
  for (const frame of malformedFramePair(error, connector)) emitFrame(res, frame);
}

/**
 * Normalizes an upstream Awwal SSE body. With `onFrame`, each normalized frame (and the
 * malformed-frame pair) goes to `onFrame(frame)` and cancellation follows `signal`.
 * With only `res`, frames are written to `res` and cancellation follows `res.close`.
 */
export async function proxyNormalizedAwwalSse({ responseBody, res, onFrame, signal, connector = 'agent_stream' }) {
  const reader = responseBody.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let emittedMalformed = false;
  const deliver = typeof onFrame === 'function'
    ? (frame) => onFrame(frame)
    : (frame) => emitFrame(res, frame);
  const deliverMalformed = (error) => {
    for (const frame of malformedFramePair(error, connector)) deliver(frame);
  };
  let disconnected = typeof onFrame === 'function'
    ? Boolean(signal?.aborted)
    : Boolean(res.destroyed || res.writableEnded);
  const cancelReader = () => {
    disconnected = true;
    reader.cancel().catch((error) => {
      console.warn(`[stream] Reader cancellation failed error=${error?.name || 'Error'}`);
    });
  };
  if (typeof onFrame === 'function') signal?.addEventListener?.('abort', cancelReader, { once: true });
  else res.once?.('close', cancelReader);

  async function processBuffer(final = false) {
    while (!disconnected) {
      const separator = buffer.search(/\r?\n\r?\n/);
      if (separator < 0) break;
      const record = buffer.slice(0, separator);
      const match = buffer.match(/\r?\n\r?\n/);
      buffer = buffer.slice(separator + (match?.[0]?.length || 2));
      const { eventName, data } = parseSseRecord(record);
      if (!data || data === '[DONE]') continue;
      try {
        const frame = normalizeAwwalFrameData(data, eventName);
        if (frame) deliver(frame);
      } catch (error) {
        if (!emittedMalformed) {
          deliverMalformed(error);
          emittedMalformed = true;
        }
      }
    }
    if (final && buffer.trim()) {
      try {
        const { eventName, data } = parseSseRecord(buffer);
        const frame = normalizeAwwalFrameData(data, eventName);
        if (frame) deliver(frame);
      } catch (error) {
        if (!emittedMalformed) deliverMalformed(error);
      }
      buffer = '';
    }
  }

  try {
    if (disconnected) await reader.cancel();
    while (!disconnected) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      await processBuffer(false);
    }
    if (!disconnected) {
      buffer += decoder.decode();
      await processBuffer(true);
    }
  } finally {
    if (typeof onFrame === 'function') signal?.removeEventListener?.('abort', cancelReader);
    else res.off?.('close', cancelReader);
    reader.releaseLock();
  }
}

import { sendServiceUnavailable } from '../lib/httpErrors.js';

export const FRAME_TYPES = ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME'];

export const sseHeaders = () => ({
  'Content-Type': 'text/event-stream',
  'Cache-Control': 'no-cache',
  Connection: 'keep-alive',
  'X-Accel-Buffering': 'no'
});

/** `str_` + 22 base64url characters (16 random bytes). */
export const STREAM_ID_PATTERN = /^str_[A-Za-z0-9_-]{22}$/;

export const buildFrame = (type, data) => ({
  type,
  timestamp: new Date().toISOString(),
  payload: data
});

// Internal loopback hops (bridges, mock agents) keep id-less frames.
export const sendSSE = (res, type, data) => {
  const frame = buildFrame(type, data);
  res.write(`data: ${JSON.stringify(frame)}\n\n`);
};

/**
 * WHATWG SSE event with an `id:` field before `data:` (the last event ID buffer is set from
 * `id`, and a blank line dispatches the event). `data` must already be a single-line string.
 */
export const formatSseFrame = ({ id, data }) => {
  const idLine = id === undefined || id === null ? '' : `id: ${String(id).replace(/[\r\n\0]/g, '')}\n`;
  return `${idLine}data: ${data}\n\n`;
};

/** `retry:` with no id and no data: sets the reconnection time and dispatches nothing. */
export const writeSseRetry = (res, ms) => {
  const value = Math.max(0, Math.trunc(Number(ms) || 0));
  res.write(`retry: ${value}\n\n`);
};

export const startSseHeartbeat = (res, intervalMs = 5_000) => {
  let stopped = false;
  let timer;
  const stop = () => {
    if (stopped) return;
    stopped = true;
    clearInterval(timer);
    res.off?.('close', stop);
    res.off?.('finish', stop);
    res.off?.('error', stop);
  };

  res.flushHeaders?.();
  timer = setInterval(() => {
    if (res.writableEnded || res.destroyed) {
      stop();
      return;
    }
    res.write(': keepalive\n\n');
  }, intervalMs);
  timer.unref?.();
  res.once?.('close', stop);
  res.once?.('finish', stop);
  res.once?.('error', stop);
  return stop;
};

export const requireBridgeAuth = (expectedKey) => (req, res, next) => {
  if (!expectedKey) {
    return sendServiceUnavailable(res, {
      error: 'Bridge API key is not configured.',
      code: 'BRIDGE_NOT_CONFIGURED',
      retryAfterSeconds: 300,
      requestId: req.awwalRequestId
    });
  }
  const auth = req.headers.authorization || '';
  if (auth !== `Bearer ${expectedKey}`) {
    return res.status(401).json({ error: 'Invalid agent API key.' });
  }
  next();
};

export const buildManifest = ({
  agentId,
  name,
  type,
  description,
  capabilities,
  runtimeCapabilities = {},
  commands = []
}) => ({
  agentId,
  name,
  type,
  description,
  capabilities,
  runtimeCapabilities,
  streamUrl: './stream',
  actionUrl: './action',
  commandUrl: './commands/execute',
  frameSchema: FRAME_TYPES,
  commands
});

export function isGreetingPrompt(prompt) {
  const normalized = String(prompt || '').trim().toLowerCase();
  return /^(?:hi|hello|hey|hiya|yo|good morning|good afternoon|good evening)(?:[!\s.,:-].*)?$/.test(normalized);
}

export async function fetchWithTimeout(url, options = {}, timeoutMs = 15000) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const signal = options.signal
      ? AbortSignal.any([options.signal, controller.signal])
      : controller.signal;
    return await fetch(url, { ...options, signal });
  } finally {
    clearTimeout(timeout);
  }
}

export function parseSseLines(buffer, onEvent) {
  const lines = buffer.split('\n');
  let eventName = 'message';
  for (const line of lines) {
    if (line.startsWith('event:')) {
      eventName = line.slice(6).trim();
      continue;
    }
    if (!line.startsWith('data:')) continue;
    const data = line.slice(5).trim();
    if (!data || data === '[DONE]') continue;
    onEvent(eventName, data);
  }
}

import { sendServiceUnavailable } from '../lib/httpErrors.js';

export const FRAME_TYPES = ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME'];

export const sseHeaders = () => ({
  'Content-Type': 'text/event-stream',
  'Cache-Control': 'no-cache',
  Connection: 'keep-alive',
  'X-Accel-Buffering': 'no'
});

export const sendSSE = (res, type, data) => {
  const frame = {
    type,
    timestamp: new Date().toISOString(),
    payload: data
  };
  res.write(`data: ${JSON.stringify(frame)}\n\n`);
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

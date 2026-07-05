export const FRAME_TYPES = ['TEXT_FRAME', 'THOUGHT_FRAME', 'UI_FRAME', 'ACTION_FRAME'];

export const sseHeaders = () => ({
  'Content-Type': 'text/event-stream',
  'Cache-Control': 'no-cache',
  Connection: 'keep-alive',
  'Access-Control-Allow-Origin': '*'
});

export const sendSSE = (res, type, data) => {
  const frame = {
    type,
    timestamp: new Date().toISOString(),
    payload: data
  };
  res.write(`data: ${JSON.stringify(frame)}\n\n`);
};

export const requireBridgeAuth = (expectedKey) => (req, res, next) => {
  if (!expectedKey) {
    return res.status(503).json({ error: 'Bridge API key is not configured.' });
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
  commands = []
}) => ({
  agentId,
  name,
  type,
  description,
  capabilities,
  streamUrl: './stream',
  actionUrl: './action',
  commandUrl: './commands/execute',
  frameSchema: FRAME_TYPES,
  maxUploadBytes: Number(process.env.AWWAL_MAX_ATTACHMENT_BYTES || 4 * 1024 * 1024),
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
    return await fetch(url, { ...options, signal: controller.signal });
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

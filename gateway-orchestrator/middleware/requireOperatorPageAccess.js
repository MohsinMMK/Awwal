import { config } from '../config.js';

export const normalizeRemoteAddress = (value) => String(value || '')
  .replace(/^::ffff:/, '')
  .replace(/^::1$/, '127.0.0.1');

export const isLocalRequest = (req) => {
  const forwardedFor = String(req.get('x-forwarded-for') || '')
    .split(',')
    .map((entry) => normalizeRemoteAddress(entry.trim()))
    .filter(Boolean);
  const candidates = [
    ...forwardedFor,
    normalizeRemoteAddress(req.ip),
    normalizeRemoteAddress(req.socket?.remoteAddress)
  ].filter(Boolean);
  return candidates.length > 0 && candidates.every((address) => (
    address === '127.0.0.1' ||
    address === 'localhost' ||
    address.startsWith('10.0.2.')
  ));
};

export function requireOperatorPageAccess(req, res, next) {
  if (!config.gatewayApiKey || isLocalRequest(req)) {
    return next();
  }
  const auth = req.headers.authorization || '';
  if (auth === `Bearer ${config.gatewayApiKey}`) {
    return next();
  }
  return res.status(403).type('text/plain').send(
    'Operator console requires local gateway access or Authorization: Bearer GATEWAY_API_KEY.'
  );
}
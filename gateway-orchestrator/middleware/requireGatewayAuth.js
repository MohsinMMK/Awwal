import { config } from '../config.js';

export function requireGatewayAuth(req, res, next) {
  const expected = config.gatewayApiKey;
  if (!expected) {
    return next();
  }
  const auth = req.headers.authorization || '';
  if (auth !== `Bearer ${expected}`) {
    return res.status(401).json({ error: 'Unauthorized' });
  }
  return next();
}
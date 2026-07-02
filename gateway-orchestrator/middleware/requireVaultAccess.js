import { config } from '../config.js';
import { requireGatewayAuth } from './requireGatewayAuth.js';
import { isLocalRequest } from './requireOperatorPageAccess.js';
import { isTrustedOrigin } from './requireTrustedOrigin.js';

export const requireVaultAccess = (req, res, next) => {
  const origin = req.get('origin');
  if (!isTrustedOrigin(origin)) {
    return res.status(403).json({ error: 'Origin is not allowed.' });
  }
  if (config.nodeEnv === 'development' && !isLocalRequest(req)) {
    return res.status(403).json({ error: 'Vault access is only available from the local Awwal app.' });
  }
  return requireGatewayAuth(req, res, next);
};

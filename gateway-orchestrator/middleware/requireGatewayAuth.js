import crypto from 'node:crypto';
import { config } from '../config.js';
import { db } from '../lib/sharedState.js';
import { authenticateDeviceToken, publicDevice } from '../lib/deviceCredentials.js';

const bearerToken = (req) => {
  const auth = String(req.headers.authorization || '');
  return auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
};

const safeEqual = (left, right) => {
  const leftBuffer = Buffer.from(String(left || ''));
  const rightBuffer = Buffer.from(String(right || ''));
  if (leftBuffer.length !== rightBuffer.length) return false;
  return crypto.timingSafeEqual(leftBuffer, rightBuffer);
};

export function authenticateGatewayRequest(req) {
  const token = bearerToken(req);
  if (!config.gatewayApiKey && !token) {
    return { type: 'operator', scopes: ['*'], developmentOpen: true };
  }
  if (config.gatewayApiKey && safeEqual(token, config.gatewayApiKey)) {
    return { type: 'operator', scopes: ['*'] };
  }
  const device = authenticateDeviceToken({ devices: db.devices, token });
  if (!device) return null;
  return {
    type: 'device',
    deviceId: device.deviceId,
    accountId: device.accountId || '',
    scopes: device.scopes || [],
    device: publicDevice(device)
  };
}

export function requireGatewayAuth(req, res, next) {
  return requirePhoneScope('gateway:read')(req, res, next);
}

export const requirePhoneScope = (scope) => (req, res, next) => {
  const authenticated = authenticateGatewayRequest(req);
  if (!authenticated) {
    return res.status(401).json({ error: 'Unauthorized' });
  }
  if (authenticated.type === 'operator') {
    if (!authenticated.developmentOpen && config.enableLegacyPhoneAuth === false) {
      return res.status(401).json({ error: 'Legacy phone authentication is disabled.' });
    }
  } else if (!authenticated.scopes.includes(scope)) {
    return res.status(403).json({ error: `Missing required scope: ${scope}` });
  }
  req.awwalAuth = authenticated;
  return next();
};

export function requireOperatorAuth(req, res, next) {
  const authenticated = authenticateGatewayRequest(req);
  if (!authenticated || authenticated.type !== 'operator') {
    return res.status(403).json({ error: 'Operator authorization is required.' });
  }
  req.awwalAuth = authenticated;
  return next();
}

export const requireGatewayScope = (scope) => (req, res, next) => {
  const authenticated = authenticateGatewayRequest(req);
  if (!authenticated) return res.status(401).json({ error: 'Unauthorized' });
  if (authenticated.type !== 'operator' && !authenticated.scopes.includes(scope)) {
    return res.status(403).json({ error: `Missing required scope: ${scope}` });
  }
  req.awwalAuth = authenticated;
  return next();
};

export const requireOwnerAuth = (req, res, next) => {
  const authenticated = authenticateGatewayRequest(req);
  if (!authenticated) return res.status(401).json({ error: 'Unauthorized' });
  if (authenticated.type !== 'operator' && !authenticated.scopes.includes('owner:manage')) {
    return res.status(403).json({ error: 'Owner authorization is required.' });
  }
  req.awwalAuth = authenticated;
  return next();
};

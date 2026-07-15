import crypto from 'node:crypto';
import { SignJWT } from 'jose';
import { validUuid } from '../lib/validation.js';

const OWNER_SCOPES = Object.freeze([
  'gateway:read',
  'chat:write',
  'agents:read',
  'agents:execute',
  'attachments:write',
  'owner:manage'
]);

export const createPairingService = ({ store, issuer, privateKey, keyId }) => ({
  async issueGrant({ gateway, account, deviceId, deviceLabel = 'Awwal device', now = Date.now() }) {
    if (!validUuid(deviceId)) throw new Error('deviceId must be a UUID.');
    if (gateway.ownerAccountId !== account.accountId) throw new Error('Gateway owner does not match account.');
    const jti = crypto.randomUUID();
    const expiresAt = now + 60_000;
    const grant = await new SignJWT({
      deviceId,
      deviceLabel: String(deviceLabel || 'Awwal device').trim().slice(0, 120),
      scopes: OWNER_SCOPES
    })
      .setProtectedHeader({ alg: 'EdDSA', kid: keyId, typ: 'awwal-pairing+jwt' })
      .setIssuer(issuer)
      .setAudience(gateway.gatewayId)
      .setSubject(account.accountId)
      .setJti(jti)
      .setIssuedAt(Math.floor(now / 1000))
      .setNotBefore(Math.floor(now / 1000) - 2)
      .setExpirationTime(Math.floor(expiresAt / 1000))
      .sign(privateKey);
    await store.recordPairing({
      jti,
      gatewayId: gateway.gatewayId,
      accountId: account.accountId,
      deviceId,
      expiresAt
    });
    return { grant, expiresAt, gatewayUrl: gateway.publicBaseUrl, gatewayId: gateway.gatewayId };
  }
});

export const ownerDeviceScopes = OWNER_SCOPES;

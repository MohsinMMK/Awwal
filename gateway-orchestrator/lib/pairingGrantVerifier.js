import crypto from 'node:crypto';
import { readFileSync } from 'node:fs';

const decodeJson = (value, label) => {
  try {
    return JSON.parse(Buffer.from(value, 'base64url').toString('utf8'));
  } catch {
    throw new Error(`Pairing grant has an invalid ${label}.`);
  }
};

const audienceMatches = (audience, expected) => (
  Array.isArray(audience) ? audience.includes(expected) : audience === expected
);

export const createPairingGrantVerifier = ({
  issuer,
  jwksUrl,
  jwksPath = '',
  gatewayId,
  ownerAccountId,
  fetchImpl = globalThis.fetch,
  cacheTtlMs = 5 * 60 * 1000,
  unknownKidRefreshMs = 30 * 1000
}) => {
  let cachedKeys = [];
  let cachedAt = 0;
  let lastForcedRefreshAt = 0;

  const loadKeys = async ({ force = false } = {}) => {
    if (!force && cachedKeys.length > 0 && Date.now() - cachedAt < cacheTtlMs) return cachedKeys;
    if (!jwksUrl) throw new Error('AWWAL_CONTROL_PLANE_JWKS_URL is not configured.');
    let payload = null;
    try {
      const response = await fetchImpl(jwksUrl, {
        headers: { Accept: 'application/json' },
        signal: AbortSignal.timeout(5000)
      });
      if (response.ok) payload = await response.json();
    } catch {
      // Fall back to the installer-pinned JWKS when Awwal Cloud is unavailable.
    }
    if (!payload && jwksPath) {
      try {
        payload = JSON.parse(readFileSync(jwksPath, 'utf8'));
      } catch {
        payload = null;
      }
    }
    if (!payload) throw new Error('Unable to load the Awwal Cloud signing keys.');
    cachedKeys = Array.isArray(payload?.keys) ? payload.keys : [];
    cachedAt = Date.now();
    if (cachedKeys.length === 0) throw new Error('Awwal Cloud returned no signing keys.');
    return cachedKeys;
  };

  return async (compactGrant, { now = Date.now() } = {}) => {
    const parts = String(compactGrant || '').split('.');
    if (parts.length !== 3) throw new Error('Pairing grant has an invalid format.');
    const [encodedHeader, encodedPayload, encodedSignature] = parts;
    const header = decodeJson(encodedHeader, 'header');
    const claims = decodeJson(encodedPayload, 'payload');
    if (header.alg !== 'EdDSA' || header.typ !== 'awwal-pairing+jwt' || !header.kid) {
      throw new Error('Pairing grant uses an unsupported signing algorithm.');
    }

    const findKey = (keys) => keys.find((candidate) => (
      candidate?.kid === header.kid &&
      candidate?.kty === 'OKP' &&
      candidate?.crv === 'Ed25519' &&
      candidate?.alg === 'EdDSA' &&
      candidate?.use === 'sig' &&
      !candidate?.d
    ));
    let jwk = findKey(await loadKeys());
    // After an Awwal Cloud key rotation the cached JWKS lacks the new kid; refetch at
    // most once per refresh window instead of rejecting grants until the cache expires.
    if (!jwk && Date.now() - Math.max(cachedAt, lastForcedRefreshAt) >= unknownKidRefreshMs) {
      lastForcedRefreshAt = Date.now();
      jwk = findKey(await loadKeys({ force: true }));
    }
    if (!jwk) throw new Error('Pairing grant signing key is unknown.');
    const key = crypto.createPublicKey({ key: jwk, format: 'jwk' });
    const signed = Buffer.from(`${encodedHeader}.${encodedPayload}`);
    const signature = Buffer.from(encodedSignature, 'base64url');
    if (!crypto.verify(null, signed, key, signature)) {
      throw new Error('Pairing grant signature is invalid.');
    }

    const nowSeconds = Math.floor(now / 1000);
    if (claims.iss !== issuer) throw new Error('Pairing grant issuer is invalid.');
    if (!gatewayId || !audienceMatches(claims.aud, gatewayId)) {
      throw new Error('Pairing grant is for a different gateway.');
    }
    const issuedAt = Number(claims.iat);
    const expiresAt = Number(claims.exp);
    const notBefore = claims.nbf == null ? null : Number(claims.nbf);
    if (!Number.isInteger(expiresAt) || nowSeconds >= expiresAt) {
      throw new Error('Pairing grant has expired.');
    }
    if (notBefore != null && (!Number.isInteger(notBefore) || nowSeconds < notBefore)) {
      throw new Error('Pairing grant is not active yet.');
    }
    if (
      !Number.isInteger(issuedAt) ||
      issuedAt > nowSeconds + 5 ||
      expiresAt <= issuedAt ||
      expiresAt - issuedAt > 60
    ) {
      throw new Error('Pairing grant lifetime is invalid.');
    }
    if (!claims.jti || !claims.sub || !claims.deviceId) {
      throw new Error('Pairing grant is missing required claims.');
    }
    const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    if (!uuidPattern.test(String(claims.jti)) || !uuidPattern.test(String(claims.deviceId))) {
      throw new Error('Pairing grant identifiers are invalid.');
    }
    if (ownerAccountId && claims.sub !== ownerAccountId) {
      throw new Error('Pairing grant owner does not match this gateway.');
    }
    return claims;
  };
};

import crypto from 'node:crypto';
import { readFileSync } from 'node:fs';

const readJson = (path) => JSON.parse(readFileSync(path, 'utf8'));

const previousJwks = (path) => {
  if (!path) return [];
  const payload = readJson(path);
  const keys = Array.isArray(payload) ? payload : payload.keys;
  return Array.isArray(keys) ? keys.filter((key) => key?.kty === 'OKP' && key?.crv === 'Ed25519') : [];
};

export const loadPairingKeys = ({
  privateKeyPath,
  publicJwkPath,
  previousJwksPath = '',
  keyId,
  allowEphemeral = false
}) => {
  if (privateKeyPath && publicJwkPath) {
    const privateKey = crypto.createPrivateKey(readFileSync(privateKeyPath, 'utf8'));
    const publicJwk = { ...readJson(publicJwkPath), kid: keyId, alg: 'EdDSA', use: 'sig' };
    return { privateKey, publicJwk, publicJwks: [publicJwk, ...previousJwks(previousJwksPath)] };
  }
  if (!allowEphemeral) throw new Error('Pairing signing keys are not configured.');
  const generated = crypto.generateKeyPairSync('ed25519');
  const publicJwk = {
    ...generated.publicKey.export({ format: 'jwk' }),
    kid: keyId,
    alg: 'EdDSA',
    use: 'sig'
  };
  return {
    privateKey: generated.privateKey,
    publicJwk,
    publicJwks: [publicJwk]
  };
};

export const signGatewayPayload = ({ privateKey, timestamp, body }) => (
  crypto.sign(null, Buffer.from(`${timestamp}.${body}`), privateKey).toString('base64url')
);

export const verifyGatewayPayload = ({ publicJwk, timestamp, body, signature }) => {
  try {
    const publicKey = crypto.createPublicKey({ key: publicJwk, format: 'jwk' });
    return crypto.verify(
      null,
      Buffer.from(`${timestamp}.${body}`),
      publicKey,
      Buffer.from(String(signature || ''), 'base64url')
    );
  } catch {
    return false;
  }
};

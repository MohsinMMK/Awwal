import { chmodSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

const serializePairingToken = (token) => ({
  tokenId: token.tokenId,
  label: token.label,
  secret: token.secret,
  secretHash: token.secretHash,
  agentType: token.agentType,
  capabilities: token.capabilities || [],
  createdAt: token.createdAt,
  claimedAt: token.claimedAt || null,
  revokedAt: token.revokedAt || null
});

export function createFileStore(filePath) {
  return {
    kind: 'file',
    async load(pairingTokens, { sanitizeCapabilities }) {
      try {
        const store = JSON.parse(readFileSync(filePath, 'utf8'));
        if (!Array.isArray(store.pairingTokens)) return;
        store.pairingTokens.forEach((token) => {
          if (!token?.tokenId || !token?.secretHash || token.revokedAt) return;
          pairingTokens.set(token.tokenId, {
            tokenId: token.tokenId,
            label: String(token.label || token.tokenId),
            secret: token.secret || '',
            secretHash: token.secretHash,
            agentType: String(token.agentType || 'hermes'),
            capabilities: sanitizeCapabilities(token.capabilities),
            createdAt: Number(token.createdAt) || Date.now(),
            claimedAt: token.claimedAt || null,
            revokedAt: null
          });
        });
      } catch (error) {
        if (error.code !== 'ENOENT') {
          console.warn(`[store:file] Unable to load ${filePath}: ${error.message}`);
        }
      }
    },
    async persist(pairingTokens) {
      const store = {
        version: 1,
        pairingTokens: Array.from(pairingTokens.values()).map(serializePairingToken)
      };
      mkdirSync(dirname(filePath), { recursive: true });
      writeFileSync(filePath, `${JSON.stringify(store, null, 2)}\n`, {
        encoding: 'utf8',
        mode: 0o600
      });
      chmodSync(filePath, 0o600);
    }
  };
}
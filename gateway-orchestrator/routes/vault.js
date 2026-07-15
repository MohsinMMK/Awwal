import crypto from 'node:crypto';
import { requireVaultAccess } from '../middleware/requireVaultAccess.js';
import { db, persistAuthState, recordAuditEvent, savePersistentStore } from '../lib/sharedState.js';
import { createPairingToken, publicPairingToken } from '../lib/agentRegistry.js';
import { sanitizeCapabilities } from '../lib/helpers.js';

export function registerVaultRoutes(app) {
  app.post('/api/vault/pairing-tokens', requireVaultAccess, async (req, res) => {
    const { label, agentType, capabilities = [] } = req.body || {};
    if (!label || !agentType) {
      return res.status(400).json({ error: 'label and agentType are required.' });
    }
    const token = createPairingToken({
      label,
      agentType,
      capabilities: sanitizeCapabilities(capabilities)
    });
    recordAuditEvent('vault.token.created', {
      tokenId: token.tokenId,
      label: token.label,
      agentType: token.agentType,
      capabilities: token.capabilities
    }, req);
    await persistAuthState();
    res.status(201).json(publicPairingToken(token, { includeSecret: true }));
  });

  app.get('/api/vault/pairing-tokens', requireVaultAccess, (_req, res) => {
    res.json({
      tokens: Array.from(db.pairingTokens.values()).map(publicPairingToken)
    });
  });

  app.patch('/api/vault/pairing-tokens/:tokenId', requireVaultAccess, async (req, res) => {
    const token = db.pairingTokens.get(req.params.tokenId);
    if (!token) {
      return res.status(404).json({ success: false, error: 'Pairing token not found.' });
    }
    const { label, agentType, capabilities } = req.body || {};
    if (typeof label === 'string' && label.trim()) {
      token.label = label.trim();
    }
    if (typeof agentType === 'string' && agentType.trim()) {
      token.agentType = agentType.trim();
    }
    if (Array.isArray(capabilities)) {
      token.capabilities = sanitizeCapabilities(capabilities);
    }
    recordAuditEvent('vault.token.updated', {
      tokenId: token.tokenId,
      label: token.label,
      agentType: token.agentType,
      capabilities: token.capabilities
    }, req);
    savePersistentStore();
    await persistAuthState();
    res.json({ success: true, token: publicPairingToken(token) });
  });

  app.post('/api/vault/pairing-tokens/:tokenId/regenerate', requireVaultAccess, async (req, res) => {
    const token = db.pairingTokens.get(req.params.tokenId);
    if (!token) {
      return res.status(404).json({ success: false, error: 'Pairing token not found.' });
    }
    const secret = `um_${crypto.randomBytes(18).toString('base64url')}`;
    token.secret = secret;
    token.secretHash = crypto.createHash('sha256').update(secret).digest('hex');
    token.claimedAt = null;
    recordAuditEvent('vault.token.regenerated', {
      tokenId: token.tokenId,
      label: token.label,
      agentType: token.agentType
    }, req);
    savePersistentStore();
    await persistAuthState();
    res.json({ success: true, token: publicPairingToken(token, { includeSecret: true }) });
  });

  app.post('/api/vault/revoke', requireVaultAccess, async (req, res) => {
    const { tokenId } = req.body || {};
    const token = db.pairingTokens.get(tokenId);
    if (!token) {
      return res.status(404).json({ success: false, error: 'Pairing token not found.' });
    }
    token.revokedAt = Date.now();
    db.pairingTokens.delete(tokenId);
    recordAuditEvent('vault.token.revoked', {
      tokenId,
      label: token.label,
      agentType: token.agentType
    }, req);
    savePersistentStore();
    await persistAuthState();
    res.json({ success: true });
  });
}

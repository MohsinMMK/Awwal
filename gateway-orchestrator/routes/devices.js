import { config } from '../config.js';
import { sendGatewayHeartbeat } from '../lib/heartbeat.js';
import {
  createDeviceCredential,
  createLocalRecoveryCode,
  consumeLocalRecoveryCode,
  normalizeDeviceScopes,
  pruneEphemeralAuthState,
  publicDevice
} from '../lib/deviceCredentials.js';
import { db, persistAuthState, recordAuditEvent } from '../lib/sharedState.js';
import { requireOperatorAuth, requireOwnerAuth } from '../middleware/requireGatewayAuth.js';
import { setupCodeRateLimiter } from '../middleware/rateLimit.js';
import { sendServiceUnavailable } from '../lib/httpErrors.js';

const gatewayBaseUrl = () => config.publicGatewayBaseUrl || `http://localhost:${config.port}`;

const deviceResponse = ({ token, device }) => ({
  gatewayId: db.gatewayIdentity.gatewayId || config.gatewayId,
  gatewayUrl: gatewayBaseUrl(),
  deviceId: device.deviceId,
  deviceToken: token,
  scopes: device.scopes,
  agentId: 'hermes',
  connectHermes: true
});

const validUuid = (value) => (
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
    .test(String(value || ''))
);

const reportPairingState = () => {
  const paired = Array.from(db.devices.values()).some((device) => !device.revokedAt);
  sendGatewayHeartbeat({ config, paired }).catch((error) => {
    console.warn(`[heartbeat] Unable to report device pairing error=${error?.name || 'Error'}`);
  });
};

export function registerDeviceRoutes(app, { verifyPairingGrant = null } = {}) {
  app.get('/.well-known/awwal-gateway', (_req, res) => {
    res.json({
      gatewayId: db.gatewayIdentity.gatewayId || config.gatewayId,
      apiVersion: '2026-07-15',
      pairing: Boolean(verifyPairingGrant),
      localRecovery: true,
      cloudIssuer: config.controlPlaneIssuer || '',
      healthUrl: `${gatewayBaseUrl()}/healthz`,
      readinessUrl: `${gatewayBaseUrl()}/readyz`
    });
  });

  app.post('/api/setup/exchange', setupCodeRateLimiter, async (req, res) => {
    if (!verifyPairingGrant) {
      return sendServiceUnavailable(res, {
        error: 'Cloud pairing is not configured on this gateway.',
        code: 'CLOUD_PAIRING_NOT_CONFIGURED',
        retryAfterSeconds: 300,
        requestId: req.awwalRequestId
      });
    }
    try {
      pruneEphemeralAuthState(db);
      const claims = await verifyPairingGrant(req.body?.grant);
      if (db.usedGrants.has(claims.jti)) {
        return res.status(409).json({ error: 'Pairing grant has already been used.' });
      }
      const ownerAccountId = db.gatewayIdentity.ownerAccountId || config.ownerAccountId;
      if (ownerAccountId && claims.sub !== ownerAccountId) {
        return res.status(403).json({ error: 'Pairing grant owner does not match this gateway.' });
      }
      const previous = db.devices.get(claims.deviceId) || null;
      const created = createDeviceCredential({
        devices: db.devices,
        deviceId: claims.deviceId,
        label: req.body?.label || claims.deviceLabel || 'Awwal device',
        accountId: claims.sub,
        scopes: normalizeDeviceScopes(claims.scopes)
      });
      db.usedGrants.set(claims.jti, Number(claims.exp) * 1000);
      try {
        await persistAuthState();
      } catch (error) {
        db.usedGrants.delete(claims.jti);
        if (previous) db.devices.set(claims.deviceId, previous);
        else db.devices.delete(claims.deviceId);
        // A storage fault is not a rejected grant; let the phone retry with a fresh grant.
        console.error(`[devices] Unable to persist paired device error=${error?.name || 'Error'}`);
        return res.status(500).json({ error: 'Unable to persist the paired device.' });
      }
      recordAuditEvent('device.paired', {
        deviceId: created.device.deviceId,
        accountId: claims.sub,
        method: 'cloud'
      }, req);
      reportPairingState();
      return res.status(201).json(deviceResponse(created));
    } catch (error) {
      console.warn(`[devices] Pairing grant exchange failed error=${error?.name || 'Error'}`);
      return res.status(400).json({ error: 'Unable to exchange pairing grant.', code: 'PAIRING_GRANT_REJECTED' });
    }
  });

  app.post('/api/setup/local-codes', requireOperatorAuth, async (req, res) => {
    pruneEphemeralAuthState(db);
    const created = createLocalRecoveryCode({
      localSetupCodes: db.localSetupCodes,
      gatewayUrl: gatewayBaseUrl(),
      label: req.body?.label
    });
    await persistAuthState();
    recordAuditEvent('device.recovery_code.created', { expiresAt: created.expiresAt }, req);
    res.status(201).json({
      code: created.code,
      expiresAt: created.expiresAt,
      gatewayUrl: created.gatewayUrl,
      httpsLink: `${created.gatewayUrl}/setup?code=${encodeURIComponent(created.code)}`
    });
  });

  app.post('/api/setup/local-exchange', setupCodeRateLimiter, async (req, res) => {
    pruneEphemeralAuthState(db);
    const requestedId = String(req.body?.deviceId || '').trim();
    if (requestedId && !validUuid(requestedId)) {
      return res.status(400).json({ error: 'deviceId must be a UUID.' });
    }
    const consumed = consumeLocalRecoveryCode({
      localSetupCodes: db.localSetupCodes,
      code: req.body?.code
    });
    if (!consumed) return res.status(404).json({ error: 'Recovery code is invalid or expired.' });
    const deviceId = requestedId || undefined;
    const previous = deviceId ? db.devices.get(deviceId) || null : null;
    const created = createDeviceCredential({
      devices: db.devices,
      deviceId,
      label: req.body?.label || consumed.label,
      accountId: db.gatewayIdentity.ownerAccountId || config.ownerAccountId
    });
    try {
      await persistAuthState();
    } catch (error) {
      db.localSetupCodes.set(consumed.codeHash, consumed);
      if (previous) db.devices.set(created.device.deviceId, previous);
      else db.devices.delete(created.device.deviceId);
      return res.status(500).json({ error: 'Unable to persist the recovered device.' });
    }
    recordAuditEvent('device.paired', {
      deviceId: created.device.deviceId,
      method: 'local_recovery'
    }, req);
    reportPairingState();
    res.status(201).json(deviceResponse(created));
  });

  app.post('/api/setup/migrate-device', requireOperatorAuth, async (req, res) => {
    const requestedId = String(req.body?.deviceId || '').trim();
    if (requestedId && !validUuid(requestedId)) {
      return res.status(400).json({ error: 'deviceId must be a UUID.' });
    }
    const previous = requestedId ? db.devices.get(requestedId) || null : null;
    const created = createDeviceCredential({
      devices: db.devices,
      deviceId: requestedId || undefined,
      label: req.body?.label || 'Migrated Awwal device',
      accountId: db.gatewayIdentity.ownerAccountId || config.ownerAccountId
    });
    try {
      await persistAuthState();
    } catch (error) {
      if (previous) db.devices.set(created.device.deviceId, previous);
      else db.devices.delete(created.device.deviceId);
      return res.status(500).json({ error: 'Unable to persist the migrated device.' });
    }
    recordAuditEvent('device.migrated', { deviceId: created.device.deviceId }, req);
    reportPairingState();
    res.status(201).json(deviceResponse(created));
  });

  app.get('/api/devices', requireOwnerAuth, (_req, res) => {
    res.json({
      devices: Array.from(db.devices.values())
        .filter((device) => !device.revokedAt)
        .map(publicDevice)
    });
  });

  app.delete('/api/devices/:deviceId', requireOwnerAuth, async (req, res) => {
    const device = db.devices.get(req.params.deviceId);
    if (!device) return res.status(404).json({ error: 'Device not found.' });
    device.revokedAt = Date.now();
    await persistAuthState();
    recordAuditEvent('device.revoked', { deviceId: device.deviceId }, req);
    reportPairingState();
    res.json({ success: true });
  });
}

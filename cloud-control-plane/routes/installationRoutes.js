import { randomOpaqueToken, sha256, validUuid } from '../lib/validation.js';
import { publicInstallation } from '../services/installationService.js';

const installerToken = (req) => {
  const authorization = String(req.get('authorization') || '');
  return authorization.startsWith('Bearer ') ? authorization.slice(7).trim() : '';
};

export function registerInstallationRoutes(app, {
  config,
  store,
  requireAccount,
  installationService,
  pairingService,
  verifyGatewayPayload,
  rateLimiter
}) {
  app.post('/v1/installations', requireAccount, async (req, res) => {
    try {
      const created = await installationService.create({
        ownerAccountId: req.account.accountId,
        domain: req.body?.domain,
        mode: req.body?.mode
      });
      const { enrollmentToken: _secret, ...response } = created;
      res.status(201).json(response);
    } catch (error) {
      res.status(400).json({ error: error.message || 'Unable to create installation.' });
    }
  });

  app.get('/v1/installations/:installationId', requireAccount, async (req, res) => {
    if (!validUuid(req.params.installationId)) return res.status(400).json({ error: 'Installation id is invalid.' });
    const installation = await store.getInstallationForOwner(req.params.installationId, req.account.accountId);
    if (!installation) return res.status(404).json({ error: 'Installation not found.' });
    res.json(publicInstallation(installation));
  });

  app.post('/v1/gateways/enroll', rateLimiter, async (req, res) => {
    const installation = await installationService.authenticateInstaller(installerToken(req));
    if (!installation) return res.status(401).json({ error: 'Enrollment capability is invalid or expired.' });
    try {
      const gateway = await installationService.enroll({
        installation,
        gatewayId: req.body?.gatewayId,
        publicJwk: req.body?.publicJwk,
        publicBaseUrl: req.body?.publicBaseUrl,
        version: req.body?.version
      });
      const statusToken = randomOpaqueToken('aws_');
      const statusTokenExpiresAt = Date.now() + 7 * 24 * 60 * 60 * 1000;
      await store.updateInstallation(installation.installationId, {
        statusTokenHash: sha256(statusToken),
        statusTokenExpiresAt
      });
      res.status(201).json({
        installationId: installation.installationId,
        gatewayId: gateway.gatewayId,
        ownerAccountId: gateway.ownerAccountId,
        publicBaseUrl: gateway.publicBaseUrl,
        controlPlaneIssuer: config.publicUrl,
        jwksUrl: `${config.publicUrl}/.well-known/jwks.json`,
        heartbeatUrl: `${config.publicUrl}/v1/gateways/${gateway.gatewayId}/heartbeat`,
        statusToken,
        statusTokenExpiresAt
      });
    } catch (error) {
      res.status(400).json({ error: error.message || 'Unable to enroll gateway.' });
    }
  });

  app.post('/v1/installations/:installationId/status', rateLimiter, async (req, res) => {
    const installation = await installationService.authenticateStatusToken(installerToken(req));
    if (!installation || installation.installationId !== req.params.installationId) {
      return res.status(401).json({ error: 'Enrollment capability is invalid or expired.' });
    }
    try {
      const updated = await installationService.updateStage({
        installation,
        state: req.body?.state,
        errorCode: req.body?.errorCode
      });
      res.json(updated);
    } catch (error) {
      res.status(400).json({ error: error.message || 'Unable to update installation.' });
    }
  });

  app.get('/v1/gateways', requireAccount, async (req, res) => {
    const gateways = await store.listGatewaysForOwner(req.account.accountId);
    res.json({ gateways: gateways.map((gateway) => ({
      gatewayId: gateway.gatewayId,
      domain: gateway.domain,
      publicBaseUrl: gateway.publicBaseUrl,
      version: gateway.version,
      readiness: gateway.readiness,
      errorCode: gateway.errorCode || '',
      lastSeenAt: gateway.lastSeenAt
    })) });
  });

  app.delete('/v1/gateways/:gatewayId', requireAccount, async (req, res) => {
    if (!validUuid(req.params.gatewayId)) return res.status(400).json({ error: 'Gateway id is invalid.' });
    const removed = await store.unclaimGateway(req.params.gatewayId, req.account.accountId);
    if (!removed) return res.status(404).json({ error: 'Gateway not found.' });
    res.json({ success: true, dataDeletedFromVps: false });
  });

  app.delete('/v1/account', requireAccount, async (req, res) => {
    await store.deleteAccount(req.account.accountId);
    res.clearCookie('awwal_access');
    res.clearCookie('awwal_refresh');
    res.json({ success: true, dataDeletedFromVps: false });
  });

  app.post('/v1/gateways/:gatewayId/pairing-grants', requireAccount, rateLimiter, async (req, res) => {
    if (!validUuid(req.params.gatewayId)) return res.status(400).json({ error: 'Gateway id is invalid.' });
    if (Date.now() - req.account.lastAuthAt > 5 * 60 * 1000) {
      return res.status(401).json({ error: 'Recent sign-in is required before pairing a device.', code: 'reauth_required' });
    }
    const gateway = await store.getGatewayForOwner(req.params.gatewayId, req.account.accountId);
    if (!gateway) return res.status(404).json({ error: 'Gateway not found.' });
    if (!['gateway_ready', 'hermes_ready', 'paired'].includes(gateway.readiness)) {
      return res.status(409).json({ error: 'Gateway is not ready for pairing.' });
    }
    try {
      const grant = await pairingService.issueGrant({
        gateway,
        account: req.account,
        deviceId: req.body?.deviceId,
        deviceLabel: req.body?.deviceLabel
      });
      res.status(201).json(grant);
    } catch (error) {
      res.status(400).json({ error: error.message || 'Unable to create pairing grant.' });
    }
  });

  app.post('/v1/gateways/:gatewayId/heartbeat', rateLimiter, async (req, res) => {
    if (!validUuid(req.params.gatewayId)) return res.status(400).json({ error: 'Gateway id is invalid.' });
    const gateway = await store.getGateway(req.params.gatewayId);
    if (!gateway) return res.status(404).json({ error: 'Gateway not found.' });
    const timestamp = Number(req.get('x-awwal-timestamp'));
    const signature = req.get('x-awwal-signature');
    if (!timestamp || Math.abs(Date.now() - timestamp) > 5 * 60 * 1000) {
      return res.status(401).json({ error: 'Heartbeat timestamp is invalid.' });
    }
    if (!verifyGatewayPayload({
      publicJwk: gateway.publicJwk,
      timestamp,
      body: req.rawBody || JSON.stringify(req.body || {}),
      signature
    })) {
      return res.status(401).json({ error: 'Heartbeat signature is invalid.' });
    }
    const readiness = ['server_seen', 'dns_waiting', 'tls_waiting', 'gateway_ready', 'hermes_ready', 'paired', 'failed']
      .includes(req.body?.readiness) ? req.body.readiness : gateway.readiness;
    const updated = await store.updateGateway(gateway.gatewayId, {
      version: String(req.body?.version || gateway.version).slice(0, 80),
      readiness,
      errorCode: String(req.body?.errorCode || '').slice(0, 80),
      lastSeenAt: new Date().toISOString()
    });
    await store.updateInstallation(gateway.installationId, {
      state: readiness,
      errorCode: updated.errorCode
    });
    res.json({ accepted: true, lastSeenAt: updated.lastSeenAt });
  });
}

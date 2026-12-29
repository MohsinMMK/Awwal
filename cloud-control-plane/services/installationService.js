import crypto from 'node:crypto';
import { normalizeDomain, randomOpaqueToken, sha256, validPublicDomain, validUuid } from '../lib/validation.js';

const INSTALLATION_TTL_MS = 10 * 60 * 1000;
const INSTALLATION_STATES = new Set([
  'created',
  'server_seen',
  'dns_waiting',
  'tls_waiting',
  'gateway_ready',
  'hermes_ready',
  'paired',
  'failed'
]);

const READY_STATES = new Set(['hermes_ready', 'paired']);
const HEARTBEAT_FRESH_MS = 6 * 60 * 1000;

const shellQuote = (value) => `'${String(value).replace(/'/g, `'"'"'`)}'`;

export const publicInstallation = (installation) => ({
  installationId: installation.installationId,
  domain: installation.domain,
  mode: installation.mode,
  state: installation.state,
  errorCode: installation.errorCode || '',
  gatewayId: installation.gatewayId || '',
  expiresAt: installation.enrollmentExpiresAt,
  updatedAt: installation.updatedAt
});

export const createInstallationService = ({ store, publicUrl, installerSha256 }) => ({
  async create({ ownerAccountId, domain, mode }) {
    const existingGateways = await store.listGatewaysForOwner(ownerAccountId);
    if (existingGateways.length > 0) {
      throw new Error('This release supports one claimed VPS per Awwal account.');
    }
    const activeInstallation = await store.getActiveInstallationForOwner(ownerAccountId, Date.now());
    if (activeInstallation) {
      throw new Error('An Awwal VPS installation is already active for this account.');
    }
    const normalizedDomain = normalizeDomain(domain);
    if (!validPublicDomain(normalizedDomain)) throw new Error('A public fully-qualified domain is required.');
    if (!['bundled', 'existing'].includes(mode)) throw new Error('mode must be bundled or existing.');
    const installationId = crypto.randomUUID();
    const enrollmentToken = randomOpaqueToken('awe_');
    const enrollmentExpiresAt = Date.now() + INSTALLATION_TTL_MS;
    const installation = await store.createInstallation({
      installationId,
      ownerAccountId,
      domain: normalizedDomain,
      mode,
      enrollmentTokenHash: sha256(enrollmentToken),
      enrollmentExpiresAt,
      state: 'created',
      errorCode: '',
      gatewayId: '',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    });
    const installBody = [
      'tmp=$(mktemp)',
      'trap \'rm -f "$tmp"\' EXIT',
      `curl -fsSL ${shellQuote(`${publicUrl}/install.sh`)} -o "$tmp"`,
      `printf '%s  %s\\n' ${shellQuote(installerSha256)} "$tmp" | sha256sum -c -`,
      `sudo bash "$tmp" --enroll ${shellQuote(enrollmentToken)} --domain ${shellQuote(normalizedDomain)} --mode ${shellQuote(mode)}`
    ].join('; ');
    const command = `sh -ceu ${shellQuote(installBody)}`;
    return { ...publicInstallation(installation), command, enrollmentToken };
  },

  async authenticateInstaller(enrollmentToken) {
    const installation = await store.getInstallationByTokenHash(sha256(enrollmentToken));
    if (
      !installation ||
      installation.state === 'failed' ||
      Date.now() >= installation.enrollmentExpiresAt
    ) return null;
    return installation;
  },

  async authenticateStatusToken(statusToken) {
    const tokenHash = sha256(statusToken);
    if (typeof store.getInstallationByStatusTokenHash !== 'function') return null;
    const matched = await store.getInstallationByStatusTokenHash(tokenHash);
    if (!matched || !matched.statusTokenExpiresAt || Date.now() >= matched.statusTokenExpiresAt) return null;
    return matched;
  },

  async enroll({ installation, gatewayId, publicJwk, publicBaseUrl, version = '' }) {
    if (!validUuid(gatewayId)) throw new Error('gatewayId must be a UUID.');
    if (
      publicJwk?.kty !== 'OKP' ||
      publicJwk?.crv !== 'Ed25519' ||
      typeof publicJwk?.x !== 'string' ||
      !/^[A-Za-z0-9_-]{40,60}$/.test(publicJwk.x) ||
      publicJwk.d
    ) {
      throw new Error('Gateway public identity must be an Ed25519 JWK.');
    }
    const expectedBaseUrl = `https://${installation.domain}`;
    if (String(publicBaseUrl || '').replace(/\/+$/, '') !== expectedBaseUrl) {
      throw new Error('Gateway URL does not match the requested installation domain.');
    }
    const existing = await store.getGateway(gatewayId);
    if (existing) {
      if (existing.installationId !== installation.installationId) throw new Error('Gateway identity is already claimed.');
      return existing;
    }
    const ownerGateways = await store.listGatewaysForOwner(installation.ownerAccountId);
    if (ownerGateways.length > 0) {
      throw new Error('This Awwal account already owns a Gateway.');
    }
    return store.enrollGateway({
      installationId: installation.installationId,
      gateway: {
        gatewayId,
        ownerAccountId: installation.ownerAccountId,
        installationId: installation.installationId,
        domain: installation.domain,
        publicBaseUrl: expectedBaseUrl,
        publicJwk,
        version,
        readiness: 'server_seen',
        errorCode: '',
        lastSeenAt: null,
        claimedAt: new Date().toISOString()
      }
    });
  },

  async updateStage({ installation, state, errorCode = '' }) {
    if (!INSTALLATION_STATES.has(state)) throw new Error('Installation state is invalid.');
    let verifiedState = state;
    let verifiedError = String(errorCode || '').trim().slice(0, 80);
    const gateway = installation.gatewayId ? await store.getGateway(installation.gatewayId) : null;
    const lastSeen = Date.parse(gateway?.lastSeenAt || '');
    // Only a signed heartbeat can set these readiness values, so they prove the Gateway is up.
    const signedReady = READY_STATES.has(gateway?.readiness) &&
      Number.isFinite(lastSeen) && Date.now() - lastSeen < HEARTBEAT_FRESH_MS;
    if (READY_STATES.has(state) && !signedReady) {
      verifiedState = 'gateway_ready';
      verifiedError = 'awaiting_signed_heartbeat';
    }
    await store.updateInstallation(installation.installationId, {
      state: verifiedState,
      errorCode: verifiedError
    });
    // An unsigned installer post never overwrites readiness that a recent signed heartbeat set.
    if (gateway && !signedReady) {
      await store.updateGateway(installation.gatewayId, {
        readiness: verifiedState,
        errorCode: verifiedError,
        lastSeenAt: new Date().toISOString()
      });
    }
    return { state: verifiedState, errorCode: verifiedError };
  }
});

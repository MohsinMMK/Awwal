import crypto from 'node:crypto';

const copy = (value) => value == null ? value : structuredClone(value);

export const createMemoryStore = ({ invites = [] } = {}) => {
  const state = {
    accounts: new Map(),
    identities: new Map(),
    sessions: new Map(),
    magicLinks: new Map(),
    installations: new Map(),
    gateways: new Map(),
    invites: new Set(invites.map((item) => String(item).toLowerCase())),
    pairingAudit: []
  };

  return {
    kind: 'memory',
    state,
    async init() {},
    async healthCheck() { return true; },
    async isInviteAllowed(email) {
      return state.invites.has(String(email).toLowerCase());
    },
    async getAccount(accountId) {
      return copy(state.accounts.get(accountId) || null);
    },
    async upsertAccount({ provider, subject, email, displayName = '' }) {
      const identityKey = `${provider}:${subject}`;
      let accountId = state.identities.get(identityKey);
      if (!accountId) {
        accountId = Array.from(state.accounts.values())
          .find((account) => account.email.toLowerCase() === email.toLowerCase())
          ?.accountId;
      }
      if (!accountId) {
        accountId = crypto.randomUUID();
      }
      state.identities.set(identityKey, accountId);
      const existing = state.accounts.get(accountId) || {};
      const account = {
        accountId,
        email,
        displayName: displayName || existing.displayName || '',
        createdAt: existing.createdAt || new Date().toISOString()
      };
      state.accounts.set(accountId, account);
      return copy(account);
    },
    async createRefreshSession(session) {
      state.sessions.set(session.sessionId, copy(session));
    },
    async rotateRefreshSession({ sessionId, currentHash, nextHash, expiresAt }) {
      const session = state.sessions.get(sessionId);
      if (!session || session.revokedAt || session.tokenHash !== currentHash || Date.now() >= session.expiresAt) return null;
      session.tokenHash = nextHash;
      session.expiresAt = expiresAt;
      return copy(session);
    },
    async isSessionActive({ sessionId, accountId, now }) {
      const session = state.sessions.get(sessionId);
      return Boolean(session && session.accountId === accountId && !session.revokedAt &&
        session.expiresAt > now && state.accounts.has(accountId));
    },
    async revokeRefreshSession(sessionId, tokenHash) {
      const session = state.sessions.get(sessionId);
      if (session && session.tokenHash === tokenHash) session.revokedAt = Date.now();
    },
    async createMagicLink(link) {
      state.magicLinks.set(link.tokenHash, copy(link));
    },
    async consumeMagicLink(tokenHash) {
      const link = state.magicLinks.get(tokenHash);
      state.magicLinks.delete(tokenHash);
      if (!link || Date.now() >= link.expiresAt) return null;
      return copy(link);
    },
    async createInstallation(installation) {
      state.installations.set(installation.installationId, copy(installation));
      return copy(installation);
    },
    async getInstallationForOwner(installationId, ownerAccountId) {
      const installation = state.installations.get(installationId);
      return installation?.ownerAccountId === ownerAccountId ? copy(installation) : null;
    },
    async getActiveInstallationForOwner(ownerAccountId, now) {
      const installation = Array.from(state.installations.values()).find((candidate) => (
        candidate.ownerAccountId === ownerAccountId &&
        candidate.state !== 'failed' &&
        candidate.enrollmentExpiresAt > now
      ));
      return copy(installation || null);
    },
    async getInstallationByTokenHash(tokenHash) {
      const installation = Array.from(state.installations.values())
        .find((candidate) => candidate.enrollmentTokenHash === tokenHash);
      return copy(installation || null);
    },
    async getInstallationByStatusTokenHash(tokenHash) {
      const installation = Array.from(state.installations.values())
        .find((candidate) => candidate.statusTokenHash === tokenHash);
      return copy(installation || null);
    },
    async updateInstallation(installationId, patch) {
      const installation = state.installations.get(installationId);
      if (!installation) return null;
      Object.assign(installation, copy(patch), { updatedAt: new Date().toISOString() });
      return copy(installation);
    },
    async enrollGateway({ installationId, gateway }) {
      const installation = state.installations.get(installationId);
      if (!installation) return null;
      if (Array.from(state.gateways.values()).some((candidate) => candidate.ownerAccountId === gateway.ownerAccountId)) {
        throw new Error('This Awwal account already owns a Gateway.');
      }
      state.gateways.set(gateway.gatewayId, copy(gateway));
      installation.gatewayId = gateway.gatewayId;
      installation.state = 'server_seen';
      installation.updatedAt = new Date().toISOString();
      return copy(gateway);
    },
    async getGateway(gatewayId) {
      return copy(state.gateways.get(gatewayId) || null);
    },
    async getGatewayForOwner(gatewayId, ownerAccountId) {
      const gateway = state.gateways.get(gatewayId);
      return gateway?.ownerAccountId === ownerAccountId ? copy(gateway) : null;
    },
    async listGatewaysForOwner(ownerAccountId) {
      return Array.from(state.gateways.values())
        .filter((gateway) => gateway.ownerAccountId === ownerAccountId)
        .map(copy);
    },
    async unclaimGateway(gatewayId, ownerAccountId) {
      const gateway = state.gateways.get(gatewayId);
      if (!gateway || gateway.ownerAccountId !== ownerAccountId) return false;
      state.gateways.delete(gatewayId);
      state.pairingAudit = state.pairingAudit.filter((event) => event.gatewayId !== gatewayId);
      const installation = state.installations.get(gateway.installationId);
      if (installation) {
        installation.gatewayId = '';
        installation.state = 'failed';
        installation.errorCode = 'unclaimed';
      }
      return true;
    },
    async deleteAccount(accountId) {
      if (!state.accounts.has(accountId)) return false;
      state.accounts.delete(accountId);
      for (const [key, value] of state.identities.entries()) if (value === accountId) state.identities.delete(key);
      for (const [key, value] of state.sessions.entries()) if (value.accountId === accountId) state.sessions.delete(key);
      for (const [key, value] of state.installations.entries()) if (value.ownerAccountId === accountId) state.installations.delete(key);
      for (const [key, value] of state.gateways.entries()) if (value.ownerAccountId === accountId) state.gateways.delete(key);
      state.pairingAudit = state.pairingAudit.filter((event) => event.accountId !== accountId);
      return true;
    },
    async updateGateway(gatewayId, patch) {
      const gateway = state.gateways.get(gatewayId);
      if (!gateway) return null;
      Object.assign(gateway, copy(patch));
      return copy(gateway);
    },
    async recordPairing(event) {
      state.pairingAudit.push(copy(event));
    },
    async close() {}
  };
};

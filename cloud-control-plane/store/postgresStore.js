import crypto from 'node:crypto';
import pg from 'pg';

const rowToAccount = (row) => row ? ({
  accountId: row.account_id,
  email: row.email,
  displayName: row.display_name || '',
  createdAt: row.created_at
}) : null;

const rowToInstallation = (row) => row ? ({
  installationId: row.installation_id,
  ownerAccountId: row.owner_account_id,
  domain: row.domain,
  mode: row.mode,
  enrollmentTokenHash: row.enrollment_token_hash,
  enrollmentExpiresAt: Number(row.enrollment_expires_at),
  statusTokenHash: row.status_token_hash || '',
  statusTokenExpiresAt: row.status_token_expires_at == null ? null : Number(row.status_token_expires_at),
  state: row.state,
  errorCode: row.error_code || '',
  gatewayId: row.gateway_id || '',
  createdAt: row.created_at,
  updatedAt: row.updated_at
}) : null;

const rowToGateway = (row) => row ? ({
  gatewayId: row.gateway_id,
  ownerAccountId: row.owner_account_id,
  installationId: row.installation_id,
  domain: row.domain,
  publicBaseUrl: row.public_base_url,
  publicJwk: row.public_jwk,
  version: row.version || '',
  readiness: row.readiness || 'server_seen',
  errorCode: row.error_code || '',
  lastSeenAt: row.last_seen_at || null,
  claimedAt: row.claimed_at
}) : null;

export const createPostgresStore = (databaseUrl) => {
  const pool = new pg.Pool({ connectionString: databaseUrl });
  pool.on('error', (error) => {
    console.error(`[awwal-cloud] idle PostgreSQL client failed error=${error?.name || 'Error'}`);
  });
  return {
    kind: 'postgres',
    async healthCheck() {
      await pool.query('SELECT 1');
      return true;
    },
    async init() {
      await pool.query(`
        CREATE TABLE IF NOT EXISTS cloud_accounts (
          account_id UUID PRIMARY KEY,
          email TEXT NOT NULL,
          display_name TEXT NOT NULL DEFAULT '',
          created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
        );
        CREATE UNIQUE INDEX IF NOT EXISTS cloud_accounts_email_idx ON cloud_accounts (LOWER(email));
        CREATE TABLE IF NOT EXISTS cloud_identities (
          provider TEXT NOT NULL,
          subject TEXT NOT NULL,
          account_id UUID NOT NULL REFERENCES cloud_accounts(account_id) ON DELETE CASCADE,
          PRIMARY KEY (provider, subject)
        );
        CREATE TABLE IF NOT EXISTS cloud_refresh_sessions (
          session_id UUID PRIMARY KEY,
          account_id UUID NOT NULL REFERENCES cloud_accounts(account_id) ON DELETE CASCADE,
          token_hash TEXT NOT NULL UNIQUE,
          expires_at BIGINT NOT NULL,
          last_auth_at BIGINT NOT NULL,
          revoked_at BIGINT
        );
        CREATE TABLE IF NOT EXISTS cloud_magic_links (
          token_hash TEXT PRIMARY KEY,
          email TEXT NOT NULL,
          expires_at BIGINT NOT NULL,
          created_at BIGINT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS cloud_invites (
          email TEXT PRIMARY KEY,
          created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
          used_at TIMESTAMPTZ
        );
        CREATE TABLE IF NOT EXISTS cloud_installations (
          installation_id UUID PRIMARY KEY,
          owner_account_id UUID NOT NULL REFERENCES cloud_accounts(account_id) ON DELETE CASCADE,
          domain TEXT NOT NULL,
          mode TEXT NOT NULL,
          enrollment_token_hash TEXT NOT NULL UNIQUE,
          enrollment_expires_at BIGINT NOT NULL,
          status_token_hash TEXT NOT NULL DEFAULT '',
          status_token_expires_at BIGINT,
          state TEXT NOT NULL,
          error_code TEXT NOT NULL DEFAULT '',
          gateway_id UUID,
          created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
          updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
        );
        CREATE TABLE IF NOT EXISTS cloud_gateways (
          gateway_id UUID PRIMARY KEY,
          owner_account_id UUID NOT NULL REFERENCES cloud_accounts(account_id) ON DELETE CASCADE,
          installation_id UUID NOT NULL REFERENCES cloud_installations(installation_id) ON DELETE CASCADE,
          domain TEXT NOT NULL UNIQUE,
          public_base_url TEXT NOT NULL,
          public_jwk JSONB NOT NULL,
          version TEXT NOT NULL DEFAULT '',
          readiness TEXT NOT NULL DEFAULT 'server_seen',
          error_code TEXT NOT NULL DEFAULT '',
          last_seen_at TIMESTAMPTZ,
          claimed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
        );
        CREATE TABLE IF NOT EXISTS cloud_pairing_audit (
          jti UUID PRIMARY KEY,
          gateway_id UUID NOT NULL REFERENCES cloud_gateways(gateway_id) ON DELETE CASCADE,
          account_id UUID NOT NULL REFERENCES cloud_accounts(account_id) ON DELETE CASCADE,
          device_id UUID NOT NULL,
          created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
          expires_at BIGINT NOT NULL
        )
      `);
      await pool.query('CREATE UNIQUE INDEX IF NOT EXISTS cloud_gateways_owner_idx ON cloud_gateways (owner_account_id)');
      await pool.query("ALTER TABLE cloud_installations ADD COLUMN IF NOT EXISTS status_token_hash TEXT NOT NULL DEFAULT ''");
      await pool.query('ALTER TABLE cloud_installations ADD COLUMN IF NOT EXISTS status_token_expires_at BIGINT');
      await pool.query(`
        CREATE INDEX IF NOT EXISTS cloud_installations_status_token_idx ON cloud_installations (status_token_hash);
        CREATE INDEX IF NOT EXISTS cloud_installations_owner_idx ON cloud_installations (owner_account_id);
        CREATE INDEX IF NOT EXISTS cloud_refresh_sessions_account_idx ON cloud_refresh_sessions (account_id);
        CREATE INDEX IF NOT EXISTS cloud_refresh_sessions_expiry_idx ON cloud_refresh_sessions (expires_at);
        CREATE INDEX IF NOT EXISTS cloud_magic_links_expiry_idx ON cloud_magic_links (expires_at);
        CREATE INDEX IF NOT EXISTS cloud_pairing_audit_account_idx ON cloud_pairing_audit (account_id);
        CREATE INDEX IF NOT EXISTS cloud_pairing_audit_gateway_idx ON cloud_pairing_audit (gateway_id);
        CREATE INDEX IF NOT EXISTS cloud_invites_email_lower_idx ON cloud_invites (LOWER(email))
      `);
      await pool.query('ALTER TABLE cloud_gateways DROP CONSTRAINT IF EXISTS cloud_gateways_installation_id_fkey');
      await pool.query(`
        ALTER TABLE cloud_gateways
        ADD CONSTRAINT cloud_gateways_installation_id_fkey
        FOREIGN KEY (installation_id) REFERENCES cloud_installations(installation_id) ON DELETE CASCADE
      `);
    },
    async isInviteAllowed(email) {
      const result = await pool.query('SELECT 1 FROM cloud_invites WHERE LOWER(email) = LOWER($1) LIMIT 1', [email]);
      return result.rowCount > 0;
    },
    async getAccount(accountId) {
      const result = await pool.query('SELECT * FROM cloud_accounts WHERE account_id=$1', [accountId]);
      return rowToAccount(result.rows[0]);
    },
    async upsertAccount({ provider, subject, email, displayName = '' }) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const identity = await client.query(
          `SELECT a.* FROM cloud_identities i
           JOIN cloud_accounts a ON a.account_id = i.account_id
           WHERE i.provider = $1 AND i.subject = $2`,
          [provider, subject]
        );
        if (identity.rows[0]) {
          const updated = await client.query(
            `UPDATE cloud_accounts SET email=$2, display_name=CASE WHEN $3='' THEN display_name ELSE $3 END
             WHERE account_id=$1 RETURNING *`,
            [identity.rows[0].account_id, email, displayName]
          );
          await client.query('COMMIT');
          return rowToAccount(updated.rows[0]);
        }
        const existingEmail = await client.query('SELECT * FROM cloud_accounts WHERE LOWER(email)=LOWER($1) LIMIT 1', [email]);
        const accountId = existingEmail.rows[0]?.account_id || crypto.randomUUID();
        if (!existingEmail.rows[0]) {
          await client.query(
            'INSERT INTO cloud_accounts (account_id,email,display_name) VALUES ($1,$2,$3)',
            [accountId, email, displayName]
          );
        }
        await client.query(
          'INSERT INTO cloud_identities (provider,subject,account_id) VALUES ($1,$2,$3)',
          [provider, subject, accountId]
        );
        await client.query('COMMIT');
        const result = await pool.query('SELECT * FROM cloud_accounts WHERE account_id=$1', [accountId]);
        return rowToAccount(result.rows[0]);
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    async createRefreshSession(session) {
      // Expired sessions can never be rotated again; removing them keeps the table bounded.
      await pool.query('DELETE FROM cloud_refresh_sessions WHERE expires_at<=$1', [Date.now()]);
      await pool.query(
        `INSERT INTO cloud_refresh_sessions (session_id,account_id,token_hash,expires_at,last_auth_at,revoked_at)
         VALUES ($1,$2,$3,$4,$5,NULL)`,
        [session.sessionId, session.accountId, session.tokenHash, session.expiresAt, session.lastAuthAt]
      );
    },
    async rotateRefreshSession({ sessionId, currentHash, nextHash, expiresAt }) {
      const result = await pool.query(
        `UPDATE cloud_refresh_sessions SET token_hash=$3, expires_at=$4
         WHERE session_id=$1 AND token_hash=$2 AND revoked_at IS NULL AND expires_at>$5
         RETURNING *`,
        [sessionId, currentHash, nextHash, expiresAt, Date.now()]
      );
      const row = result.rows[0];
      return row ? {
        sessionId: row.session_id,
        accountId: row.account_id,
        tokenHash: row.token_hash,
        expiresAt: Number(row.expires_at),
        lastAuthAt: Number(row.last_auth_at)
      } : null;
    },
    async isSessionActive({ sessionId, accountId, now }) {
      const result = await pool.query(
        'SELECT 1 FROM cloud_refresh_sessions WHERE session_id=$1 AND account_id=$2 AND revoked_at IS NULL AND expires_at>$3',
        [sessionId, accountId, now]
      );
      return result.rowCount > 0;
    },
    async revokeRefreshSession(sessionId, tokenHash) {
      await pool.query('UPDATE cloud_refresh_sessions SET revoked_at=$2 WHERE session_id=$1 AND token_hash=$3', [sessionId, Date.now(), tokenHash]);
    },
    async createMagicLink(link) {
      await pool.query('DELETE FROM cloud_magic_links WHERE expires_at<=$1', [Date.now()]);
      await pool.query(
        'INSERT INTO cloud_magic_links (token_hash,email,expires_at,created_at) VALUES ($1,$2,$3,$4)',
        [link.tokenHash, link.email, link.expiresAt, link.createdAt]
      );
    },
    async consumeMagicLink(tokenHash) {
      const result = await pool.query(
        'DELETE FROM cloud_magic_links WHERE token_hash=$1 AND expires_at>$2 RETURNING *',
        [tokenHash, Date.now()]
      );
      const row = result.rows[0];
      return row ? { tokenHash: row.token_hash, email: row.email, expiresAt: Number(row.expires_at) } : null;
    },
    async createInstallation(installation) {
      const result = await pool.query(
        `INSERT INTO cloud_installations (
          installation_id,owner_account_id,domain,mode,enrollment_token_hash,
          enrollment_expires_at,state,error_code,gateway_id,created_at,updated_at
        ) VALUES ($1,$2,$3,$4,$5,$6,$7,'',NULL,NOW(),NOW()) RETURNING *`,
        [
          installation.installationId,
          installation.ownerAccountId,
          installation.domain,
          installation.mode,
          installation.enrollmentTokenHash,
          installation.enrollmentExpiresAt,
          installation.state
        ]
      );
      return rowToInstallation(result.rows[0]);
    },
    async getInstallationForOwner(installationId, ownerAccountId) {
      const result = await pool.query(
        'SELECT * FROM cloud_installations WHERE installation_id=$1 AND owner_account_id=$2',
        [installationId, ownerAccountId]
      );
      return rowToInstallation(result.rows[0]);
    },
    async getActiveInstallationForOwner(ownerAccountId, now) {
      const result = await pool.query(
        `SELECT * FROM cloud_installations
         WHERE owner_account_id=$1 AND state<>'failed' AND enrollment_expires_at>$2
         ORDER BY created_at DESC LIMIT 1`,
        [ownerAccountId, now]
      );
      return rowToInstallation(result.rows[0]);
    },
    async getInstallationByTokenHash(tokenHash) {
      const result = await pool.query(
        'SELECT * FROM cloud_installations WHERE enrollment_token_hash=$1 LIMIT 1',
        [tokenHash]
      );
      return rowToInstallation(result.rows[0]);
    },
    async getInstallationByStatusTokenHash(tokenHash) {
      const result = await pool.query(
        'SELECT * FROM cloud_installations WHERE status_token_hash=$1 LIMIT 1',
        [tokenHash]
      );
      return rowToInstallation(result.rows[0]);
    },
    async updateInstallation(installationId, patch) {
      const allowed = {
        state: 'state',
        errorCode: 'error_code',
        gatewayId: 'gateway_id',
        statusTokenHash: 'status_token_hash',
        statusTokenExpiresAt: 'status_token_expires_at'
      };
      const entries = Object.entries(patch).filter(([key]) => allowed[key]);
      if (entries.length === 0) return null;
      const values = [installationId];
      const sets = entries.map(([key, value], index) => {
        values.push(value);
        return `${allowed[key]}=$${index + 2}`;
      });
      const result = await pool.query(
        `UPDATE cloud_installations SET ${sets.join(',')}, updated_at=NOW() WHERE installation_id=$1 RETURNING *`,
        values
      );
      return rowToInstallation(result.rows[0]);
    },
    async enrollGateway({ installationId, gateway }) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const result = await client.query(
          `INSERT INTO cloud_gateways (
            gateway_id,owner_account_id,installation_id,domain,public_base_url,public_jwk,version,readiness
          ) VALUES ($1,$2,$3,$4,$5,$6::jsonb,$7,'server_seen') RETURNING *`,
          [
            gateway.gatewayId,
            gateway.ownerAccountId,
            installationId,
            gateway.domain,
            gateway.publicBaseUrl,
            JSON.stringify(gateway.publicJwk),
            gateway.version || ''
          ]
        );
        await client.query(
          `UPDATE cloud_installations SET gateway_id=$2,state='server_seen',updated_at=NOW()
           WHERE installation_id=$1`,
          [installationId, gateway.gatewayId]
        );
        await client.query('COMMIT');
        return rowToGateway(result.rows[0]);
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    async getGateway(gatewayId) {
      const result = await pool.query('SELECT * FROM cloud_gateways WHERE gateway_id=$1', [gatewayId]);
      return rowToGateway(result.rows[0]);
    },
    async getGatewayForOwner(gatewayId, ownerAccountId) {
      const result = await pool.query(
        'SELECT * FROM cloud_gateways WHERE gateway_id=$1 AND owner_account_id=$2',
        [gatewayId, ownerAccountId]
      );
      return rowToGateway(result.rows[0]);
    },
    async listGatewaysForOwner(ownerAccountId) {
      const result = await pool.query(
        'SELECT * FROM cloud_gateways WHERE owner_account_id=$1 ORDER BY claimed_at DESC',
        [ownerAccountId]
      );
      return result.rows.map(rowToGateway);
    },
    async unclaimGateway(gatewayId, ownerAccountId) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const gateway = await client.query(
          'DELETE FROM cloud_gateways WHERE gateway_id=$1 AND owner_account_id=$2 RETURNING installation_id',
          [gatewayId, ownerAccountId]
        );
        if (!gateway.rows[0]) {
          await client.query('ROLLBACK');
          return false;
        }
        await client.query(
          `UPDATE cloud_installations SET gateway_id=NULL,state='failed',error_code='unclaimed',updated_at=NOW()
           WHERE installation_id=$1`,
          [gateway.rows[0].installation_id]
        );
        await client.query('COMMIT');
        return true;
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    async deleteAccount(accountId) {
      const result = await pool.query('DELETE FROM cloud_accounts WHERE account_id=$1', [accountId]);
      return result.rowCount > 0;
    },
    async updateGateway(gatewayId, patch) {
      const allowed = {
        version: 'version',
        readiness: 'readiness',
        errorCode: 'error_code',
        lastSeenAt: 'last_seen_at'
      };
      const entries = Object.entries(patch).filter(([key]) => allowed[key]);
      if (entries.length === 0) return null;
      const values = [gatewayId];
      const sets = entries.map(([key, value], index) => {
        values.push(value);
        return `${allowed[key]}=$${index + 2}`;
      });
      const result = await pool.query(
        `UPDATE cloud_gateways SET ${sets.join(',')} WHERE gateway_id=$1 RETURNING *`,
        values
      );
      return rowToGateway(result.rows[0]);
    },
    async recordPairing(event) {
      await pool.query(
        `INSERT INTO cloud_pairing_audit (jti,gateway_id,account_id,device_id,expires_at)
         VALUES ($1,$2,$3,$4,$5)`,
        [event.jti, event.gatewayId, event.accountId, event.deviceId, event.expiresAt]
      );
    },
    async close() {
      await pool.end();
    }
  };
};

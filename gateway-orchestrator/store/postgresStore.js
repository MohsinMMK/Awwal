import pg from 'pg';

const rowToToken = (row, sanitizeCapabilities) => ({
  tokenId: row.token_id,
  label: row.label,
  secret: row.secret || '',
  secretHash: row.secret_hash,
  agentType: row.agent_type,
  capabilities: sanitizeCapabilities(row.capabilities),
  createdAt: Number(row.created_at),
  claimedAt: row.claimed_at == null ? null : Number(row.claimed_at),
  revokedAt: null
});

export function createPostgresStore(databaseUrl) {
  const pool = new pg.Pool({ connectionString: databaseUrl });

  return {
    kind: 'postgres',
    async init() {
      await pool.query(`
        CREATE TABLE IF NOT EXISTS pairing_tokens (
          token_id TEXT PRIMARY KEY,
          label TEXT NOT NULL,
          secret TEXT NOT NULL DEFAULT '',
          secret_hash TEXT NOT NULL,
          agent_type TEXT NOT NULL,
          capabilities JSONB NOT NULL DEFAULT '[]'::jsonb,
          created_at BIGINT NOT NULL,
          claimed_at BIGINT,
          revoked_at BIGINT
        )
      `);
    },
    async load(pairingTokens, { sanitizeCapabilities }) {
      const { rows } = await pool.query(
        'SELECT * FROM pairing_tokens WHERE revoked_at IS NULL ORDER BY created_at ASC'
      );
      pairingTokens.clear();
      rows.forEach((row) => {
        pairingTokens.set(row.token_id, rowToToken(row, sanitizeCapabilities));
      });
    },
    async persist(pairingTokens) {
      const client = await pool.connect();
      try {
        await client.query('BEGIN');
        const activeIds = Array.from(pairingTokens.keys());
        if (activeIds.length === 0) {
          await client.query('DELETE FROM pairing_tokens WHERE revoked_at IS NULL');
        } else {
          await client.query(
            'DELETE FROM pairing_tokens WHERE revoked_at IS NULL AND token_id <> ALL($1::text[])',
            [activeIds]
          );
        }
        for (const token of pairingTokens.values()) {
          await client.query(
            `INSERT INTO pairing_tokens (
              token_id, label, secret, secret_hash, agent_type, capabilities,
              created_at, claimed_at, revoked_at
            ) VALUES ($1,$2,$3,$4,$5,$6::jsonb,$7,$8,NULL)
            ON CONFLICT (token_id) DO UPDATE SET
              label = EXCLUDED.label,
              secret = EXCLUDED.secret,
              secret_hash = EXCLUDED.secret_hash,
              agent_type = EXCLUDED.agent_type,
              capabilities = EXCLUDED.capabilities,
              created_at = EXCLUDED.created_at,
              claimed_at = EXCLUDED.claimed_at,
              revoked_at = NULL`,
            [
              token.tokenId,
              token.label,
              token.secret || '',
              token.secretHash,
              token.agentType,
              JSON.stringify(token.capabilities || []),
              token.createdAt,
              token.claimedAt
            ]
          );
        }
        await client.query('COMMIT');
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },
    async close() {
      await pool.end();
    }
  };
}
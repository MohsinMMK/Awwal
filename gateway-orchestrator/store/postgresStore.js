import pg from 'pg';

const rowToAuditEvent = (row) => ({
  id: row.event_id,
  type: row.type,
  timestamp: row.created_at,
  actor: row.actor || 'gateway',
  details: row.details || {}
});

const rowToToken = (row, sanitizeCapabilities) => ({
  tokenId: row.token_id,
  label: row.label,
  secret: '',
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
      await pool.query("UPDATE pairing_tokens SET secret = '' WHERE secret <> ''");
      await pool.query(`
        CREATE TABLE IF NOT EXISTS audit_events (
          event_id TEXT PRIMARY KEY,
          type TEXT NOT NULL,
          created_at TEXT NOT NULL,
          actor TEXT NOT NULL DEFAULT 'gateway',
          details JSONB NOT NULL DEFAULT '{}'::jsonb
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS setup_codes (
          code TEXT PRIMARY KEY,
          gateway_url TEXT NOT NULL,
          gateway_api_key TEXT NOT NULL,
          agent_id TEXT NOT NULL DEFAULT 'hermes',
          expires_at BIGINT NOT NULL
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS connected_agents (
          agent_id TEXT PRIMARY KEY,
          name TEXT NOT NULL,
          avatar_url TEXT NOT NULL DEFAULT '',
          description TEXT NOT NULL DEFAULT '',
          endpoint TEXT NOT NULL,
          api_key TEXT NOT NULL,
          type TEXT NOT NULL DEFAULT 'hermes',
          status TEXT NOT NULL DEFAULT 'connected',
          capabilities JSONB NOT NULL DEFAULT '[]'::jsonb,
          commands JSONB NOT NULL DEFAULT '[]'::jsonb,
          stream_url TEXT NOT NULL,
          action_url TEXT NOT NULL,
          command_url TEXT NOT NULL,
          validated_at TEXT NOT NULL
        )
      `);
    },
    async load({ pairingTokens, agents, auditEvents, setupCodes }, { sanitizeCapabilities }) {
      const { rows } = await pool.query(
        'SELECT * FROM pairing_tokens WHERE revoked_at IS NULL ORDER BY created_at ASC'
      );
      pairingTokens.clear();
      rows.forEach((row) => {
        pairingTokens.set(row.token_id, rowToToken(row, sanitizeCapabilities));
      });
      if (auditEvents) {
        const auditRows = await pool.query('SELECT * FROM audit_events ORDER BY created_at DESC LIMIT 250');
        auditEvents.splice(0, auditEvents.length, ...auditRows.rows.map(rowToAuditEvent));
      }
      if (setupCodes) {
        const now = Date.now();
        await pool.query('DELETE FROM setup_codes WHERE expires_at <= $1', [now]);
        const codeRows = await pool.query('SELECT * FROM setup_codes WHERE expires_at > $1', [now]);
        setupCodes.clear();
        codeRows.rows.forEach((row) => {
          setupCodes.set(row.code, {
            gatewayUrl: row.gateway_url,
            gatewayApiKey: row.gateway_api_key,
            agentId: row.agent_id || 'hermes',
            expiresAt: Number(row.expires_at)
          });
        });
      }
      if (!agents) return;
      const agentRows = await pool.query('SELECT * FROM connected_agents ORDER BY validated_at ASC');
      agents.clear();
      agentRows.rows.forEach((row) => {
        agents.set(row.agent_id, {
          agentId: row.agent_id,
          name: row.name,
          avatarUrl: row.avatar_url || '',
          description: row.description || '',
          endpoint: row.endpoint,
          apiKey: row.api_key,
          type: row.type || 'hermes',
          status: row.status || 'connected',
          capabilities: sanitizeCapabilities(row.capabilities),
          commands: Array.isArray(row.commands) ? row.commands : [],
          streamUrl: row.stream_url,
          actionUrl: row.action_url,
          commandUrl: row.command_url,
          validatedAt: row.validated_at
        });
      });
    },
    async persist({ pairingTokens, agents, auditEvents, setupCodes }) {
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
            ) VALUES ($1,$2,'',$3,$4,$5::jsonb,$6,$7,NULL)
            ON CONFLICT (token_id) DO UPDATE SET
              label = EXCLUDED.label,
              secret = '',
              secret_hash = EXCLUDED.secret_hash,
              agent_type = EXCLUDED.agent_type,
              capabilities = EXCLUDED.capabilities,
              created_at = EXCLUDED.created_at,
              claimed_at = EXCLUDED.claimed_at,
              revoked_at = NULL`,
            [
              token.tokenId,
              token.label,
              token.secretHash,
              token.agentType,
              JSON.stringify(token.capabilities || []),
              token.createdAt,
              token.claimedAt
            ]
          );
        }
        if (Array.isArray(auditEvents)) {
          const activeAuditIds = auditEvents.slice(0, 250).map((event) => event.id);
          if (activeAuditIds.length === 0) {
            await client.query('DELETE FROM audit_events');
          } else {
            await client.query('DELETE FROM audit_events WHERE event_id <> ALL($1::text[])', [activeAuditIds]);
          }
          for (const event of auditEvents.slice(0, 250)) {
            await client.query(
              `INSERT INTO audit_events (event_id, type, created_at, actor, details)
               VALUES ($1,$2,$3,$4,$5::jsonb)
               ON CONFLICT (event_id) DO UPDATE SET
                 type = EXCLUDED.type,
                 created_at = EXCLUDED.created_at,
                 actor = EXCLUDED.actor,
                 details = EXCLUDED.details`,
              [
                event.id,
                event.type,
                event.timestamp,
                event.actor || 'gateway',
                JSON.stringify(event.details || {})
              ]
            );
          }
        }
        if (setupCodes) {
          const now = Date.now();
          const activeCodes = Array.from(setupCodes.entries())
            .filter(([, entry]) => entry && now <= entry.expiresAt);
          await client.query('DELETE FROM setup_codes WHERE expires_at <= $1', [now]);
          if (activeCodes.length === 0) {
            await client.query('DELETE FROM setup_codes');
          } else {
            await client.query(
              'DELETE FROM setup_codes WHERE code <> ALL($1::text[])',
              [activeCodes.map(([code]) => code)]
            );
          }
          for (const [code, entry] of activeCodes) {
            await client.query(
              `INSERT INTO setup_codes (code, gateway_url, gateway_api_key, agent_id, expires_at)
               VALUES ($1,$2,$3,$4,$5)
               ON CONFLICT (code) DO UPDATE SET
                 gateway_url = EXCLUDED.gateway_url,
                 gateway_api_key = EXCLUDED.gateway_api_key,
                 agent_id = EXCLUDED.agent_id,
                 expires_at = EXCLUDED.expires_at`,
              [code, entry.gatewayUrl, entry.gatewayApiKey, entry.agentId || 'hermes', entry.expiresAt]
            );
          }
        }
        if (agents) {
          const activeAgentIds = Array.from(agents.keys());
          if (activeAgentIds.length === 0) {
            await client.query('DELETE FROM connected_agents');
          } else {
            await client.query(
              'DELETE FROM connected_agents WHERE agent_id <> ALL($1::text[])',
              [activeAgentIds]
            );
          }
          for (const agent of agents.values()) {
            await client.query(
              `INSERT INTO connected_agents (
                agent_id, name, avatar_url, description, endpoint, api_key, type, status,
                capabilities, commands, stream_url, action_url, command_url, validated_at
              ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9::jsonb,$10::jsonb,$11,$12,$13,$14)
              ON CONFLICT (agent_id) DO UPDATE SET
                name = EXCLUDED.name,
                avatar_url = EXCLUDED.avatar_url,
                description = EXCLUDED.description,
                endpoint = EXCLUDED.endpoint,
                api_key = EXCLUDED.api_key,
                type = EXCLUDED.type,
                status = EXCLUDED.status,
                capabilities = EXCLUDED.capabilities,
                commands = EXCLUDED.commands,
                stream_url = EXCLUDED.stream_url,
                action_url = EXCLUDED.action_url,
                command_url = EXCLUDED.command_url,
                validated_at = EXCLUDED.validated_at`,
              [
                agent.agentId,
                agent.name,
                agent.avatarUrl || '',
                agent.description || '',
                agent.endpoint,
                agent.apiKey,
                agent.type || 'hermes',
                agent.status || 'connected',
                JSON.stringify(agent.capabilities || []),
                JSON.stringify(agent.commands || []),
                agent.streamUrl,
                agent.actionUrl,
                agent.commandUrl,
                agent.validatedAt
              ]
            );
          }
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
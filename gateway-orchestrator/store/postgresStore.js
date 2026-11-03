import pg from 'pg';
import { restoreWebhookDelivery, restoreWebhookEndpoint, serializeWebhookDelivery } from './webhookRecords.js';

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
  const pool = new pg.Pool({ connectionString: databaseUrl, connectionTimeoutMillis: 5000, query_timeout: 5000 });
  pool.on('error', (error) => {
    console.error(`[Gateway] idle PostgreSQL client failed error=${error?.name || 'Error'}`);
  });

  return {
    kind: 'postgres',
    async healthCheck() {
      await pool.query('SELECT 1');
      return true;
    },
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
          gateway_api_key TEXT NOT NULL DEFAULT '',
          agent_id TEXT NOT NULL DEFAULT 'hermes',
          expires_at BIGINT NOT NULL
        )
      `);
      await pool.query("ALTER TABLE setup_codes ALTER COLUMN gateway_api_key SET DEFAULT ''");
      await pool.query("UPDATE setup_codes SET gateway_api_key = '' WHERE gateway_api_key <> ''");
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
      await pool.query(`
        CREATE TABLE IF NOT EXISTS awwal_devices (
          device_id TEXT PRIMARY KEY,
          label TEXT NOT NULL,
          account_id TEXT NOT NULL DEFAULT '',
          secret_hash TEXT NOT NULL,
          scopes JSONB NOT NULL DEFAULT '[]'::jsonb,
          created_at BIGINT NOT NULL,
          last_seen_at BIGINT,
          revoked_at BIGINT
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS used_pairing_grants (
          jti TEXT PRIMARY KEY,
          expires_at BIGINT NOT NULL
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS local_setup_codes (
          code_hash TEXT PRIMARY KEY,
          gateway_url TEXT NOT NULL,
          label TEXT NOT NULL,
          expires_at BIGINT NOT NULL
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS gateway_identity (
          singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
          gateway_id TEXT NOT NULL DEFAULT '',
          owner_account_id TEXT NOT NULL DEFAULT '',
          enrolled_at TEXT
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS hermes_session_bindings (
          alias_id TEXT PRIMARY KEY,
          stored_session_id TEXT NOT NULL,
          live_session_id TEXT NOT NULL DEFAULT '',
          title TEXT NOT NULL DEFAULT '',
          source TEXT NOT NULL DEFAULT 'awwal',
          connection_state TEXT NOT NULL DEFAULT 'disconnected',
          parent_session_id TEXT NOT NULL DEFAULT '',
          created_at BIGINT NOT NULL,
          updated_at BIGINT NOT NULL
        )
      `);
      await pool.query("ALTER TABLE hermes_session_bindings ADD COLUMN IF NOT EXISTS source TEXT NOT NULL DEFAULT 'awwal'");
      await pool.query("ALTER TABLE hermes_session_bindings ADD COLUMN IF NOT EXISTS connection_state TEXT NOT NULL DEFAULT 'disconnected'");
      await pool.query("ALTER TABLE hermes_session_bindings ADD COLUMN IF NOT EXISTS parent_session_id TEXT NOT NULL DEFAULT ''");
      await pool.query('CREATE INDEX IF NOT EXISTS hermes_session_bindings_stored_idx ON hermes_session_bindings (stored_session_id)');
      await pool.query(`
        CREATE TABLE IF NOT EXISTS webhook_endpoints (
          endpoint_id TEXT PRIMARY KEY,
          url TEXT NOT NULL,
          description TEXT NOT NULL DEFAULT '',
          events JSONB NOT NULL,
          enabled BOOLEAN NOT NULL,
          disabled_reason TEXT,
          secret TEXT NOT NULL,
          previous_secret TEXT,
          previous_secret_expires_at BIGINT,
          created_at BIGINT,
          updated_at BIGINT,
          secret_rotated_at BIGINT,
          stats JSONB NOT NULL DEFAULT '{}'
        )
      `);
      await pool.query(`
        CREATE TABLE IF NOT EXISTS webhook_deliveries (
          delivery_id TEXT PRIMARY KEY,
          endpoint_id TEXT NOT NULL,
          message_id TEXT NOT NULL,
          event_type TEXT NOT NULL,
          status TEXT NOT NULL,
          attempt_count INT NOT NULL,
          attempts JSONB NOT NULL,
          next_attempt_at BIGINT,
          created_at BIGINT NOT NULL,
          body TEXT
        )
      `);
      await pool.query('CREATE INDEX IF NOT EXISTS webhook_deliveries_endpoint_created_idx ON webhook_deliveries (endpoint_id, created_at DESC)');
    },
    async load({
      pairingTokens,
      agents,
      auditEvents,
      setupCodes,
      devices,
      usedGrants,
      localSetupCodes,
      hermesSessionBindings,
      webhookEndpoints,
      webhookDeliveries,
      gatewayIdentity
    }, { sanitizeCapabilities }) {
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
          if (!/^[a-f0-9]{64}$/.test(row.code)) return;
          setupCodes.set(row.code, {
            codeHash: row.code,
            gatewayUrl: row.gateway_url,
            label: 'Awwal setup device',
            agentId: row.agent_id || 'hermes',
            expiresAt: Number(row.expires_at)
          });
        });
      }
      if (devices) {
        const deviceRows = await pool.query('SELECT * FROM awwal_devices WHERE revoked_at IS NULL ORDER BY created_at ASC');
        devices.clear();
        deviceRows.rows.forEach((row) => {
          devices.set(row.device_id, {
            deviceId: row.device_id,
            label: row.label,
            accountId: row.account_id || '',
            secretHash: row.secret_hash,
            scopes: Array.isArray(row.scopes) ? row.scopes : [],
            createdAt: Number(row.created_at),
            lastSeenAt: row.last_seen_at == null ? null : Number(row.last_seen_at),
            revokedAt: null
          });
        });
      }
      const now = Date.now();
      if (usedGrants) {
        await pool.query('DELETE FROM used_pairing_grants WHERE expires_at <= $1', [now]);
        const grantRows = await pool.query('SELECT * FROM used_pairing_grants WHERE expires_at > $1', [now]);
        usedGrants.clear();
        grantRows.rows.forEach((row) => usedGrants.set(row.jti, Number(row.expires_at)));
      }
      if (localSetupCodes) {
        await pool.query('DELETE FROM local_setup_codes WHERE expires_at <= $1', [now]);
        const localRows = await pool.query('SELECT * FROM local_setup_codes WHERE expires_at > $1', [now]);
        localSetupCodes.clear();
        localRows.rows.forEach((row) => {
          localSetupCodes.set(row.code_hash, {
            codeHash: row.code_hash,
            gatewayUrl: row.gateway_url,
            label: row.label,
            expiresAt: Number(row.expires_at)
          });
        });
      }
      if (hermesSessionBindings) {
        const bindingRows = await pool.query('SELECT * FROM hermes_session_bindings ORDER BY created_at ASC');
        hermesSessionBindings.clear();
        bindingRows.rows.forEach((row) => {
          hermesSessionBindings.set(row.alias_id, {
            aliasId: row.alias_id,
            storedSessionId: row.stored_session_id,
            liveSessionId: row.live_session_id || '',
            title: row.title || '',
            source: row.source || 'awwal',
            connectionState: row.connection_state || 'disconnected',
            parentSessionId: row.parent_session_id || '',
            createdAt: Number(row.created_at),
            updatedAt: Number(row.updated_at)
          });
        });
      }
      if (webhookEndpoints) {
        const endpointRows = await pool.query('SELECT * FROM webhook_endpoints ORDER BY created_at ASC');
        webhookEndpoints.clear();
        endpointRows.rows.forEach((row) => {
          const endpoint = restoreWebhookEndpoint({
            endpointId: row.endpoint_id,
            url: row.url,
            description: row.description,
            events: row.events,
            enabled: row.enabled,
            disabledReason: row.disabled_reason,
            secret: row.secret,
            previousSecret: row.previous_secret,
            previousSecretExpiresAt: row.previous_secret_expires_at,
            createdAt: row.created_at,
            updatedAt: row.updated_at,
            secretRotatedAt: row.secret_rotated_at,
            stats: row.stats || {}
          });
          if (endpoint) webhookEndpoints.set(endpoint.endpointId, endpoint);
        });
      }
      if (webhookDeliveries) {
        const deliveryRows = await pool.query('SELECT * FROM webhook_deliveries ORDER BY created_at ASC LIMIT 500');
        webhookDeliveries.splice(0, webhookDeliveries.length, ...deliveryRows.rows.map((row) => restoreWebhookDelivery({
          deliveryId: row.delivery_id,
          endpointId: row.endpoint_id,
          messageId: row.message_id,
          eventType: row.event_type,
          status: row.status,
          attemptCount: row.attempt_count,
          attempts: row.attempts,
          nextAttemptAt: row.next_attempt_at,
          createdAt: row.created_at,
          body: row.body,
          payloadBytes: row.body ? Buffer.byteLength(row.body) : 0
        })).filter(Boolean));
      }
      if (gatewayIdentity) {
        const identityResult = await pool.query('SELECT * FROM gateway_identity WHERE singleton = TRUE LIMIT 1');
        const row = identityResult.rows[0];
        if (row) {
          gatewayIdentity.gatewayId ||= row.gateway_id || '';
          gatewayIdentity.ownerAccountId ||= row.owner_account_id || '';
          gatewayIdentity.enrolledAt ||= row.enrolled_at || null;
        }
      }
      if (agents) {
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
      }
    },
    async persist({
      pairingTokens,
      agents,
      auditEvents,
      setupCodes,
      devices,
      usedGrants,
      localSetupCodes,
      hermesSessionBindings,
      webhookEndpoints,
      webhookDeliveries,
      gatewayIdentity
    }) {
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
              [code, entry.gatewayUrl, '', entry.agentId || 'hermes', entry.expiresAt]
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
        if (devices) {
          const activeDeviceIds = Array.from(devices.values())
            .filter((device) => !device.revokedAt)
            .map((device) => device.deviceId);
          if (activeDeviceIds.length === 0) {
            await client.query('DELETE FROM awwal_devices WHERE revoked_at IS NULL');
          } else {
            await client.query(
              'DELETE FROM awwal_devices WHERE revoked_at IS NULL AND device_id <> ALL($1::text[])',
              [activeDeviceIds]
            );
          }
          for (const device of devices.values()) {
            if (device.revokedAt) continue;
            await client.query(
              `INSERT INTO awwal_devices (
                device_id, label, account_id, secret_hash, scopes, created_at, last_seen_at, revoked_at
              ) VALUES ($1,$2,$3,$4,$5::jsonb,$6,$7,NULL)
              ON CONFLICT (device_id) DO UPDATE SET
                label = EXCLUDED.label,
                account_id = EXCLUDED.account_id,
                secret_hash = EXCLUDED.secret_hash,
                scopes = EXCLUDED.scopes,
                created_at = EXCLUDED.created_at,
                last_seen_at = EXCLUDED.last_seen_at,
                revoked_at = NULL`,
              [
                device.deviceId,
                device.label,
                device.accountId || '',
                device.secretHash,
                JSON.stringify(device.scopes || []),
                device.createdAt,
                device.lastSeenAt
              ]
            );
          }
        }
        if (usedGrants) {
          const now = Date.now();
          await client.query('DELETE FROM used_pairing_grants WHERE expires_at <= $1', [now]);
          for (const [jti, expiresAt] of usedGrants.entries()) {
            if (Number(expiresAt) <= now) continue;
            await client.query(
              `INSERT INTO used_pairing_grants (jti, expires_at) VALUES ($1,$2)
               ON CONFLICT (jti) DO UPDATE SET expires_at = EXCLUDED.expires_at`,
              [jti, expiresAt]
            );
          }
        }
        if (localSetupCodes) {
          const now = Date.now();
          await client.query('DELETE FROM local_setup_codes');
          for (const entry of localSetupCodes.values()) {
            if (Number(entry.expiresAt) <= now) continue;
            await client.query(
              `INSERT INTO local_setup_codes (code_hash, gateway_url, label, expires_at)
               VALUES ($1,$2,$3,$4)`,
              [entry.codeHash, entry.gatewayUrl, entry.label, entry.expiresAt]
            );
          }
        }
        if (hermesSessionBindings) {
          const activeAliases = Array.from(hermesSessionBindings.keys());
          if (activeAliases.length === 0) {
            await client.query('DELETE FROM hermes_session_bindings');
          } else {
            await client.query(
              'DELETE FROM hermes_session_bindings WHERE alias_id <> ALL($1::text[])',
              [activeAliases]
            );
          }
          for (const binding of hermesSessionBindings.values()) {
            await client.query(
              `INSERT INTO hermes_session_bindings (
                alias_id, stored_session_id, live_session_id, title, source,
                connection_state, parent_session_id, created_at, updated_at
              ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)
              ON CONFLICT (alias_id) DO UPDATE SET
                stored_session_id = EXCLUDED.stored_session_id,
                live_session_id = EXCLUDED.live_session_id,
                title = EXCLUDED.title,
                source = EXCLUDED.source,
                connection_state = EXCLUDED.connection_state,
                parent_session_id = EXCLUDED.parent_session_id,
                created_at = EXCLUDED.created_at,
                updated_at = EXCLUDED.updated_at`,
              [
                binding.aliasId,
                binding.storedSessionId,
                binding.liveSessionId || '',
                binding.title || '',
                binding.source || 'awwal',
                binding.connectionState || 'disconnected',
                binding.parentSessionId || '',
                Number(binding.createdAt) || Date.now(),
                Number(binding.updatedAt) || Date.now()
              ]
            );
          }
        }
        if (webhookEndpoints) {
          const activeEndpointIds = Array.from(webhookEndpoints.keys());
          if (activeEndpointIds.length === 0) {
            await client.query('DELETE FROM webhook_endpoints');
          } else {
            await client.query('DELETE FROM webhook_endpoints WHERE endpoint_id <> ALL($1::text[])', [activeEndpointIds]);
          }
          for (const endpoint of webhookEndpoints.values()) {
            await client.query(
              `INSERT INTO webhook_endpoints (
                endpoint_id, url, description, events, enabled, disabled_reason, secret, previous_secret,
                previous_secret_expires_at, created_at, updated_at, secret_rotated_at, stats
              ) VALUES ($1,$2,$3,$4::jsonb,$5,$6,$7,$8,$9,$10,$11,$12,$13::jsonb)
              ON CONFLICT (endpoint_id) DO UPDATE SET
                url = EXCLUDED.url,
                description = EXCLUDED.description,
                events = EXCLUDED.events,
                enabled = EXCLUDED.enabled,
                disabled_reason = EXCLUDED.disabled_reason,
                secret = EXCLUDED.secret,
                previous_secret = EXCLUDED.previous_secret,
                previous_secret_expires_at = EXCLUDED.previous_secret_expires_at,
                created_at = EXCLUDED.created_at,
                updated_at = EXCLUDED.updated_at,
                secret_rotated_at = EXCLUDED.secret_rotated_at,
                stats = EXCLUDED.stats`,
              [
                endpoint.endpointId,
                endpoint.url,
                endpoint.description || '',
                JSON.stringify(endpoint.events || []),
                Boolean(endpoint.enabled),
                endpoint.disabledReason || null,
                endpoint.secret,
                endpoint.previousSecret || null,
                endpoint.previousSecretExpiresAt ?? null,
                endpoint.createdAt ?? null,
                endpoint.updatedAt ?? null,
                endpoint.secretRotatedAt ?? null,
                JSON.stringify(endpoint.stats || {})
              ]
            );
          }
        }
        if (Array.isArray(webhookDeliveries)) {
          const retained = webhookDeliveries.slice(-500).map(serializeWebhookDelivery);
          const activeDeliveryIds = retained.map((delivery) => delivery.deliveryId);
          if (activeDeliveryIds.length === 0) {
            await client.query('DELETE FROM webhook_deliveries');
          } else {
            await client.query('DELETE FROM webhook_deliveries WHERE delivery_id <> ALL($1::text[])', [activeDeliveryIds]);
          }
          for (const delivery of retained) {
            await client.query(
              `INSERT INTO webhook_deliveries (
                delivery_id, endpoint_id, message_id, event_type, status, attempt_count, attempts,
                next_attempt_at, created_at, body
              ) VALUES ($1,$2,$3,$4,$5,$6,$7::jsonb,$8,$9,$10)
              ON CONFLICT (delivery_id) DO UPDATE SET
                endpoint_id = EXCLUDED.endpoint_id,
                message_id = EXCLUDED.message_id,
                event_type = EXCLUDED.event_type,
                status = EXCLUDED.status,
                attempt_count = EXCLUDED.attempt_count,
                attempts = EXCLUDED.attempts,
                next_attempt_at = EXCLUDED.next_attempt_at,
                created_at = EXCLUDED.created_at,
                body = EXCLUDED.body`,
              [
                delivery.deliveryId,
                delivery.endpointId,
                delivery.messageId,
                delivery.eventType,
                delivery.status,
                delivery.attemptCount,
                JSON.stringify(delivery.attempts),
                delivery.nextAttemptAt,
                delivery.createdAt,
                delivery.body
              ]
            );
          }
        }
        if (gatewayIdentity) {
          await client.query(
            `INSERT INTO gateway_identity (singleton, gateway_id, owner_account_id, enrolled_at)
             VALUES (TRUE,$1,$2,$3)
             ON CONFLICT (singleton) DO UPDATE SET
               gateway_id = EXCLUDED.gateway_id,
               owner_account_id = EXCLUDED.owner_account_id,
               enrolled_at = EXCLUDED.enrolled_at`,
            [
              gatewayIdentity.gatewayId || '',
              gatewayIdentity.ownerAccountId || '',
              gatewayIdentity.enrolledAt || null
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

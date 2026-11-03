-- Outbound Standard Webhooks (T1-F2). Mirrors postgresStore.init().
-- `secret` / `previous_secret` hold the HMAC keys (recoverable by design, protected like
-- connected_agents.api_key); they are never returned by the API after create/rotate.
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
);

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
);

CREATE INDEX IF NOT EXISTS webhook_deliveries_endpoint_created_idx
  ON webhook_deliveries (endpoint_id, created_at DESC);

-- Awwal gateway pairing token persistence (Sprint 2)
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
);

CREATE INDEX IF NOT EXISTS pairing_tokens_active_idx
  ON pairing_tokens (created_at)
  WHERE revoked_at IS NULL;
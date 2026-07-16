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
);

CREATE INDEX IF NOT EXISTS hermes_session_bindings_stored_idx
  ON hermes_session_bindings (stored_session_id);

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
);
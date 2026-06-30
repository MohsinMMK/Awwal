const sessions = new Map();

export function getOrCreateSessionKey(agentType, sessionId) {
  const key = `${agentType}::${sessionId || 'default'}`;
  if (!sessions.has(key)) {
    sessions.set(key, {
      key,
      agentType,
      sessionId: sessionId || 'default',
      createdAt: Date.now()
    });
  }
  return sessions.get(key);
}

export function clearSessions() {
  sessions.clear();
}
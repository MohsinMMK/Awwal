import crypto from 'node:crypto';
import { redactSecrets } from '../lib/awwalFrameNormalizer.js';
import { HermesRpcError } from './hermesRpcClient.js';

const MAX_TERMINAL_RUNS = 100;
const TERMINAL_RUN_TTL_MS = 24 * 60 * 60 * 1000;

const TERMINAL_COMMANDS = new Set([
  'approve', 'browser', 'busy', 'clear', 'compact', 'config', 'copy', 'cron',
  'curator', 'deny', 'details', 'exit', 'fast', 'footer', 'fullscreen', 'gateway',
  'handoff', 'hatch', 'history', 'image', 'indicator', 'insights', 'journey',
  'kanban', 'logs', 'mouse', 'paste', 'pet', 'pets', 'platforms', 'plugins',
  'profile', 'prompt', 'quit', 'reasoning', 'redraw', 'reload', 'restart', 'sb',
  'sessions', 'set-home', 'sethome', 'shell', 'skin', 'snap', 'snapshot',
  'statusbar', 'terminal', 'timestamps', 'toolsets', 'update', 'verbose', 'voice'
]);
// Hermes lists /undo under "Confirmation prompts for destructive commands", so the
// phone confirms a typed /undo before it runs.
const DANGEROUS_COMMANDS = new Set(['delete', 'snap', 'snapshot', 'undo', 'uninstall', 'yolo']);
const CAUTION_COMMANDS = new Set([
  'auth', 'config', 'cron', 'gateway', 'model', 'personality', 'reload-mcp',
  'setup', 'update'
]);

const REWIND_RESULT_TTL_MS = 10 * 60 * 1000;
const MAX_REWIND_RESULTS = 200;
const REWIND_HISTORY_RETRY_AFTER_SECONDS = 15;

// Error codes from Hermes tui_gateway/methods_tools.py `command.dispatch` name == "undo" (v2026.8.3).
const HERMES_NO_SESSION = 4001;
const HERMES_SESSION_NOT_FOUND = 4007;
const HERMES_SESSION_BUSY = 4009;
const HERMES_NOTHING_TO_UNDO = 4018;
const HERMES_DB_UNAVAILABLE = 5008;

const REWIND_ERRORS = {
  INVALID_REQUEST: { status: 400, message: 'The rewind request is missing required fields.' },
  INVALID_TURNS: { status: 400, message: 'Only the last turn can be rewound.' },
  SESSION_NOT_FOUND: { status: 404, message: 'Session not found.' },
  SESSION_BUSY: { status: 409, message: 'Hermes is still working on this conversation. Stop the reply or wait, then try again.' },
  TRANSCRIPT_DIVERGED: { status: 409, message: 'This conversation changed on another device. Refresh it and try again.' },
  NOTHING_TO_UNDO: { status: 409, message: 'There is no message to replace in this conversation.' },
  REWIND_FAILED: { status: 502, message: 'Hermes could not update this conversation. Nothing is known to have changed.' },
  HISTORY_UNAVAILABLE: { status: 503, message: 'Hermes conversation history is temporarily unavailable.' }
};

/**
 * A user-safe rewind failure. `status` is the HTTP status and `code` the stable
 * machine-readable reason the phone maps to its UX.
 */
export class HermesRewindError extends Error {
  constructor(code, { message, status, retryAfterSeconds } = {}) {
    const known = REWIND_ERRORS[code] || REWIND_ERRORS.REWIND_FAILED;
    super(message || known.message);
    this.name = 'HermesRewindError';
    this.code = REWIND_ERRORS[code] ? code : 'REWIND_FAILED';
    this.status = status || known.status;
    if (this.status === 503) {
      this.retryAfterSeconds = retryAfterSeconds ?? REWIND_HISTORY_RETRY_AFTER_SECONDS;
    }
  }
}

const rewindErrorFromRpc = (error) => {
  if (error instanceof HermesRewindError) return error;
  const code = error instanceof HermesRpcError ? Number(error.code) : NaN;
  if (code === HERMES_SESSION_BUSY) return new HermesRewindError('SESSION_BUSY');
  if (code === HERMES_NOTHING_TO_UNDO) return new HermesRewindError('NOTHING_TO_UNDO');
  if (code === HERMES_DB_UNAVAILABLE) return new HermesRewindError('HISTORY_UNAVAILABLE');
  if (code === HERMES_NO_SESSION || code === HERMES_SESSION_NOT_FOUND) return new HermesRewindError('SESSION_NOT_FOUND');
  return new HermesRewindError('REWIND_FAILED');
};

const textValue = (...values) => values.find((value) => typeof value === 'string' && value.trim()) || '';
const toIso = (value) => {
  if (!value) return null;
  if (typeof value === 'string' && Number.isNaN(Number(value))) return value;
  const numeric = Number(value);
  if (!Number.isFinite(numeric)) return null;
  const millis = numeric < 10_000_000_000 ? numeric * 1000 : numeric;
  return new Date(millis).toISOString();
};

const commandName = (value) => String(value || '')
  .trim()
  .replace(/^\/+/, '')
  .split(/\s+/, 1)[0]
  .toLowerCase();

const stableMessageId = (storedSessionId, role, text, occurrence = 0) => `hermes_${crypto
  .createHash('sha256')
  .update(`${storedSessionId}\0${role || ''}\0${text || ''}\0${occurrence}`)
  .digest('hex')
  .slice(0, 24)}`;

const normalizeHistoryMessages = (storedSessionId, messages) => {
  const occurrences = new Map();
  return messages.map((message) => {
    const role = String(message?.role || 'assistant').toLowerCase();
    const text = textValue(
      message?.text,
      message?.content,
      message?.context,
      message?.message,
      message?.output
    );
    const occurrenceKey = `${role}\0${text}`;
    const occurrence = occurrences.get(occurrenceKey) || 0;
    occurrences.set(occurrenceKey, occurrence + 1);
    return {
      id: String(message?.id || message?.message_id || stableMessageId(storedSessionId, role, text, occurrence)),
      role,
      text,
      ...(message?.createdAt || message?.created_at || message?.timestamp
        ? { createdAt: message.createdAt || message.created_at || message.timestamp }
        : {})
    };
  });
};

const messageOccurrence = (messages, role, text) => messages.filter((message) => (
  message.role === role && message.text === text
)).length;

export class HermesNativeRuntime {
  constructor({ rpc, bindings, persist = () => {}, now = () => Date.now() }) {
    this.rpc = rpc;
    this.bindings = bindings;
    this.persist = persist;
    this.now = now;
    this.runs = new Map();
    // Rewind idempotency: `${storedSessionId}\0${clientRequestId}` -> { body, expiresAt }.
    this.rewindResults = new Map();
    // Per stored session promise tails so a rewind never interleaves with another
    // rewind or with a prompt being bound and registered as a run.
    this.sessionLocks = new Map();
    this.catalogCache = null;
    this.catalogCachedAt = 0;
    this.rpc.on('event', (event) => this.handleEvent(event));
    this.rpc.on('disconnected', () => this.handleDisconnect());
    this.rpc.on('connected', () => this.handleReconnect());
  }

  isAvailable() {
    return Boolean(this.rpc?.url);
  }

  bindingFor(value) {
    const id = String(value || '').trim();
    if (!id) return null;
    if (this.bindings.has(id)) return this.bindings.get(id);
    return Array.from(this.bindings.values()).find((binding) => binding.storedSessionId === id) || null;
  }

  persistBinding({
    aliasId,
    storedSessionId,
    liveSessionId,
    title = '',
    source = '',
    connectionState = '',
    parentSessionId = ''
  }) {
    const now = this.now();
    const previous = this.bindings.get(aliasId);
    const binding = {
      aliasId,
      storedSessionId,
      liveSessionId: liveSessionId || '',
      title: title || previous?.title || '',
      source: source || previous?.source || 'awwal',
      connectionState: connectionState || previous?.connectionState || 'connected',
      parentSessionId: parentSessionId || previous?.parentSessionId || '',
      createdAt: previous?.createdAt || now,
      updatedAt: now
    };
    this.bindings.set(aliasId, binding);
    const canonical = this.bindings.get(storedSessionId);
    this.bindings.set(storedSessionId, {
      ...binding,
      aliasId: storedSessionId,
      createdAt: canonical?.createdAt || binding.createdAt
    });
    for (const [key, existing] of this.bindings.entries()) {
      if (existing.storedSessionId === storedSessionId && key !== aliasId && key !== storedSessionId) {
        this.bindings.set(key, { ...existing, liveSessionId: binding.liveSessionId, updatedAt: now });
      }
    }
    this.persist();
    return binding;
  }

  async createSession({ aliasId = '', title = '', source = 'awwal' } = {}) {
    const created = await this.rpc.request('session.create', {
      title: String(title || '').trim(),
      source: 'awwal',
      close_on_disconnect: false
    });
    const liveSessionId = String(created?.session_id || '').trim();
    const storedSessionId = String(created?.stored_session_id || created?.session_key || '').trim();
    if (!liveSessionId || !storedSessionId) {
      throw new HermesRpcError('Hermes session.create did not return live and stored session identifiers.', { sent: true });
    }
    const canonicalAlias = String(aliasId || storedSessionId).trim();
    const binding = this.persistBinding({ aliasId: canonicalAlias, storedSessionId, liveSessionId, title, source, connectionState: 'connected' });
    return this.sessionFromBinding(binding, { messageCount: Number(created?.message_count) || 0 });
  }

  async activateStoredSession(storedSessionId, { aliasId = '' } = {}) {
    const storedId = String(storedSessionId || '').trim();
    if (!storedId) throw new HermesRpcError('Hermes stored session id is required.');
    let binding = this.bindingFor(storedId);
    let liveSessionId = String(binding?.liveSessionId || '').trim();
    let activated = null;

    if (liveSessionId) {
      try {
        activated = await this.rpc.request('session.activate', { session_id: liveSessionId });
      } catch (_) {
        liveSessionId = '';
      }
    }

    if (!liveSessionId) {
      activated = await this.rpc.request('session.resume', {
        session_id: storedId,
        source: 'awwal',
        close_on_disconnect: false
      });
      liveSessionId = String(activated?.session_id || '').trim();
    }

    if (!liveSessionId) throw new HermesRpcError('Hermes did not activate the stored session.', { sent: true });
    const resolvedStoredSessionId = String(
      activated?.stored_session_id || activated?.session_key || storedId
    ).trim() || storedId;
    binding = this.persistBinding({
      aliasId: String(aliasId || binding?.aliasId || storedId),
      storedSessionId: resolvedStoredSessionId,
      liveSessionId,
      title: binding?.title || '',
      source: binding?.source || 'awwal',
      connectionState: 'connected',
      parentSessionId: binding?.parentSessionId || ''
    });
    return { binding, result: activated || {} };
  }

  async ensureBinding(phoneSessionId, { title = '' } = {}) {
    const aliasId = String(phoneSessionId || 'default').trim() || 'default';
    const existing = this.bindingFor(aliasId);
    if (existing) {
      const activated = await this.activateStoredSession(existing.storedSessionId, { aliasId });
      return activated.binding;
    }
    await this.createSession({ aliasId, title });
    return this.bindingFor(aliasId);
  }

  sessionFromBinding(binding, extra = {}) {
    return {
      agentId: 'hermes',
      sessionId: binding.storedSessionId,
      title: extra.title || binding.title || 'Hermes session',
      summary: extra.summary || '',
      status: extra.status || 'active',
      source: extra.source || binding.source || 'awwal',
      ...(extra.parentSessionId || binding.parentSessionId
        ? { parentSessionId: extra.parentSessionId || binding.parentSessionId }
        : {}),
      messageCount: Number(extra.messageCount) || 0,
      ...(extra.createdAt ? { createdAt: extra.createdAt } : {}),
      ...(extra.lastActivityAt ? { lastActivityAt: extra.lastActivityAt } : {}),
      isRemote: true,
      canDelete: false
    };
  }

  async listSessions() {
    const payload = await this.rpc.request('session.list', { limit: 200 });
    const upstream = Array.isArray(payload?.sessions) ? payload.sessions : [];
    const byStoredId = new Map();
    for (const item of upstream) {
      const storedSessionId = String(item?.stored_session_id || item?.session_key || item?.id || '').trim();
      if (!storedSessionId) continue;
      const existing = this.bindingFor(storedSessionId);
      const binding = this.persistBinding({
        aliasId: storedSessionId,
        storedSessionId,
        liveSessionId: existing?.liveSessionId || '',
        title: String(item.title || ''),
        source: String(item.source || existing?.source || 'hermes'),
        connectionState: existing?.connectionState || 'disconnected',
        parentSessionId: String(item.parent_session_id || existing?.parentSessionId || '')
      });
      byStoredId.set(storedSessionId, this.sessionFromBinding(binding, {
        title: String(item.title || ''),
        summary: String(item.preview || item.summary || ''),
        source: String(item.source || 'hermes'),
        parentSessionId: item.parent_session_id ? String(item.parent_session_id) : '',
        messageCount: Number(item.message_count) || 0,
        createdAt: toIso(item.started_at || item.created_at),
        lastActivityAt: toIso(item.updated_at || item.last_activity_at)
      }));
    }
    for (const binding of this.bindings.values()) {
      if (binding.aliasId !== binding.storedSessionId || byStoredId.has(binding.storedSessionId)) continue;
      byStoredId.set(binding.storedSessionId, this.sessionFromBinding(binding));
    }
    return { sessions: Array.from(byStoredId.values()).slice(0, 200) };
  }

  async activateSession(storedSessionId) {
    const { binding, result } = await this.activateStoredSession(storedSessionId);
    return {
      success: true,
      session: this.sessionFromBinding(binding, {
        messageCount: Number(result?.message_count) || Number(result?.messages?.length) || 0,
        status: result?.running ? 'running' : 'active'
      })
    };
  }

  async sessionMessages(storedSessionId, { offset = 0, limit = 50 } = {}) {
    const { binding } = await this.activateStoredSession(storedSessionId);
    const payload = await this.rpc.request('session.history', { session_id: binding.liveSessionId });
    const all = normalizeHistoryMessages(
      binding.storedSessionId,
      Array.isArray(payload?.messages) ? payload.messages : []
    );
    const safeOffset = Math.max(0, Number(offset) || 0);
    const safeLimit = Math.min(200, Math.max(1, Number(limit) || 50));
    const messages = all.slice(safeOffset, safeOffset + safeLimit);
    const nextOffset = safeOffset + messages.length;
    const hasMore = nextOffset < all.length;
    return {
      sessionId: binding.storedSessionId,
      messages,
      ...(hasMore ? { nextOffset } : {}),
      hasMore
    };
  }

  async commandCatalog({ force = false } = {}) {
    if (!force && this.catalogCache && this.now() - this.catalogCachedAt < 30_000) return this.catalogCache;
    const payload = await this.rpc.request('commands.catalog', {});
    const categoryFor = new Map();
    for (const category of Array.isArray(payload?.categories) ? payload.categories : []) {
      for (const pair of Array.isArray(category?.pairs) ? category.pairs : []) {
        categoryFor.set(commandName(pair?.[0]), String(category.name || 'Hermes'));
      }
    }
    const aliasesFor = new Map();
    for (const [alias, canonical] of Object.entries(payload?.canon || {})) {
      const canonicalName = commandName(canonical);
      const aliasName = commandName(alias);
      if (!canonicalName || !aliasName || canonicalName === aliasName) continue;
      if (!aliasesFor.has(canonicalName)) aliasesFor.set(canonicalName, []);
      aliasesFor.get(canonicalName).push(aliasName);
    }
    const seen = new Set();
    const commands = [];
    for (const pair of Array.isArray(payload?.pairs) ? payload.pairs : []) {
      const name = commandName(pair?.[0]);
      if (!name || seen.has(name)) continue;
      seen.add(name);
      const risk = DANGEROUS_COMMANDS.has(name) || CAUTION_COMMANDS.has(name) ? 'dangerous' : 'normal';
      const surface = TERMINAL_COMMANDS.has(name)
        ? 'unavailable'
        : ['new', 'reset'].includes(name)
        ? 'new_session'
        : name === 'resume' ? 'session_picker' : 'execute';
      commands.push({
        name,
        description: TERMINAL_COMMANDS.has(name)
          ? `/${name} is available only in Hermes Desktop or the terminal.`
          : String(pair?.[1] || `Run /${name}`).slice(0, 160),
        args: [],
        scope: ['chat'],
        category: categoryFor.get(name) || (name.startsWith('skill-') ? 'Skills' : 'Hermes'),
        aliases: Array.from(new Set(aliasesFor.get(name) || [])),
        surface,
        risk
      });
    }
    this.catalogCache = { commands, canon: payload?.canon || {}, warning: String(payload?.warning || '') };
    this.catalogCachedAt = this.now();
    return this.catalogCache;
  }

  async completeCommand({ text, sessionId = '' }) {
    const catalog = await this.commandCatalog();
    const allowed = new Set(catalog.commands
      .filter((command) => command.surface !== 'unavailable')
      .map((command) => command.name));
    const input = String(text || '');
    const requested = commandName(input);
    const canonical = commandName(catalog.canon[`/${requested}`.toLowerCase()] || requested);
    const binding = sessionId ? this.bindingFor(sessionId) : null;
    const payload = await this.rpc.request('complete.slash', {
      text: input,
      ...(binding?.liveSessionId ? { session_id: binding.liveSessionId } : {})
    });
    const replaceFrom = Number(payload?.replace_from) || 1;
    const completingArgument = replaceFrom > 1;
    const items = (Array.isArray(payload?.items) ? payload.items : [])
      .filter((item) => completingArgument
        ? allowed.has(canonical)
        : allowed.has(commandName(item?.text || item?.display)))
      .map((item) => ({
        text: String(item.text || ''),
        display: String(item.display || item.text || ''),
        description: String(item.meta || ''),
        meta: String(item.meta || '')
      }));
    return { items, replaceFrom };
  }

  async executeCommand({ command, rawText, sessionId = 'default' }) {
    const catalog = await this.commandCatalog();
    const requestedName = commandName(command || rawText);
    const canonicalText = catalog.canon[`/${requestedName}`.toLowerCase()] || `/${requestedName}`;
    const canonical = commandName(canonicalText);
    const commandRow = catalog.commands.find((item) => item.name === canonical);
    if (!commandRow || commandRow.surface === 'unavailable') {
      return { success: false, type: 'unavailable', text: `/${requestedName || 'command'} is not available on mobile.` };
    }

    const input = String(rawText || `/${canonical}`).trim();
    const arg = input.replace(/^\/?[^\s]+\s*/, '');
    if (canonical === 'new' || canonical === 'reset') {
      const session = await this.createSession({ title: '' });
      return {
        success: true,
        type: 'session_changed',
        session,
        text: 'Started a new Hermes session.',
        message: 'Started a new Hermes session.'
      };
    }
    if (canonical === 'resume' && !arg) {
      const listed = await this.listSessions();
      return {
        success: true,
        type: 'session_picker',
        sessions: listed.sessions,
        text: 'Choose a Hermes session to resume.',
        message: 'Choose a Hermes session to resume.'
      };
    }
    if (canonical === 'resume' && arg) {
      const activated = await this.activateSession(arg);
      return {
        success: true,
        type: 'session_changed',
        session: activated.session,
        text: `Resumed ${activated.session.title}.`,
        message: `Resumed ${activated.session.title}.`
      };
    }

    const binding = await this.ensureBinding(sessionId);
    if (canonical === 'branch') {
      const branched = await this.rpc.request('session.branch', {
        session_id: binding.liveSessionId,
        ...(arg ? { name: arg } : {})
      });
      const liveSessionId = String(branched?.session_id || '').trim();
      const title = String(branched?.title || arg || 'Hermes branch').trim();
      if (!liveSessionId) throw new HermesRpcError('Hermes did not return the branched live session.', { sent: true });
      const listed = await this.rpc.request('session.list', { limit: 200 });
      const stored = (Array.isArray(listed?.sessions) ? listed.sessions : []).find((item) => (
        String(item?.title || '').trim() === title &&
        String(item?.id || item?.stored_session_id || '').trim() !== binding.storedSessionId
      ));
      const storedSessionId = String(stored?.id || stored?.stored_session_id || '').trim();
      if (!storedSessionId) {
        throw new HermesRpcError('Hermes created the branch but did not expose its stored session id.', { sent: true });
      }
      const branchBinding = this.persistBinding({
        aliasId: storedSessionId,
        storedSessionId,
        liveSessionId,
        title,
        source: binding.source || 'awwal',
        connectionState: 'connected',
        parentSessionId: binding.storedSessionId
      });
      return {
        success: true,
        type: 'session_changed',
        session: this.sessionFromBinding(branchBinding, {
          title,
          parentSessionId: binding.storedSessionId,
          messageCount: Number(stored?.message_count) || 0
        }),
        text: `Branched to ${title}.`,
        message: `Branched to ${title}.`
      };
    }
    const executeRpcCommand = async (name, commandArg, depth = 0) => {
      if (depth > 4) throw new HermesRpcError('Hermes command alias recursion limit reached.', { sent: true });
      let result;
      try {
        result = await this.rpc.request('slash.exec', {
          session_id: binding.liveSessionId,
          command: `${name}${commandArg ? ` ${commandArg}` : ''}`
        });
      } catch (error) {
        if (!(error instanceof HermesRpcError) || !error.sent) throw error;
        result = await this.rpc.request('command.dispatch', {
          name,
          arg: commandArg,
          session_id: binding.liveSessionId
        });
      }
      if (result?.type !== 'alias' || !result.target) return result;
      const targetText = String(result.target).replace(/^\/+/, '').trim();
      const targetName = commandName(targetText);
      const targetOwnArg = targetText.replace(/^\S+\s*/, '');
      const nextArg = [targetOwnArg, commandArg].filter(Boolean).join(' ');
      return executeRpcCommand(targetName, nextArg, depth + 1);
    };

    let result;
    try {
      result = await executeRpcCommand(canonical, arg);
    } catch (error) {
      throw error;
    }
    const commandResult = this.commandResult(result, canonical);
    if (canonical === 'compress') {
      const reconciled = await this.activateStoredSession(binding.storedSessionId, {
        aliasId: binding.aliasId
      });
      if (reconciled.binding.storedSessionId !== binding.storedSessionId) {
        return {
          success: true,
          type: 'session_changed',
          session: this.sessionFromBinding(reconciled.binding),
          text: commandResult.text,
          message: commandResult.message || commandResult.text
        };
      }
    }
    return commandResult;
  }

  commandResult(result, command) {
    const type = String(result?.type || '');
    if (type === 'prefill') {
      // Hermes /undo: put the undone user turn back into the composer; never auto-send it.
      const message = String(result?.message || '');
      return {
        success: true,
        type: 'prefill',
        prompt: message,
        message,
        text: String(result?.notice || '') || 'Hermes moved your last message back to the composer.'
      };
    }
    if (type === 'send' || type === 'skill') {
      const message = String(result?.message || '');
      const text = String(result?.notice || message || `Hermes prepared /${command}.`);
      return { success: true, type: 'send', message, prompt: message, text };
    }
    const output = String(result?.output || result?.text || '(no output)');
    return { success: true, type: 'output', message: output, text: output };
  }

  async withSessionLock(key, task) {
    const lockKey = String(key || '');
    const previous = this.sessionLocks.get(lockKey) || Promise.resolve();
    let release;
    const current = new Promise((resolve) => { release = resolve; });
    const tail = previous.then(() => current);
    this.sessionLocks.set(lockKey, tail);
    await previous;
    try {
      return await task();
    } finally {
      release();
      if (this.sessionLocks.get(lockKey) === tail) this.sessionLocks.delete(lockKey);
    }
  }

  cachedRewindResult(cacheKey) {
    const now = this.now();
    for (const [key, entry] of this.rewindResults) {
      if (entry.expiresAt <= now) this.rewindResults.delete(key);
    }
    const hit = this.rewindResults.get(cacheKey);
    return hit ? { ...hit.body } : null;
  }

  rememberRewindResult(cacheKey, body) {
    this.rewindResults.delete(cacheKey);
    this.rewindResults.set(cacheKey, { body: { ...body }, expiresAt: this.now() + REWIND_RESULT_TTL_MS });
    while (this.rewindResults.size > MAX_REWIND_RESULTS) {
      this.rewindResults.delete(this.rewindResults.keys().next().value);
    }
  }

  hasActiveRun(...storedSessionIds) {
    const ids = new Set(storedSessionIds.filter(Boolean));
    return Array.from(this.runs.values()).some((run) => ids.has(run.storedSessionId) && !run.terminal);
  }

  /**
   * Hermes-native rewind of the newest user turn (and everything after it) for
   * "edit last message" and "regenerate". Uses the disk-consistent
   * `command.dispatch` name "undo" (rewind_to_message soft-delete), never the
   * in-memory-only `/retry` or `session.undo`.
   */
  async rewindLastTurn(storedSessionId, { expectedLastUserMessageId, clientRequestId, requestId = '' } = {}) {
    const requestedId = String(storedSessionId || '').trim();
    const expectedId = String(expectedLastUserMessageId || '');
    const lockKey = this.bindingFor(requestedId)?.storedSessionId || requestedId;
    const cacheKey = `${requestedId}\0${String(clientRequestId || '')}`;
    const logResult = (status, code) => {
      // Never log prompt, prefill or notice text: only correlation id, code and status.
      const line = `[Bridge:hermes] requestId=${requestId || 'unknown'} rewind code=${code} status=${status}`;
      if (status >= 400) console.warn(line); else console.info(line);
    };

    const cached = this.cachedRewindResult(cacheKey);
    if (cached) {
      logResult(200, 'REPLAYED');
      return cached;
    }
    try {
      return await this.withSessionLock(lockKey, async () => {
        // A duplicate that waited behind the first request replays its result.
        const replay = this.cachedRewindResult(cacheKey);
        if (replay) {
          logResult(200, 'REPLAYED');
          return replay;
        }
        if (this.hasActiveRun(requestedId, lockKey)) throw new HermesRewindError('SESSION_BUSY');

        let binding;
        let history;
        try {
          ({ binding } = await this.activateStoredSession(requestedId));
          history = await this.rpc.request('session.history', { session_id: binding.liveSessionId });
        } catch (error) {
          throw rewindErrorFromRpc(error);
        }
        if (this.hasActiveRun(binding.storedSessionId)) throw new HermesRewindError('SESSION_BUSY');
        const messages = normalizeHistoryMessages(
          binding.storedSessionId,
          Array.isArray(history?.messages) ? history.messages : []
        );
        const lastUser = [...messages].reverse().find((message) => message.role === 'user');
        if (!lastUser) throw new HermesRewindError('NOTHING_TO_UNDO');
        if (lastUser.id !== expectedId) throw new HermesRewindError('TRANSCRIPT_DIVERGED');

        let result;
        try {
          result = await this.rpc.request('command.dispatch', {
            name: 'undo',
            arg: '',
            session_id: binding.liveSessionId
          });
        } catch (error) {
          throw rewindErrorFromRpc(error);
        }
        if (result?.type !== 'prefill') {
          throw new HermesRewindError('REWIND_FAILED', { message: 'Hermes returned an unexpected undo result' });
        }
        const body = {
          success: true,
          sessionId: binding.storedSessionId,
          rewoundTurns: 1,
          prefill: String(result.message || ''),
          notice: String(result.notice || '')
        };
        this.rememberRewindResult(cacheKey, body);
        logResult(200, 'REWOUND');
        return { ...body };
      });
    } catch (error) {
      const rewindError = rewindErrorFromRpc(error);
      logResult(rewindError.status, rewindError.code);
      throw rewindError;
    }
  }

  async registerPromptRun({ prompt, sessionId }) {
    const binding = await this.ensureBinding(sessionId, { title: String(prompt || '').slice(0, 80) });
    let baselineCount = 0;
    let baselineMessages = [];
    try {
      const history = await this.rpc.request('session.history', { session_id: binding.liveSessionId });
      baselineCount = Number(history?.count) || Number(history?.messages?.length) || 0;
      baselineMessages = normalizeHistoryMessages(
        binding.storedSessionId,
        Array.isArray(history?.messages) ? history.messages : []
      );
    } catch (_) {
      // A new lazy Hermes session may not have a stored transcript yet.
    }

    const runId = `rpc_${crypto.randomUUID()}`;
    const run = {
      runId,
      storedSessionId: binding.storedSessionId,
      liveSessionId: binding.liveSessionId,
      baselineCount,
      prompt: String(prompt || ''),
      status: 'submitting',
      terminal: false,
      output: '',
      partial: '',
      error: '',
      createdAt: new Date(this.now()).toISOString(),
      updatedAt: new Date(this.now()).toISOString(),
      baselineMessages,
      userMessageId: stableMessageId(
        binding.storedSessionId,
        'user',
        String(prompt || ''),
        messageOccurrence(baselineMessages, 'user', String(prompt || ''))
      ),
      assistantMessageId: '',
      subscribers: new Set()
    };
    this.pruneTerminalRuns();
    this.runs.set(runId, run);
    return { binding, run, runId };
  }

  async streamPrompt({ prompt, sessionId, emit, res }) {
    const lockKey = this.bindingFor(sessionId)?.storedSessionId || '';
    const register = () => this.registerPromptRun({ prompt, sessionId });
    const { binding, run, runId } = lockKey
      ? await this.withSessionLock(lockKey, register)
      : await register();

    let finishStream;
    const finished = new Promise((resolve) => { finishStream = resolve; });
    const subscriber = { emit, res, resolve: finishStream };
    run.subscribers.add(subscriber);
    const disconnect = () => {
      run.subscribers.delete(subscriber);
      finishStream();
    };
    res.once?.('close', disconnect);
    if (res.destroyed || res.writableEnded) disconnect();

    try {
      await this.rpc.request('prompt.submit', {
        session_id: binding.liveSessionId,
        text: run.prompt
      });
      // Hermes can emit the complete event in the same WebSocket read batch as
      // the prompt.submit response. Do not overwrite that terminal state when
      // this promise continuation runs after the event callbacks.
      if (!run.terminal) run.status = 'running';
      run.updatedAt = new Date(this.now()).toISOString();
      emit.thought('RUNNING', 'Hermes run submitted', 'Hermes accepted the prompt.', {
        runId,
        category: 'run',
        sessionId: binding.storedSessionId,
        remoteMessageId: run.userMessageId
      });
    } catch (error) {
      // A rejected prompt has no upstream run. Keeping it would capture the next prompt's events.
      if (!error?.sent || error.rejected) {
        res.off?.('close', disconnect);
        this.runs.delete(runId);
        run.subscribers.delete(subscriber);
        throw error;
      }
      run.status = 'reconnecting';
      run.updatedAt = new Date(this.now()).toISOString();
      emit.thought('RUNNING', 'Hermes stream interrupted', 'The submission may already be running; Awwal will reconnect without sending it again.', {
        runId,
        category: 'run',
        sessionId: binding.storedSessionId
      });
      run.subscribers.delete(subscriber);
      res.off?.('close', disconnect);
      res.end();
      return true;
    }

    if (run.terminal) finishStream();
    await finished;
    res.off?.('close', disconnect);
    run.subscribers.delete(subscriber);
    if (!res.writableEnded && !res.destroyed) res.end();
    return true;
  }

  runForLiveSession(liveSessionId) {
    return Array.from(this.runs.values()).find((run) => run.liveSessionId === liveSessionId && !run.terminal) || null;
  }

  notify(run, callback) {
    for (const subscriber of run.subscribers) {
      try { callback(subscriber.emit); } catch (_) { /* client disconnected */ }
    }
  }

  finishRun(run) {
    for (const subscriber of run.subscribers) subscriber.resolve();
    if (run.terminal) {
      // Canonical history remains in Hermes; recovery only needs the final result.
      run.baselineMessages = [];
      run.prompt = '';
      run.partial = '';
      this.pruneTerminalRuns();
    }
  }

  pruneTerminalRuns() {
    const terminal = Array.from(this.runs.values())
      .filter((run) => run.terminal)
      .sort((left, right) => Date.parse(right.updatedAt) - Date.parse(left.updatedAt));
    for (const [index, run] of terminal.entries()) {
      if (index >= MAX_TERMINAL_RUNS || this.now() - Date.parse(run.updatedAt) > TERMINAL_RUN_TTL_MS) {
        this.runs.delete(run.runId);
      }
    }
  }

  handleEvent(event) {
    const type = String(event?.type || '');
    const liveSessionId = String(event?.session_id || '');
    const payload = event?.payload && typeof event.payload === 'object' ? event.payload : {};
    const run = this.runForLiveSession(liveSessionId);
    if (!run) return;
    run.updatedAt = new Date(this.now()).toISOString();
    const eventId = String(
      payload.id || payload.event_id || payload.call_id || payload.tool_id || payload.request_id || ''
    );
    const upstreamMessageId = String(payload.message_id || payload.messageId || '');
    const common = { runId: run.runId, eventId: eventId || undefined };

    if (type === 'message.delta') {
      // Whitespace-only deltas are content: dropping them joins words and paragraphs together.
      const text = [payload.text, payload.delta].find((value) => typeof value === 'string' && value) || '';
      if (!text) return;
      run.partial += text;
      this.notify(run, (emit) => emit.text(text, {
        ...common,
        ...(upstreamMessageId ? { remoteMessageId: upstreamMessageId } : {})
      }));
      return;
    }
    if (type === 'message.complete') {
      const output = textValue(payload.text, payload.output, run.partial);
      run.assistantMessageId = upstreamMessageId || stableMessageId(
        run.storedSessionId,
        'assistant',
        output,
        messageOccurrence(run.baselineMessages, 'assistant', output)
      );
      run.output = output.slice(0, 200_000);
      run.status = payload.status === 'interrupted' ? 'cancelled' : payload.status === 'error' ? 'failed' : 'completed';
      run.terminal = true;
      run.error = run.status === 'failed' ? textValue(payload.error, payload.warning, 'Hermes run failed.') : '';
      if (!run.partial && output) {
        this.notify(run, (emit) => emit.text(output, { ...common, remoteMessageId: run.assistantMessageId }));
      } else {
        // Hermes' stable message.complete event has no upstream message id. Send a
        // metadata-only text frame so Android can bind the completed assistant row
        // to the same deterministic id later returned by session.history.
        this.notify(run, (emit) => emit.text('', { ...common, remoteMessageId: run.assistantMessageId }));
      }
      const state = run.status === 'completed' ? 'SUCCESS' : run.status === 'cancelled' ? 'CANCELLED' : 'FAILED';
      const activity = run.status === 'completed' ? 'Hermes run completed' : run.status === 'cancelled' ? 'Hermes run stopped' : 'Hermes run failed';
      this.notify(run, (emit) => emit.thought(state, activity, run.error || 'Run finished.', {
        ...common,
        category: 'run'
      }));
      this.finishRun(run);
      return;
    }
    if (type.startsWith('tool.')) {
      const toolName = String(payload.name || payload.tool || payload.tool_name || 'tool');
      const status = type.endsWith('.complete') ? 'completed' : type.endsWith('.progress') ? 'running' : 'started';
      const activity = status === 'completed' ? `${toolName} completed` : status === 'running' ? `Running ${toolName}` : `Starting ${toolName}`;
      const detail = textValue(
        payload.detail,
        payload.message,
        payload.summary,
        payload.context,
        payload.result_text,
        payload.output,
        payload.command,
        'Tool activity'
      );
      this.notify(run, (emit) => emit.thought('RUNNING', activity, detail, {
        ...common,
        category: 'tool',
        toolName,
        status,
        durationMs: Number(payload.duration_ms || payload.durationMs) ||
          (Number(payload.duration_s) > 0 ? Number(payload.duration_s) * 1000 : undefined)
      }));
      return;
    }
    if (type === 'reasoning.delta' || type === 'thinking.delta') {
      const detail = textValue(payload.text, payload.delta, payload.message, 'Hermes is thinking.');
      this.notify(run, (emit) => emit.thought('RUNNING', 'Reasoning', detail, { ...common, category: 'reasoning' }));
      return;
    }
    if (type === 'approval.request') {
      const approvalId = String(payload.request_id || payload.id || eventId || `approval_${this.now()}`);
      const prompt = textValue(payload.prompt, payload.message, payload.command, 'Hermes requests approval.');
      const choices = (Array.isArray(payload.choices) ? payload.choices : ['once', 'deny']).map((choice) => (
        typeof choice === 'string' ? { id: choice, label: choice === 'once' ? 'Approve once' : choice } : choice
      ));
      this.notify(run, (emit) => {
        emit.action({
          actionId: approvalId,
          approvalId,
          runId: run.runId,
          status: 'PENDING',
          kind: 'approval_request',
          title: 'Approval needed',
          prompt,
          choices,
          metadata: redactSecrets(payload)
        });
        emit.thought('WAITING_APPROVAL', 'Waiting for approval', prompt, { ...common, category: 'approval', actionId: approvalId });
      });
      return;
    }
    if (type === 'error') {
      run.status = 'failed';
      run.terminal = true;
      run.error = textValue(payload.message, payload.error, 'Hermes run failed.').slice(0, 2_000);
      this.notify(run, (emit) => emit.thought('FAILED', 'Hermes run failed', run.error, { ...common, category: 'run' }));
      this.finishRun(run);
    }
  }

  handleDisconnect() {
    for (const run of this.runs.values()) {
      if (run.terminal || !['submitting', 'running'].includes(run.status)) continue;
      run.status = 'reconnecting';
      run.updatedAt = new Date(this.now()).toISOString();
      this.notify(run, (emit) => emit.thought(
        'RUNNING',
        'Hermes stream interrupted',
        'The run remains on the VPS; Awwal will reconnect without resubmitting the prompt.',
        { runId: run.runId, category: 'run', sessionId: run.storedSessionId }
      ));
      this.finishRun(run);
    }
    for (const [key, binding] of this.bindings.entries()) {
      this.bindings.set(key, { ...binding, connectionState: 'reconnecting', updatedAt: this.now() });
    }
    this.persist();
  }

  handleReconnect() {
    for (const run of this.runs.values()) {
      if (run.terminal || run.status !== 'reconnecting') continue;
      this.refreshRun(run).catch(() => {});
    }
  }

  async refreshRun(run) {
    const { binding, result } = await this.activateStoredSession(run.storedSessionId);
    run.liveSessionId = binding.liveSessionId;
    const history = await this.rpc.request('session.history', { session_id: binding.liveSessionId });
    const messages = normalizeHistoryMessages(
      run.storedSessionId,
      Array.isArray(history?.messages) ? history.messages : []
    );
    const afterSubmission = messages.slice(run.baselineCount);
    const assistant = [...afterSubmission].reverse().find((message) => message.role === 'assistant' && message.text);
    // While Hermes reports the session as running, an assistant message is an interim one.
    if (assistant && result?.running !== true) {
      run.output = assistant.text.slice(0, 200_000);
      run.assistantMessageId = assistant.id;
      run.partial = run.output;
      run.status = 'completed';
      run.terminal = true;
      run.updatedAt = new Date(this.now()).toISOString();
      this.finishRun(run);
      return;
    }
    run.status = 'running';
    run.updatedAt = new Date(this.now()).toISOString();
  }

  async getRunStatus(runId) {
    this.pruneTerminalRuns();
    const run = this.runs.get(String(runId || ''));
    if (!run) return { httpStatus: 404, body: { success: false, error: 'Run not found.' } };
    if (!run.terminal && this.rpc.connected) {
      try { await this.refreshRun(run); } catch (_) { run.status = 'reconnecting'; }
    }
    return {
      runId: run.runId,
      status: run.status,
      terminal: run.terminal,
      ...(run.output ? { output: run.output } : {}),
      ...(run.error ? { error: run.error } : {}),
      userMessageId: run.userMessageId,
      ...(run.assistantMessageId ? { assistantMessageId: run.assistantMessageId } : {}),
      createdAt: run.createdAt,
      updatedAt: run.updatedAt
    };
  }

  async executeAction({ action, payload = {}, sessionId = 'default' }) {
    const run = this.runs.get(String(payload.runId || payload.run_id || ''));
    const binding = run
      ? (await this.activateStoredSession(run.storedSessionId)).binding
      : await this.ensureBinding(sessionId);
    if (['run.stop', 'stop', 'cancel'].includes(action)) {
      await this.rpc.request('session.interrupt', { session_id: binding.liveSessionId });
      if (run) {
        run.status = 'cancelled';
        run.terminal = true;
        run.updatedAt = new Date(this.now()).toISOString();
        this.finishRun(run);
      }
      return { success: true, text: 'Hermes run stop requested.' };
    }
    if (action === 'approval.respond' || action === 'approval_response') {
      const decision = String(payload.decision || payload.choice || payload.status || 'deny').toLowerCase();
      const choice = ['approve', 'approved', 'allow', 'yes'].includes(decision) ? 'once' : decision;
      const result = await this.rpc.request('approval.respond', {
        session_id: binding.liveSessionId,
        choice,
        all: Boolean(payload.all)
      });
      return { success: true, text: 'Hermes approval response sent.', resolved: result?.resolved };
    }
    return { status: 400, body: { success: false, error: `Hermes does not support action "${action || 'unknown'}".` } };
  }
}

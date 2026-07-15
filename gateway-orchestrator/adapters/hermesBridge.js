import { createOpenAICompatibleBridge } from './createOpenAICompatibleBridge.js';
import { fetchWithTimeout } from './awwalAgentContract.js';
import { redactSecrets } from '../lib/awwalFrameNormalizer.js';

const DEFAULT_COMMANDS = [
  { name: 'start', description: 'Start or reset Hermes', args: [], scope: ['chat'] },
  { name: 'help', description: 'Show Awwal bridge commands for Hermes', args: [], scope: ['chat'] },
  { name: 'settings', description: 'Show Hermes bridge settings status', args: [], scope: ['chat'] },
  { name: 'status', description: 'Show live Hermes API health', args: [], scope: ['chat', 'tools'] },
  { name: 'tools', description: 'List live Hermes API toolsets', args: [], scope: ['chat', 'tools'] },
  { name: 'skills', description: 'List live Hermes API skills', args: [], scope: ['chat', 'skills'] },
  { name: 'sessions', description: 'List live Hermes sessions', args: [], scope: ['chat', 'sessions'] },
  { name: 'memory', description: 'Show Hermes memory capability status', args: [], scope: ['chat', 'memory'] },
  { name: 'summarize', description: 'Ask Hermes to summarize in chat context', args: [{ name: 'target', type: 'string', required: false }], scope: ['chat'] }
];

const DEFAULT_CAPABILITIES = ['chat', 'thoughts', 'tools', 'commands'];
const DEFAULT_RUNTIME_CAPABILITIES = {
  streaming: true,
  chatCompletions: true,
  responses: false,
  runs: false,
  runEventsSse: false,
  runStop: false,
  commands: true,
  actions: true,
  approvals: false,
  sessions: false,
  toolProgress: true,
  tools: true,
  skills: true,
  toolsets: true,
  memory: false,
  sdui: false,
  attachments: { files: false, images: false, vision: false },
  source: 'bridge'
};

function formatToolsets(toolsets) {
  const items = Array.isArray(toolsets?.data) ? toolsets.data : Array.isArray(toolsets) ? toolsets : [];
  if (!items.length) return 'Hermes did not report toolsets from /v1/toolsets.';
  return items.slice(0, 24).map((item) => {
    const state = item.enabled ? 'enabled' : 'disabled';
    const configured = item.configured === false ? ', not configured' : '';
    return `/${item.name || 'toolset'} — ${item.label || item.description || 'Hermes toolset'} (${state}${configured})`;
  }).join('\n');
}

function formatSkills(skills) {
  const items = Array.isArray(skills?.data) ? skills.data : Array.isArray(skills) ? skills : [];
  if (!items.length) return 'Hermes did not report skills from /v1/skills.';
  return items.slice(0, 30).map((item) => `/${item.name || 'skill'} — ${item.description || item.category || 'Hermes skill'}`).join('\n');
}

function summarizeHealth(health) {
  return [
    `Hermes API: ${health.status || 'unknown'}`,
    `Version: ${health.version || 'unknown'}`,
    `Gateway state: ${health.gateway_state || 'unknown'}`,
    `Active agents: ${health.active_agents ?? 'unknown'}`,
    `Busy: ${health.gateway_busy ?? 'unknown'}`
  ].join('\n');
}

function flattenKeys(value, out = new Set()) {
  if (Array.isArray(value)) {
    value.forEach((item) => flattenKeys(item, out));
    return out;
  }
  if (typeof value === 'string') {
    out.add(value.toLowerCase());
    return out;
  }
  if (!value || typeof value !== 'object') return out;
  for (const [key, item] of Object.entries(value)) {
    out.add(String(key).toLowerCase());
    if (typeof item === 'string') out.add(item.toLowerCase());
    flattenKeys(item, out);
  }
  return out;
}

function hasAny(source, names) {
  const keys = flattenKeys(source);
  return names.some((name) => keys.has(name) || keys.has(name.replace(/_/g, '-')) || keys.has(name.replace(/_/g, '.')));
}

function runtimeFromProbe(probe = {}) {
  const capabilities = probe.capabilities || {};
  const runs = hasAny(capabilities, ['runs', 'run_submission', 'run.submission', 'run-submission']);
  const runEventsSse = hasAny(capabilities, ['run_events_sse', 'run.events.sse', 'run-events-sse', 'events_sse']);
  const approvals = hasAny(capabilities, ['approval', 'approvals', 'approval_request', 'approval.request']);
  const sessions = hasAny(capabilities, ['sessions', 'session_list', 'session.messages']);
  const memory = hasAny(capabilities, ['memory', 'memories']);
  return {
    ...DEFAULT_RUNTIME_CAPABILITIES,
    runs,
    runEventsSse,
    runStop: runs && hasAny(capabilities, ['run_stop', 'run.stop', 'stop']),
    approvals,
    sessions,
    memory,
    tools: true,
    skills: true,
    toolsets: true,
    source: runs && runEventsSse ? 'live-hermes-runs' : 'live-hermes-fallback'
  };
}

function commandCapabilities(runtime) {
  return DEFAULT_COMMANDS.filter((command) => {
    if (command.name === 'sessions') return runtime.sessions;
    return true;
  });
}

function normalizeRunId(payload, fallback) {
  return String(payload?.runId || payload?.run_id || payload?.id || fallback || '').trim();
}

function parseJsonMaybe(data) {
  try { return JSON.parse(data); } catch (_) { return { message: String(data || '') }; }
}

function firstText(...values) {
  return values.find((value) => typeof value === 'string' && value.trim()) || '';
}

function deltaText(payload) {
  return firstText(
    payload.text,
    typeof payload.delta === 'string' ? payload.delta : null,
    typeof payload.content === 'string' ? payload.content : null,
    payload.message?.content,
    payload.data?.text,
    payload.data?.delta
  );
}

function finalOutputText(payload) {
  return firstText(
    payload.output_text,
    typeof payload.output === 'string' ? payload.output : null,
    typeof payload.result === 'string' ? payload.result : null,
    payload.message?.content,
    payload.data?.output_text,
    typeof payload.data?.output === 'string' ? payload.data.output : null,
    payload.result?.text,
    payload.result?.content,
    payload.response?.output_text,
    payload.response?.text
  );
}

function mapRunEvent({ eventName, data, emit, runId, allowFinalOutput = true }) {
  const payload = parseJsonMaybe(data);
  const kind = String(payload.type || payload.event || eventName || '').toLowerCase();
  const eventId = String(payload.eventId || payload.event_id || payload.id || '');
  const common = { runId, eventId: eventId || undefined };

  if (/message.*delta|text.*delta|response.*delta/.test(kind)) {
    const text = deltaText(payload);
    if (text) emit.text(text, common);
    return { emittedText: Boolean(text), terminalState: null };
  }
  if (/tool/.test(kind)) {
    const toolName = payload.toolName || payload.tool_name || payload.tool || payload.name || payload.data?.name || 'tool';
    const detail = payload.detail || payload.message || payload.status || payload.data?.detail || 'Tool activity';
    const status = /completed|finished|succeeded/.test(kind) ? 'completed' : /failed|error/.test(kind) ? 'failed' : 'started';
    const activity = status === 'completed' ? `${toolName} completed` : status === 'failed' ? `${toolName} failed` : `Running ${toolName}`;
    emit.thought('RUNNING', activity, String(detail), {
      ...common,
      category: 'tool',
      toolName: String(toolName),
      status,
      durationMs: Number(payload.durationMs || payload.duration_ms || payload.data?.duration_ms) || undefined
    });
    return { emittedText: false, terminalState: null };
  }
  if (/reason|thinking/.test(kind)) {
    const thought = payload.thought || payload.text || payload.message || payload.summary || 'Reasoning update';
    emit.thought('RUNNING', 'Reasoning', String(thought), { ...common, category: 'reasoning' });
    return { emittedText: false, terminalState: null };
  }
  if (/memory/.test(kind)) {
    const thought = payload.text || payload.message || payload.summary || 'Memory update';
    emit.thought('RUNNING', 'Memory', String(thought), { ...common, category: 'memory' });
    return { emittedText: false, terminalState: null };
  }
  if (/approval.*request|requires.*approval/.test(kind)) {
    const actionId = String(payload.actionId || payload.action_id || payload.approvalId || payload.approval_id || eventId || `approval_${Date.now()}`);
    const prompt = payload.prompt || payload.message || payload.description || 'Hermes requests approval.';
    const choices = Array.isArray(payload.choices) ? payload.choices : [
      { id: 'approve', label: 'Approve' },
      { id: 'deny', label: 'Deny' }
    ];
    emit.action({
      actionId,
      status: 'PENDING',
      kind: 'approval_request',
      runId,
      approvalId: actionId,
      title: payload.title || 'Approval needed',
      prompt: String(prompt),
      choices,
      metadata: redactSecrets(payload.metadata || {})
    });
    emit.thought('WAITING_APPROVAL', 'Waiting for approval', String(prompt), { ...common, category: 'approval', actionId });
    return { emittedText: false, terminalState: null };
  }
  if (/completed|succeeded|success/.test(kind)) {
    const output = allowFinalOutput ? finalOutputText(payload) : '';
    if (output) emit.text(output, common);
    emit.thought('SUCCESS', 'Hermes run completed', payload.message || 'Run completed.', { ...common, category: 'run' });
    return { emittedText: Boolean(output), terminalState: 'SUCCESS' };
  }
  if (/failed|error/.test(kind)) {
    emit.thought('FAILED', 'Hermes run failed', payload.error || payload.message || 'Run failed.', { ...common, category: 'run' });
    return { emittedText: false, terminalState: 'FAILED' };
  }
  if (/cancelled|canceled|stopped/.test(kind)) {
    emit.thought('CANCELLED', 'Hermes run stopped', payload.message || 'Run stopped.', { ...common, category: 'run' });
    return { emittedText: false, terminalState: 'CANCELLED' };
  }
  return { emittedText: false, terminalState: null };
}

export function createHermesBridge({
  bridgeKey,
  upstreamUrl,
  upstreamKey,
  requestTimeoutMs = 15000,
  publicBasePath = '/agents/hermes'
}) {
  const normalizedUpstream = String(upstreamUrl || '').replace(/\/+$/, '');
  let cachedProbe = null;
  let cachedProbeAt = 0;
  const probeTtlMs = 30_000;

  async function fetchHermesJson(path, options = {}) {
    if (!normalizedUpstream || !upstreamKey) throw new Error('Hermes upstream is not configured.');
    const response = await fetchWithTimeout(`${normalizedUpstream}${path}`, {
      method: options.method || 'GET',
      headers: {
        Authorization: `Bearer ${upstreamKey}`,
        'Content-Type': 'application/json',
        Accept: options.accept || 'application/json',
        ...(options.headers || {})
      },
      ...(options.body !== undefined ? { body: JSON.stringify(options.body) } : {})
    }, requestTimeoutMs);
    if (!response.ok) {
      const error = new Error(`Hermes upstream returned HTTP ${response.status}.`);
      error.status = response.status;
      throw error;
    }
    if (options.raw) return response;
    return response.json();
  }

  async function probeHermes({ force = false } = {}) {
    const now = Date.now();
    if (!force && cachedProbe && now - cachedProbeAt < probeTtlMs) return cachedProbe;
    const probe = { capabilities: {}, health: null };
    try { probe.capabilities = await fetchHermesJson('/v1/capabilities'); } catch (error) { probe.capabilitiesError = error.message; }
    try { probe.health = await fetchHermesJson('/health/detailed'); } catch (_) { /* optional */ }
    cachedProbe = { ...probe, runtime: runtimeFromProbe(probe) };
    cachedProbeAt = now;
    return cachedProbe;
  }

  async function streamRunsApi({ prompt, sessionId, emit, res }) {
    const probe = await probeHermes();
    if (!probe.runtime.runs || !probe.runtime.runEventsSse) return false;

    let submittedRunId = null;
    try {
      const created = await fetchHermesJson('/v1/runs', {
        method: 'POST',
        body: {
          input: prompt,
          prompt,
          sessionId,
          session_id: sessionId,
          metadata: { source: 'awwal' }
        }
      });
      const runId = normalizeRunId(created);
      if (!runId) throw new Error('Hermes run submission did not return a run id.');
      submittedRunId = runId;

      emit.thought('RUNNING', 'Hermes run submitted', `Run ${runId} started.`, { runId, category: 'run' });

      const response = await fetchHermesJson(`/v1/runs/${encodeURIComponent(runId)}/events`, {
        raw: true,
        accept: 'text/event-stream'
      });
      if (!response.body) throw new Error('Hermes run events stream did not include a body.');

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let pending = '';
      let emittedText = false;
      let terminalState = null;
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        pending += decoder.decode(value, { stream: true });
        const chunks = pending.split('\n\n');
        pending = chunks.pop() || '';
        for (const chunk of chunks) {
          const wrappedEmit = { ...emit, text(text, extra) { emittedText = true; emit.text(text, extra); } };
          const lines = chunk.split('\n');
          let eventName = 'message';
          const dataLines = [];
          for (const line of lines) {
            if (line.startsWith('event:')) eventName = line.slice(6).trim() || 'message';
            if (line.startsWith('data:')) dataLines.push(line.slice(5).trimStart());
          }
          const data = dataLines.join('\n').trim();
          if (!data || data === '[DONE]') continue;
          const mapped = mapRunEvent({ eventName, data, emit: wrappedEmit, runId, allowFinalOutput: !emittedText });
          terminalState = mapped.terminalState || terminalState;
        }
      }
      if (pending.trim()) {
        const lines = pending.trim().split('\n');
        const eventName = lines.find((line) => line.startsWith('event:'))?.slice(6).trim() || 'message';
        const data = lines.filter((line) => line.startsWith('data:')).map((line) => line.slice(5).trimStart()).join('\n').trim();
        if (data) {
          const mapped = mapRunEvent({ eventName, data, emit, runId, allowFinalOutput: !emittedText });
          emittedText = emittedText || mapped.emittedText;
          terminalState = mapped.terminalState || terminalState;
        }
      }
      if (terminalState === 'SUCCESS' && !emittedText) emit.text('Hermes run completed without text output.', { runId });
      if (!terminalState) {
        emit.thought('RUNNING', 'Hermes stream interrupted', 'The run continues on the VPS; Awwal can reconnect using its run id.', { runId, category: 'run' });
      }
      res.end();
      return true;
    } catch (error) {
      if (submittedRunId) {
        emit.thought('RUNNING', 'Hermes stream interrupted', 'The run continues on the VPS; Awwal can reconnect using its run id.', {
          runId: submittedRunId,
          category: 'run'
        });
        res.end();
        return true;
      }
      if (/HTTP (404|405|501)/.test(error.message || '')) return false;
      throw error;
    }
  }

  return createOpenAICompatibleBridge({
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Self-learning Hermes agent connected through the Awwal bridge',
    capabilities: DEFAULT_CAPABILITIES,
    runtimeCapabilities: DEFAULT_RUNTIME_CAPABILITIES,
    commands: DEFAULT_COMMANDS,
    bridgeKey,
    upstreamUrl,
    upstreamKey,
    requestTimeoutMs,
    publicBasePath,
    model: 'hermes-agent',
    sessionHeaderName: 'X-Hermes-Session-Id',
    includeSessionUser: false,
    async getLiveManifest({ baseManifest }) {
      const probe = await probeHermes();
      return {
        ...baseManifest,
        runtimeCapabilities: probe.runtime,
        commands: commandCapabilities(probe.runtime)
      };
    },
    async getRunStatus({ runId }) {
      const payload = await fetchHermesJson(`/v1/runs/${encodeURIComponent(runId)}`);
      const status = String(payload.status || payload.state || 'unknown').toLowerCase();
      const output = finalOutputText(payload);
      const error = firstText(payload.error?.message, payload.error, payload.message);
      return {
        runId,
        status,
        terminal: ['completed', 'succeeded', 'success', 'failed', 'cancelled', 'canceled', 'stopped'].includes(status),
        ...(output ? { output: output.slice(0, 200_000) } : {}),
        ...(error && /failed|error/.test(status) ? { error: error.slice(0, 2_000) } : {}),
        createdAt: payload.createdAt || payload.created_at || null,
        updatedAt: payload.updatedAt || payload.updated_at || payload.completedAt || payload.completed_at || null
      };
    },
    async customStreamHandler(ctx) {
      return streamRunsApi(ctx);
    },
    async executeAction({ action, payload = {}, sessionId }) {
      const runId = normalizeRunId(payload);
      if ((action === 'run.stop' || action === 'stop' || action === 'cancel') && runId) {
        await fetchHermesJson(`/v1/runs/${encodeURIComponent(runId)}/stop`, { method: 'POST', body: { sessionId } });
        return { success: true, text: `Hermes run ${runId} stop requested.` };
      }
      if ((action === 'approval.respond' || action === 'approval_response') && runId) {
        const approvalId = String(payload.approvalId || payload.actionId || payload.approval_id || '').trim();
        await fetchHermesJson(`/v1/runs/${encodeURIComponent(runId)}/approval`, {
          method: 'POST',
          body: {
            approvalId,
            approval_id: approvalId,
            decision: payload.decision || payload.choice || payload.status,
            response: payload.response || payload.comment || '',
            sessionId
          }
        });
        return { success: true, text: `Hermes approval response sent for run ${runId}.` };
      }
      return { status: 400, body: { success: false, error: `Hermes bridge does not support action "${action || 'unknown'}" without a runId.` } };
    },
    async listSessions() {
      const payload = await fetchHermesJson('/api/sessions');
      const items = Array.isArray(payload?.sessions) ? payload.sessions : Array.isArray(payload?.data) ? payload.data : Array.isArray(payload) ? payload : [];
      return {
        sessions: items.slice(0, 100).map((item) => ({
          sessionId: String(item.sessionId || item.session_id || item.id || 'default'),
          title: String(item.title || item.name || 'Hermes session'),
          summary: String(item.summary || item.last_message || item.description || ''),
          status: String(item.status || 'active'),
          createdAt: item.createdAt || item.created_at || null,
          lastActivityAt: item.lastActivityAt || item.updated_at || item.last_activity_at || null,
          metadata: redactSecrets(item.metadata || {})
        }))
      };
    },
    async executeCommand({ command }) {
      if (command === 'help') {
        return { success: true, text: 'Awwal bridge commands for live Hermes:\n' + DEFAULT_COMMANDS.map((item) => `/${item.name} - ${item.description}`).join('\n') };
      }
      if (command === 'start') return { success: true, text: 'Hermes bridge is ready. Send a message to start a live Hermes run.' };
      if (command === 'settings') return { success: true, text: `Hermes bridge endpoint: ${publicBasePath}\nModel: hermes-agent\nSession header: X-Hermes-Session-Id` };
      if (command === 'status') return { success: true, text: summarizeHealth(await fetchHermesJson('/health/detailed')) };
      if (command === 'tools') return { success: true, text: formatToolsets(await fetchHermesJson('/v1/toolsets')) };
      if (command === 'skills') return { success: true, text: formatSkills(await fetchHermesJson('/v1/skills')) };
      if (command === 'sessions') {
        const listed = await fetchHermesJson('/api/sessions');
        const items = Array.isArray(listed?.sessions) ? listed.sessions : Array.isArray(listed?.data) ? listed.data : [];
        return { success: true, text: items.length ? items.slice(0, 20).map((s) => `/${s.id || s.sessionId || s.session_id} — ${s.title || s.name || 'Hermes session'}`).join('\n') : 'Hermes did not report sessions.' };
      }
      if (command === 'memory') return { success: true, text: 'Hermes memory is server-side. Live memory events will appear in chat when Hermes emits them.' };
      if (command === 'summarize') return { success: true, text: 'To summarize with live Hermes context, send your summarization request as a normal chat message.' };
      return { status: 404, body: { success: false, error: `Hermes bridge does not expose /${command}.` } };
    },
    parseUpstreamEvent(eventName, data, emit) {
      if (eventName === 'hermes.tool.progress') {
        const payload = parseJsonMaybe(data);
        emit.thought('RUNNING', String(payload.tool || payload.name || 'tool'), String(payload.detail || payload.message || 'Tool in progress'), { category: 'tool', toolName: String(payload.tool || payload.name || 'tool') });
        return true;
      }
      return false;
    }
  });
}

export function renderAdminConsole({ gatewayUrl }) {
  const safeGateway = escapeHtml(gatewayUrl || '');
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Awwal Gateway Admin</title>
  <style>
    :root { color-scheme: dark; --bg:#070b12; --card:#101827; --card2:#151f32; --border:#263247; --text:#f8fafc; --muted:#93a4bb; --ok:#10b981; --warn:#f59e0b; --bad:#ef4444; --accent:#8b5cf6; }
    * { box-sizing:border-box; }
    body { margin:0; min-height:100vh; font-family:Inter, ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background:radial-gradient(circle at top left, rgba(139,92,246,.2), transparent 34%), var(--bg); color:var(--text); }
    .wrap { width:min(1180px, 100%); margin:0 auto; padding:28px; }
    header { display:flex; justify-content:space-between; gap:16px; align-items:flex-start; margin-bottom:18px; }
    h1 { margin:0; font-size:clamp(2rem, 5vw, 3.5rem); letter-spacing:-.05em; }
    h2 { margin:0 0 12px; font-size:1rem; letter-spacing:.08em; text-transform:uppercase; color:var(--muted); }
    p { color:var(--muted); line-height:1.5; }
    .grid { display:grid; grid-template-columns:repeat(12, 1fr); gap:16px; }
    .card { grid-column:span 12; background:linear-gradient(180deg, rgba(21,31,50,.94), rgba(16,24,39,.94)); border:1px solid var(--border); border-radius:22px; padding:18px; box-shadow:0 24px 80px rgba(0,0,0,.28); }
    .half { grid-column:span 6; }
    .third { grid-column:span 4; }
    @media (max-width: 860px) { .half,.third { grid-column:span 12; } header { flex-direction:column; } }
    label { display:block; color:var(--muted); font-size:.85rem; margin-bottom:6px; }
    input { width:100%; border:1px solid var(--border); background:#080d16; color:var(--text); border-radius:12px; padding:12px 14px; font-size:1rem; outline:none; }
    input:focus { border-color:var(--accent); }
    button { border:0; border-radius:999px; padding:10px 15px; background:var(--accent); color:white; font-weight:700; cursor:pointer; }
    button.secondary { background:#223049; color:var(--text); }
    button.danger { background:#7f1d1d; }
    button:disabled { opacity:.55; cursor:not-allowed; }
    .row { display:flex; gap:10px; align-items:center; flex-wrap:wrap; }
    .stat { padding:12px; border:1px solid var(--border); border-radius:16px; background:rgba(255,255,255,.03); }
    .stat b { display:block; font-size:1.6rem; }
    .pill { display:inline-flex; align-items:center; border-radius:999px; padding:4px 9px; border:1px solid var(--border); color:var(--muted); font-size:.78rem; }
    .pill.ok { color:var(--ok); border-color:rgba(16,185,129,.35); }
    .pill.bad { color:var(--bad); border-color:rgba(239,68,68,.35); }
    .list { display:grid; gap:10px; }
    .item { padding:12px; border:1px solid var(--border); border-radius:16px; background:rgba(255,255,255,.03); }
    .item h3 { margin:0 0 6px; font-size:1rem; }
    .meta { color:var(--muted); font-size:.85rem; word-break:break-word; }
    .error { color:#fecaca; background:rgba(239,68,68,.1); border:1px solid rgba(239,68,68,.25); padding:10px 12px; border-radius:12px; }
    .oktext { color:var(--ok); }
    code { background:#080d16; padding:2px 6px; border-radius:6px; color:#c4b5fd; }
  </style>
</head>
<body>
  <div class="wrap">
    <header>
      <div>
        <h1>Awwal admin</h1>
        <p>Self-host gateway console. API key stays in this browser tab memory unless you choose tab storage. No bridge or upstream keys display here.</p>
      </div>
      <a class="pill" href="/setup">Mobile setup</a>
    </header>

    <div class="grid">
      <section class="card">
        <h2>Connect</h2>
        <div class="grid">
          <div class="card half" style="box-shadow:none">
            <label for="gateway">Gateway URL</label>
            <input id="gateway" value="${safeGateway}" autocomplete="off" />
          </div>
          <div class="card half" style="box-shadow:none">
            <label for="key">Gateway API key</label>
            <input id="key" type="password" autocomplete="off" placeholder="Paste GATEWAY_API_KEY" />
          </div>
        </div>
        <div class="row" style="margin-top:12px">
          <button id="load">Load gateway state</button>
          <button id="saveTab" class="secondary">Remember for this tab</button>
          <button id="clear" class="secondary">Clear key</button>
          <span id="status" class="meta">Not loaded.</span>
        </div>
      </section>

      <section class="card third"><h2>Gateway</h2><div id="gatewayState" class="list"><p>No data yet.</p></div></section>
      <section class="card third"><h2>Agents</h2><div id="agentStats" class="list"><p>No data yet.</p></div></section>
      <section class="card third"><h2>Actions</h2><div class="list"><button id="connectHermes">Add / refresh Hermes bridge</button><button id="refresh" class="secondary">Refresh</button></div></section>

      <section class="card half"><h2>Connected agents</h2><div id="agents" class="list"><p>No agents loaded.</p></div></section>
      <section class="card half"><h2>Recent audit</h2><div id="audit" class="list"><p>No audit events loaded.</p></div></section>
    </div>
  </div>
<script>
(() => {
  const $ = (id) => document.getElementById(id);
  const state = { key: sessionStorage.getItem('awwal.admin.key') || '' };
  $('key').value = state.key;

  const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const redact = (value) => String(value ?? '').replace(/Bearer\\s+[^\\s]+/ig, 'Bearer [redacted]').replace(/(token|secret|key|authorization)=([^\\s&]+)/ig, '$1=[redacted]').slice(0, 180);
  const base = () => $('gateway').value.trim().replace(/\/+$/, '');
  const key = () => $('key').value.trim();
  const headers = () => ({ Authorization: 'Bearer ' + key() });
  const setStatus = (text, ok = true) => { $('status').textContent = text; $('status').className = ok ? 'meta oktext' : 'error'; };

  async function api(path, options = {}) {
    const res = await fetch(base() + path, { ...options, headers: { ...headers(), ...(options.headers || {}) } });
    const text = await res.text();
    let body = {};
    try { body = text ? JSON.parse(text) : {}; } catch (_) { body = { text }; }
    if (!res.ok) throw new Error(body.error || ('HTTP ' + res.status));
    return body;
  }

  function renderGateway(discover) {
    $('gatewayState').innerHTML = [
      '<div class="stat"><span class="pill ' + (discover.hermes?.bridgeReady ? 'ok' : 'bad') + '">Hermes bridge ' + (discover.hermes?.bridgeReady ? 'ready' : 'not ready') + '</span></div>',
      '<div class="meta">Gateway: <code>' + esc(discover.gatewayUrl || base()) + '</code></div>',
      '<div class="meta">Hermes registered: ' + esc(Boolean(discover.hermes?.registered)) + '</div>'
    ].join('');
  }

  function renderAgents(payload) {
    const agents = payload.agents || [];
    $('agentStats').innerHTML = '<div class="stat"><b>' + agents.length + '</b><span class="meta">connected agents</span></div>';
    $('agents').innerHTML = agents.length ? agents.map((agent) =>
      '<div class="item">' +
        '<h3>' + esc(agent.name || agent.agentId) + ' <span class="pill ' + (agent.status === 'connected' ? 'ok' : '') + '">' + esc(agent.status || 'unknown') + '</span></h3>' +
        '<div class="meta">ID: <code>' + esc(agent.agentId) + '</code></div>' +
        '<div class="meta">Type: ' + esc(agent.type || 'agent') + '</div>' +
        '<div class="meta">Endpoint: ' + esc(redact(agent.endpoint || '')) + '</div>' +
        '<div class="meta">Capabilities: ' + esc((agent.capabilities || []).join(', ') || 'none') + '</div>' +
      '</div>'
    ).join('') : '<p>No agents connected.</p>';
  }

  function renderAudit(payload) {
    const events = payload.events || [];
    $('audit').innerHTML = events.length ? events.slice(0, 12).map((event) => {
      const details = Object.entries(event.details || {}).map(([k, v]) => esc(k) + '=' + esc(redact(v))).join(' • ');
      return '<div class="item"><h3>' + esc(event.type) + '</h3><div class="meta">' + esc(event.timestamp) + ' • actor ' + esc(event.actor || 'gateway') + '</div><div class="meta">' + (details || 'No details') + '</div></div>';
    }).join('') : '<p>No audit events yet.</p>';
  }

  async function loadAll() {
    if (!base() || !key()) { setStatus('Gateway URL and API key required.', false); return; }
    setStatus('Loading…');
    try {
      const [discover, agents, audit] = await Promise.all([
        api('/api/setup/discover'),
        api('/api/agents'),
        api('/api/audit/events?limit=50')
      ]);
      renderGateway(discover);
      renderAgents(agents);
      renderAudit(audit);
      setStatus('Loaded at ' + new Date().toLocaleTimeString());
    } catch (error) {
      setStatus(error.message, false);
    }
  }

  async function connectHermes() {
    if (!key()) { setStatus('API key required.', false); return; }
    setStatus('Connecting Hermes…');
    try {
      await api('/api/setup/connect-hermes', { method: 'POST' });
      await loadAll();
    } catch (error) {
      setStatus(error.message, false);
    }
  }

  $('load').addEventListener('click', loadAll);
  $('refresh').addEventListener('click', loadAll);
  $('connectHermes').addEventListener('click', connectHermes);
  $('saveTab').addEventListener('click', () => { sessionStorage.setItem('awwal.admin.key', key()); setStatus('Key remembered for this browser tab only.'); });
  $('clear').addEventListener('click', () => { sessionStorage.removeItem('awwal.admin.key'); $('key').value = ''; state.key = ''; setStatus('Key cleared.'); });
})();
</script>
</body>
</html>`;
}

function escapeHtml(value) {
  return String(value || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

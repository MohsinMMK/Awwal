const escapeHtml = (value) => String(value ?? '')
  .replaceAll('&', '&amp;')
  .replaceAll('<', '&lt;')
  .replaceAll('>', '&gt;')
  .replaceAll('"', '&quot;')
  .replaceAll("'", '&#39;');

export const renderDashboard = ({ account = null, gateways = [], signupMode = 'invite', emailEnabled = false }) => `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1">
  <title>Awwal Cloud</title>
  <style>
    :root{color-scheme:light dark;font-family:ui-sans-serif,system-ui,sans-serif;background:#0b0f19;color:#eef2ff}body{margin:0}.shell{max-width:880px;margin:0 auto;padding:40px 20px 80px}.card{background:#151b2b;border:1px solid #2a3550;border-radius:20px;padding:24px;margin:18px 0}.eyebrow{color:#8fb3ff;font-weight:700}.muted{color:#aab4cb}h1{font-size:clamp(2rem,6vw,4.5rem);line-height:1;margin:.25em 0}h2{margin-top:0}input,select,button{box-sizing:border-box;width:100%;min-height:48px;border-radius:12px;border:1px solid #415070;background:#0d1321;color:#fff;padding:12px;margin:6px 0 14px}button,.button{background:#8fb3ff;color:#071127;font-weight:800;cursor:pointer;text-decoration:none;display:inline-grid;place-items:center}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px}.status{display:inline-block;border-radius:999px;background:#24314d;padding:6px 10px}.error{color:#ffb4ab}code{white-space:pre-wrap;word-break:break-word}</style>
</head>
<body><main class="shell">
  <p class="eyebrow">A-W-W-A-L</p><h1>Your Hermes.<br>Your VPS.</h1>
  <p class="muted">Awwal Cloud approves installation and pairing. Messages and agent data travel directly between your phone and VPS.</p>
  ${account ? `
    <section class="card"><h2>${escapeHtml(account.displayName || account.email)}</h2><p class="muted">Signed in as ${escapeHtml(account.email)}</p><button id="logout">Sign out of Cloud</button></section>
    <section class="card"><h2>Add VPS</h2><form id="install-form"><label>Gateway domain<input name="domain" placeholder="awwal.example.com" required></label><label>Hermes mode<select name="mode"><option value="bundled">Install Gateway + Hermes</option><option value="existing">Connect existing Hermes</option></select></label><p class="muted">Existing-Hermes connection details are entered only in your VPS terminal and are never sent to Cloud.</p><button>Create installation command</button></form><p id="install-error" class="error"></p><code id="command"></code></section>
    <section class="card"><h2>Your gateway</h2><div class="grid">${gateways.length ? gateways.map((gateway) => `<article><strong>${escapeHtml(gateway.domain)}</strong><p><span class="status">${escapeHtml(gateway.readiness)}</span></p><p class="muted">${escapeHtml(gateway.version || 'Version pending')}</p></article>`).join('') : '<p class="muted">No VPS is claimed yet.</p>'}</div></section>
  ` : `
    <section class="card"><h2>Sign in</h2><p><a class="button" href="/auth/google/start">Continue with Google</a></p>${emailEnabled ? '<form id="email-form"><label>Email magic link<input type="email" name="email" required></label><button>Email me a sign-in link</button></form>' : ''}<p id="email-status" class="muted">${signupMode === 'invite' ? 'Invite-only beta' : 'Public signup'}${emailEnabled ? '' : ' · Google sign-in'}</p></section>
  `}
</main><script>
const qs=(s)=>document.querySelector(s);
qs('#install-form')?.addEventListener('submit',async e=>{e.preventDefault();const body=Object.fromEntries(new FormData(e.target));const r=await fetch('/v1/installations',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});const j=await r.json();qs('#install-error').textContent=r.ok?'':j.error;qs('#command').textContent=r.ok?j.command:''});
qs('#email-form')?.addEventListener('submit',async e=>{e.preventDefault();const body=Object.fromEntries(new FormData(e.target));const r=await fetch('/v1/auth/email/start',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});const j=await r.json();qs('#email-status').textContent=r.ok?'Check your email for a 10-minute sign-in link.':j.error});
qs('#logout')?.addEventListener('click',async()=>{await fetch('/v1/auth/logout',{method:'POST'});location.reload()});
</script></body></html>`;

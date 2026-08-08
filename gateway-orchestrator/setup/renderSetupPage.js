export function renderSetupPage({ gatewayUrl, setupCode = '', nonce, initialQrDataUrl }) {
  const gateway = String(gatewayUrl || '').replace(/\/+$/, '');
  const safeGateway = gateway
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
  const safeCode = /^[A-Za-z0-9_-]{6,128}$/.test(String(setupCode || ''))
    ? String(setupCode)
    : '';
  const gatewayJson = JSON.stringify(gateway).replace(/</g, '\\u003c');
  const qrJson = JSON.stringify(String(initialQrDataUrl || '')).replace(/</g, '\\u003c');

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Connect Mobile App | Awwal</title>
  <style nonce="${nonce}">
    :root {
      --bg: #0a0e17;
      --card: rgba(18, 26, 43, 0.72);
      --border: rgba(255, 255, 255, 0.08);
      --text: #fff;
      --muted: #8a99ad;
      --accent: #6366f1;
      --ok: #10b981;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      min-height: 100vh;
      font-family: 'Segoe UI', system-ui, sans-serif;
      background: var(--bg);
      color: var(--text);
      display: flex;
      justify-content: center;
      padding: 24px;
    }
    .wrap { width: 100%; max-width: 520px; }
    .card {
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 20px;
      padding: 28px;
      margin-bottom: 16px;
    }
    h1 { margin: 0 0 8px; font-size: 1.5rem; }
    p { color: var(--muted); line-height: 1.5; }
    .qr {
      display: flex;
      justify-content: center;
      padding: 16px;
      background: #fff;
      border-radius: 12px;
      margin: 16px 0;
    }
    button {
      width: 100%;
      border: 0;
      border-radius: 12px;
      padding: 12px 16px;
      font-weight: 600;
      cursor: pointer;
      background: linear-gradient(135deg, #6366f1, #4f46e5);
      color: #fff;
    }
    button.secondary {
      background: transparent;
      border: 1px solid var(--border);
      color: var(--text);
      margin-top: 8px;
    }
    code, pre {
      background: rgba(0,0,0,0.35);
      border-radius: 8px;
      padding: 8px 10px;
      font-size: 0.85rem;
      word-break: break-all;
      display: block;
    }
    .status { color: var(--ok); font-size: 0.9rem; }
    .error { color: #f87171; font-size: 0.9rem; }
    .manual-instructions { margin-top: 12px; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="card">
      <h1>Connect your phone</h1>
      <p>Scan the QR code with the Awwal Android app, or paste the setup link in the app onboarding screen.</p>
      <div class="qr"><img id="qr" width="220" height="220" alt="Awwal setup QR code" /></div>
      <p id="status" class="status"></p>
      <pre id="link"></pre>
      <button type="button" id="copy">Copy setup link</button>
      <button type="button" class="secondary" id="regen">Generate new 15-minute code</button>
    </div>
    <div class="card">
      <h1>Manual setup</h1>
      <p>If you prefer typing credentials in the app:</p>
      <p><strong>Gateway URL</strong></p>
      <code>${safeGateway}</code>
      <p class="manual-instructions">In the app: <strong>Settings</strong> → enter URL and access key → <strong>Agents</strong> → <strong>Add Hermes</strong>.</p>
    </div>
  </div>
  <script nonce="${nonce}">
    const gatewayUrl = ${gatewayJson};
    const initialCode = "${safeCode}";
    const initialQrDataUrl = ${qrJson};
    let currentLink = "";

    async function createCode() {
      const key = prompt("Paste your GATEWAY_API_KEY to generate a one-time mobile setup code:");
      if (!key) return null;
      const res = await fetch("/api/setup/codes", {
        method: "POST",
        headers: { Authorization: "Bearer " + key.trim() }
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || ("HTTP " + res.status));
      }
      return res.json();
    }

    function setupHttpsLink(code) {
      return gatewayUrl + "/setup?code=" + encodeURIComponent(code);
    }

    function renderLink(payload) {
      currentLink = payload.httpsLink || setupHttpsLink(payload.code);
      document.getElementById("link").textContent = currentLink;
      document.getElementById("status").textContent = "Code expires in 15 minutes. Single use.";
      document.getElementById("qr").src = payload.qrDataUrl || "";
    }

    async function bootstrap() {
      const status = document.getElementById("status");
      try {
        if (initialCode) {
          currentLink = setupHttpsLink(initialCode);
          document.getElementById("link").textContent = currentLink;
          status.textContent = "Open this link on your phone to finish setup.";
          document.getElementById("qr").src = initialQrDataUrl;
          return;
        }
        status.textContent = "Tap generate to create a QR code (requires gateway access key).";
        document.getElementById("qr").src = initialQrDataUrl;
        document.getElementById("link").textContent = gatewayUrl;
      } catch (error) {
        status.className = "error";
        status.textContent = error.message;
      }
    }

    document.getElementById("regen").addEventListener("click", async () => {
      const status = document.getElementById("status");
      status.className = "status";
      try {
        const payload = await createCode();
        if (!payload) return;
        renderLink(payload);
      } catch (error) {
        status.className = "error";
        status.textContent = error.message;
      }
    });

    document.getElementById("copy").addEventListener("click", async () => {
      if (!currentLink) return;
      await navigator.clipboard.writeText(currentLink);
      document.getElementById("status").textContent = "Copied to clipboard.";
    });

    bootstrap();
  </script>
</body>
</html>`;
}

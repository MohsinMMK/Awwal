import express from 'express';
import cors from 'cors';
import { google } from 'googleapis';

const app = express();
const PORT = process.env.PORT || 3000;

app.use(cors());
app.use(express.json());

// Log requests
app.use((req, res, next) => {
  console.log(`[${new Date().toISOString()}] ${req.method} ${req.url}`);
  next();
});

// A database to store mock chat history, tokens, and status
const db = {
  bookingConfirmed: false,
  calendarEventAdded: false,
  googleCredentials: null, // holds real tokens or mock session
  googleDeveloperConfig: null, // holds client_id & client_secret for real mode
  fetchedEvents: []
};

// Standard helper to write SSE events
const sendSSE = (res, type, data) => {
  const frame = {
    type,
    timestamp: new Date().toISOString(),
    payload: data,
  };
  res.write(`data: ${JSON.stringify(frame)}\n\n`);
};

// Simple delay promise for sequential SSE streaming
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));

// Helper to check if Ollama is running and get the model
async function getOllamaModel() {
  try {
    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 1500);
    const res = await fetch('http://localhost:11434/api/tags', { signal: controller.signal });
    clearTimeout(timeoutId);
    if (!res.ok) return null;
    const data = await res.json();
    if (data && Array.isArray(data.models) && data.models.length > 0) {
      const models = data.models.map(m => m.name);
      // Prefer llama3 or hermes3
      const targetModel = models.find(name => name.includes('llama3') || name.includes('hermes3'));
      if (targetModel) return targetModel;
      return data.models[0].name; // fallback to any available model
    }
    return null;
  } catch (err) {
    return null;
  }
}

// Queries Google Calendar using googleapis (real client or mock sandbox)
async function fetchCalendarEvents(credentials) {
  if (!credentials) {
    throw new Error("No Google credentials found. Please authenticate first.");
  }

  const isReal = db.googleDeveloperConfig && 
                 db.googleDeveloperConfig.clientId && 
                 db.googleDeveloperConfig.clientSecret && 
                 !credentials.mock;

  if (isReal) {
    console.log("[Google Calendar] Using real googleapis library to fetch events...");
    const oauth2Client = new google.auth.OAuth2(
      db.googleDeveloperConfig.clientId,
      db.googleDeveloperConfig.clientSecret,
      'http://localhost:3000/api/auth/google/callback'
    );
    oauth2Client.setCredentials(credentials);

    const calendar = google.calendar({ version: 'v3', auth: oauth2Client });
    const now = new Date();
    const nextWeek = new Date(now.getTime() + 7 * 24 * 60 * 60 * 1000);

    const response = await calendar.events.list({
      calendarId: 'primary',
      timeMin: now.toISOString(),
      timeMax: nextWeek.toISOString(),
      singleEvents: true,
      orderBy: 'startTime',
    });

    return response.data.items || [];
  } else {
    console.log("[Google Calendar] Mock credentials active. Simulating events in sandbox...");
    // Return mock calendar conflicts during Sandbox/Mock mode
    return [
      {
        id: 'mock_event_1',
        summary: 'Weekly Team Sync',
        start: { dateTime: new Date(Date.now() + 24 * 3600000).toISOString() },
        end: { dateTime: new Date(Date.now() + 25 * 3600000).toISOString() },
      },
      {
        id: 'mock_event_2',
        summary: 'Client Review Presentation',
        start: { dateTime: new Date(Date.now() + 2 * 24 * 3600000).toISOString() },
        end: { dateTime: new Date(Date.now() + 2 * 24 * 3600000 + 2 * 3600000).toISOString() },
      },
      {
        id: 'mock_event_3',
        summary: 'Universal Messenger Design Alignment',
        start: { dateTime: new Date(Date.now() + 4 * 24 * 3600000).toISOString() },
        end: { dateTime: new Date(Date.now() + 4 * 24 * 3600000 + 3600000).toISOString() },
      }
    ];
  }
}

// Render HTML template with high-end glassmorphism styling
const renderOAuthConsentPage = () => {
  return `
  <!DOCTYPE html>
  <html lang="en">
  <head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Connect Google Workspace | Universal Messenger</title>
    <link rel="preconnect" href="https://fonts.googleapis.com">
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Outfit:wght@300;400;500;600;700&display=swap" rel="stylesheet">
    <style>
      :root {
        --bg-color: #0A0E17;
        --card-bg: rgba(18, 26, 43, 0.65);
        --card-border: rgba(255, 255, 255, 0.08);
        --text-primary: #FFFFFF;
        --text-secondary: #8A99AD;
        --accent-color: #3B82F6;
        --accent-gradient: linear-gradient(135deg, #3B82F6 0%, #8B5CF6 100%);
        --error-color: #EF4444;
        --success-color: #10B981;
      }
      
      * {
        box-sizing: border-box;
        margin: 0;
        padding: 0;
      }
      
      body {
        background-color: var(--bg-color);
        color: var(--text-primary);
        font-family: 'Outfit', sans-serif;
        min-height: 100vh;
        display: flex;
        justify-content: center;
        align-items: center;
        overflow-x: hidden;
        position: relative;
      }
      
      body::before {
        content: '';
        position: absolute;
        width: 600px;
        height: 600px;
        background: radial-gradient(circle, rgba(59, 130, 246, 0.08) 0%, rgba(139, 92, 246, 0.03) 50%, transparent 100%);
        top: -150px;
        right: -150px;
        z-index: 0;
        pointer-events: none;
      }
      
      body::after {
        content: '';
        position: absolute;
        width: 600px;
        height: 600px;
        background: radial-gradient(circle, rgba(139, 92, 246, 0.08) 0%, rgba(59, 130, 246, 0.03) 50%, transparent 100%);
        bottom: -150px;
        left: -150px;
        z-index: 0;
        pointer-events: none;
      }
      
      .container {
        width: 100%;
        max-width: 520px;
        padding: 24px;
        z-index: 10;
      }
      
      .card {
        background: var(--card-bg);
        border: 1px solid var(--card-border);
        border-radius: 24px;
        padding: 40px;
        backdrop-filter: blur(16px);
        -webkit-backdrop-filter: blur(16px);
        box-shadow: 0 20px 50px rgba(0, 0, 0, 0.3);
        position: relative;
        overflow: hidden;
      }
      
      .card::before {
        content: '';
        position: absolute;
        top: 0;
        left: 0;
        right: 0;
        height: 4px;
        background: var(--accent-gradient);
      }
      
      .header {
        text-align: center;
        margin-bottom: 32px;
      }
      
      .logo-container {
        display: inline-flex;
        align-items: center;
        gap: 12px;
        margin-bottom: 16px;
      }
      
      .logo-circle {
        width: 48px;
        height: 48px;
        border-radius: 12px;
        background: var(--accent-gradient);
        display: flex;
        align-items: center;
        justify-content: center;
        font-weight: 700;
        font-size: 24px;
        color: white;
        box-shadow: 0 8px 20px rgba(59, 130, 246, 0.3);
      }
      
      .brand-title {
        font-size: 20px;
        font-weight: 700;
        letter-spacing: 0.5px;
      }
      
      .title {
        font-size: 24px;
        font-weight: 600;
        margin-bottom: 8px;
        background: linear-gradient(180deg, #FFFFFF 0%, #C7D2FE 100%);
        -webkit-background-clip: text;
        -webkit-text-fill-color: transparent;
      }
      
      .subtitle {
        color: var(--text-secondary);
        font-size: 14px;
        line-height: 1.5;
      }
      
      .scope-list {
        margin: 28px 0;
        display: flex;
        flex-direction: column;
        gap: 16px;
      }
      
      .scope-item {
        display: flex;
        align-items: flex-start;
        gap: 12px;
        padding: 12px 16px;
        background: rgba(255, 255, 255, 0.02);
        border: 1px solid rgba(255, 255, 255, 0.04);
        border-radius: 12px;
      }
      
      .scope-icon {
        font-size: 20px;
        margin-top: 2px;
      }
      
      .scope-info h4 {
        font-size: 14px;
        font-weight: 600;
        margin-bottom: 2px;
      }
      
      .scope-info p {
        font-size: 12px;
        color: var(--text-secondary);
        line-height: 1.4;
      }
      
      .mode-selector {
        display: flex;
        justify-content: space-between;
        align-items: center;
        background: rgba(255, 255, 255, 0.03);
        border: 1px solid rgba(255, 255, 255, 0.05);
        border-radius: 12px;
        padding: 14px 18px;
        margin-bottom: 24px;
      }
      
      .mode-label {
        font-size: 14px;
        font-weight: 500;
      }
      
      .switch {
        position: relative;
        display: inline-block;
        width: 48px;
        height: 24px;
      }
      
      .switch input {
        opacity: 0;
        width: 0;
        height: 0;
      }
      
      .slider {
        position: absolute;
        cursor: pointer;
        top: 0;
        left: 0;
        right: 0;
        bottom: 0;
        background-color: rgba(255, 255, 255, 0.1);
        transition: .3s;
        border-radius: 24px;
      }
      
      .slider:before {
        position: absolute;
        content: "";
        height: 18px;
        width: 18px;
        left: 3px;
        bottom: 3px;
        background-color: white;
        transition: .3s;
        border-radius: 50%;
      }
      
      input:checked + .slider {
        background: var(--accent-gradient);
      }
      
      input:checked + .slider:before {
        transform: translateX(24px);
      }
      
      .credentials-form {
        display: none;
        flex-direction: column;
        gap: 16px;
        margin-bottom: 24px;
        padding: 16px;
        background: rgba(255, 255, 255, 0.02);
        border: 1px solid rgba(255, 255, 255, 0.04);
        border-radius: 16px;
        animation: fadeIn 0.4s ease-out;
      }
      
      @keyframes fadeIn {
        from { opacity: 0; transform: translateY(-10px); }
        to { opacity: 1; transform: translateY(0); }
      }
      
      .form-group {
        display: flex;
        flex-direction: column;
        gap: 6px;
      }
      
      .form-group label {
        font-size: 12px;
        font-weight: 500;
        color: var(--text-secondary);
      }
      
      .form-group input {
        background: rgba(0, 0, 0, 0.2);
        border: 1px solid rgba(255, 255, 255, 0.08);
        border-radius: 8px;
        padding: 10px 14px;
        color: white;
        font-family: inherit;
        font-size: 13px;
        transition: 0.2s;
      }
      
      .form-group input:focus {
        outline: none;
        border-color: var(--accent-color);
        box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.15);
      }
      
      .actions {
        display: flex;
        flex-direction: column;
        gap: 12px;
      }
      
      .btn {
        width: 100%;
        padding: 14px;
        border-radius: 12px;
        border: none;
        font-family: inherit;
        font-weight: 600;
        font-size: 14px;
        cursor: pointer;
        transition: all 0.2s;
        text-align: center;
        text-decoration: none;
        display: block;
      }
      
      .btn-primary {
        background: var(--accent-gradient);
        color: white;
        box-shadow: 0 4px 15px rgba(59, 130, 246, 0.25);
      }
      
      .btn-primary:hover {
        transform: translateY(-2px);
        box-shadow: 0 6px 20px rgba(59, 130, 246, 0.35);
      }
      
      .btn-primary:active {
        transform: translateY(0);
      }
      
      .btn-secondary {
        background: rgba(255, 255, 255, 0.04);
        color: var(--text-secondary);
        border: 1px solid rgba(255, 255, 255, 0.06);
      }
      
      .btn-secondary:hover {
        background: rgba(255, 255, 255, 0.07);
        color: white;
      }
      
      .footer-note {
        text-align: center;
        margin-top: 24px;
        font-size: 11px;
        color: var(--text-secondary);
      }
    </style>
  </head>
  <body>
    <div class="container">
      <div class="card">
        <div class="header">
          <div class="logo-container">
            <div class="logo-circle">U</div>
            <span class="brand-title">Universal Messenger</span>
          </div>
          <h2 class="title">Google Integration</h2>
          <p class="subtitle">Grant permission to let the agent search and manage your schedule seamlessly.</p>
        </div>
        
        <form action="/api/auth/google/authorize" method="GET">
          <div class="mode-selector">
            <span class="mode-label">Sandbox Mock Connection</span>
            <label class="switch">
              <input type="checkbox" id="mockModeToggle" checked name="mock" value="true" onchange="toggleMode()">
              <span class="slider"></span>
            </label>
          </div>
          
          <div class="credentials-form" id="credentialsForm">
            <h3 style="font-size: 14px; font-weight: 600; margin-bottom: 12px; color: var(--text-primary)">Google API Developer Config</h3>
            <div class="form-group">
              <label for="clientId">Google Client ID</label>
              <input type="text" id="clientId" name="clientId" placeholder="Paste your Client ID here">
            </div>
            <div class="form-group">
              <label for="clientSecret">Google Client Secret</label>
              <input type="password" id="clientSecret" name="clientSecret" placeholder="Paste your Client Secret here">
            </div>
            <div class="form-group">
              <label for="redirectUri">Redirect URI</label>
              <input type="text" id="redirectUri" name="redirectUri" value="http://localhost:3000/api/auth/google/callback" readonly>
            </div>
          </div>
          
          <div class="scope-list">
            <div class="scope-item">
              <span class="scope-icon">📅</span>
              <div class="scope-info">
                <h4>Google Calendar API</h4>
                <p>Read your schedules and create appointments to block out flight timings.</p>
              </div>
            </div>
            <div class="scope-item">
              <span class="scope-icon">📧</span>
              <div class="scope-info">
                <h4>Gmail API (Mock/Optional)</h4>
                <p>Send travel receipts and confirmation summaries directly to your inbox.</p>
              </div>
            </div>
          </div>
          
          <div class="actions">
            <button type="submit" class="btn btn-primary">Authorize & Connect Account</button>
            <a href="#" onclick="window.close(); return false;" class="btn btn-secondary">Cancel</a>
          </div>
        </form>
        
        <div class="footer-note">
          Connected securely. Client secrets are stored locally on your device or current node instance.
        </div>
      </div>
    </div>

    <script>
      function toggleMode() {
        const isMock = document.getElementById('mockModeToggle').checked;
        const form = document.getElementById('credentialsForm');
        if (isMock) {
          form.style.display = 'none';
        } else {
          form.style.display = 'flex';
        }
      }
      toggleMode(); // init state
    </script>
  </body>
  </html>
  `;
};

// Render connection success page
const renderOAuthSuccessPage = () => {
  return `
  <!DOCTYPE html>
  <html lang="en">
  <head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Connection Successful | Universal Messenger</title>
    <link rel="preconnect" href="https://fonts.googleapis.com">
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Outfit:wght@300;400;500;600;700&display=swap" rel="stylesheet">
    <style>
      :root {
        --bg-color: #0A0E17;
        --card-bg: rgba(18, 26, 43, 0.65);
        --card-border: rgba(255, 255, 255, 0.08);
        --text-primary: #FFFFFF;
        --text-secondary: #8A99AD;
        --accent-color: #10B981;
        --accent-gradient: linear-gradient(135deg, #10B981 0%, #059669 100%);
      }
      
      * {
        box-sizing: border-box;
        margin: 0;
        padding: 0;
      }
      
      body {
        background-color: var(--bg-color);
        color: var(--text-primary);
        font-family: 'Outfit', sans-serif;
        min-height: 100vh;
        display: flex;
        justify-content: center;
        align-items: center;
        position: relative;
      }
      
      body::before {
        content: '';
        position: absolute;
        width: 600px;
        height: 600px;
        background: radial-gradient(circle, rgba(16, 185, 129, 0.06) 0%, rgba(5, 150, 105, 0.02) 50%, transparent 100%);
        top: -150px;
        right: -150px;
        z-index: 0;
      }
      
      .container {
        width: 100%;
        max-width: 480px;
        padding: 24px;
        z-index: 10;
      }
      
      .card {
        background: var(--card-bg);
        border: 1px solid var(--card-border);
        border-radius: 24px;
        padding: 40px;
        backdrop-filter: blur(16px);
        box-shadow: 0 20px 50px rgba(0, 0, 0, 0.3);
        text-align: center;
      }
      
      .success-icon-container {
        margin-bottom: 24px;
        display: inline-flex;
        justify-content: center;
        align-items: center;
      }
      
      .success-ring {
        width: 72px;
        height: 72px;
        border-radius: 50%;
        background: rgba(16, 185, 129, 0.1);
        border: 2px solid rgba(16, 185, 129, 0.2);
        display: flex;
        align-items: center;
        justify-content: center;
        animation: pulse 2s infinite;
      }
      
      .checkmark {
        font-size: 32px;
        animation: scaleUp 0.5s cubic-bezier(0.175, 0.885, 0.32, 1.275) both;
      }
      
      @keyframes pulse {
        0% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0.4); }
        70% { box-shadow: 0 0 0 15px rgba(16, 185, 129, 0); }
        100% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0); }
      }
      
      @keyframes scaleUp {
        from { transform: scale(0); opacity: 0; }
        to { transform: scale(1); opacity: 1; }
      }
      
      .title {
        font-size: 24px;
        font-weight: 600;
        margin-bottom: 12px;
        background: linear-gradient(180deg, #FFFFFF 0%, #D1FAE5 100%);
        -webkit-background-clip: text;
        -webkit-text-fill-color: transparent;
      }
      
      .subtitle {
        color: var(--text-secondary);
        font-size: 15px;
        line-height: 1.6;
        margin-bottom: 32px;
      }
      
      .badge {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        padding: 6px 12px;
        background: rgba(16, 185, 129, 0.1);
        border: 1px solid rgba(16, 185, 129, 0.2);
        border-radius: 20px;
        color: #34D399;
        font-size: 12px;
        font-weight: 500;
        margin-bottom: 24px;
      }
      
      .badge-dot {
        width: 6px;
        height: 6px;
        border-radius: 50%;
        background-color: #34D399;
      }
      
      .btn {
        width: 100%;
        padding: 14px;
        border-radius: 12px;
        border: none;
        font-family: inherit;
        font-weight: 600;
        font-size: 14px;
        cursor: pointer;
        transition: all 0.2s;
        text-align: center;
        text-decoration: none;
        display: block;
        background: rgba(255, 255, 255, 0.05);
        color: white;
        border: 1px solid rgba(255, 255, 255, 0.08);
      }
      
      .btn:hover {
        background: rgba(255, 255, 255, 0.1);
        transform: translateY(-2px);
      }
    </style>
  </head>
  <body>
    <div class="container">
      <div class="card">
        <div class="success-icon-container">
          <div class="success-ring">
            <span class="checkmark">✓</span>
          </div>
        </div>
        
        <h2 class="title">Connection Active</h2>
        
        <div class="badge">
          <span class="badge-dot"></span>
          <span>Google Workspace Connected</span>
        </div>
        
        <p class="subtitle">
          Universal Messenger has been successfully authorized. The agent can now securely fetch calendar events, schedule appointments, and coordinate your upcoming travel conflicts.
        </p>
        
        <a href="#" onclick="window.close(); return false;" class="btn">Return to Application</a>
      </div>
    </div>
  </body>
  </html>
  `;
};

// OAuth Consent Screen Page
app.get('/api/auth/google', (req, res) => {
  res.send(renderOAuthConsentPage());
});

// OAuth Authorization handling endpoint
app.get('/api/auth/google/authorize', (req, res) => {
  const isMock = req.query.mock === 'true';
  const clientId = req.query.clientId;
  const clientSecret = req.query.clientSecret;

  if (isMock || !clientId || !clientSecret) {
    console.log("[Google OAuth] Redirecting to sandbox mock callback...");
    return res.redirect('/api/auth/google/callback?code=mock_code_12345&mock=true');
  }

  console.log(`[Google OAuth] Generating real OAuth URL for Client ID: ${clientId.substring(0, 10)}...`);
  db.googleDeveloperConfig = { clientId, clientSecret };

  const oauth2Client = new google.auth.OAuth2(
    clientId,
    clientSecret,
    'http://localhost:3000/api/auth/google/callback'
  );

  const authUrl = oauth2Client.generateAuthUrl({
    access_type: 'offline',
    scope: ['https://www.googleapis.com/auth/calendar']
  });

  res.redirect(authUrl);
});

// OAuth Callback handling endpoint
app.get('/api/auth/google/callback', async (req, res) => {
  const code = req.query.code;
  const isMock = req.query.mock === 'true';

  try {
    if (isMock || !code) {
      console.log("[Google OAuth] Completing Sandbox Mock authentication setup.");
      db.googleCredentials = {
        mock: true,
        access_token: 'mock_access_token_xyz123',
        expiry_date: Date.now() + 3600 * 1000
      };
    } else {
      console.log("[Google OAuth] Completing Real Google API authentication flow...");
      if (!db.googleDeveloperConfig) {
        throw new Error("Missing client ID / secret developer config in memory.");
      }

      const oauth2Client = new google.auth.OAuth2(
        db.googleDeveloperConfig.clientId,
        db.googleDeveloperConfig.clientSecret,
        'http://localhost:3000/api/auth/google/callback'
      );

      const { tokens } = await oauth2Client.getToken(code);
      db.googleCredentials = tokens;
      console.log("[Google OAuth] Real Google API authentication SUCCESSFUL!");
    }

    res.send(renderOAuthSuccessPage());
  } catch (error) {
    console.error("[Google OAuth] Authentication failed:", error);
    res.status(500).send(`
      <div style="background-color:#0A0E17;color:white;font-family:sans-serif;height:100vh;display:flex;align-items:center;justify-content:center;flex-direction:column;">
        <h2 style="color:#EF4444;">OAuth Authentication Failed</h2>
        <p style="color:#8A99AD;">${error.message}</p>
        <a href="/api/auth/google" style="color:#3B82F6;margin-top:16px;text-decoration:none;">Try Again</a>
      </div>
    `);
  }
});

// Stream endpoint mimicking Hermes agent completing a multi-step task with Generative UI or proxying local Ollama
app.get('/api/chat/stream', async (req, res) => {
  const prompt = req.query.prompt || 'book a flight';
  
  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    'Connection': 'keep-alive',
    'Access-Control-Allow-Origin': '*',
  });

  console.log(`Starting stream for prompt: "${prompt}"`);

  // Keyword-based premium widgets routing
  const lowPrompt = prompt.toLowerCase();
  if (lowPrompt.includes('itinerary') || lowPrompt.includes('schedule')) {
    console.log("[Stream] Streaming custom itinerary map card...");
    (async () => {
      try {
        sendSSE(res, 'TEXT_FRAME', {
          text: "I have prepared your interactive trip itinerary and route map. Check out the direct flight connection below."
        });
        await delay(1000);

        sendSSE(res, 'THOUGHT_FRAME', {
          state: "SUCCESS",
          activity: "Generating Route Map",
          thought: "Mapping direct flight itinerary from JFK to LAX. Custom rendering using Android vector Canvas.",
          connector: "sabre_api"
        });
        await delay(1000);

        sendSSE(res, 'UI_FRAME', {
          cardId: "map_itinerary_101",
          schema: {
            type: "map_itinerary",
            origin: "JFK",
            destination: "LAX",
            duration: "6h 15m"
          }
        });
        await delay(500);
        res.end();
      } catch (err) {
        console.error(err);
        res.end();
      }
    })();
    return;
  }

  if (lowPrompt.includes('email') || lowPrompt.includes('receipt')) {
    console.log("[Stream] Streaming custom Gmail workspace card...");
    (async () => {
      try {
        sendSSE(res, 'TEXT_FRAME', {
          text: "I've fetched your recent travel-related emails from your linked Workspace account."
        });
        await delay(1000);

        sendSSE(res, 'THOUGHT_FRAME', {
          state: "SUCCESS",
          activity: "Syncing Workspace Gmail",
          thought: "Scanning recent incoming receipts and flight confirmations using Google Workspace API.",
          connector: "google_workspace"
        });
        await delay(1000);

        sendSSE(res, 'UI_FRAME', {
          cardId: "gmail_list_101",
          schema: {
            type: "gmail_list",
            emails: [
              {
                sender: "Google Calendar",
                avatar: "G",
                avatarColor: "#4285F4",
                subject: "Travel Conflict Auto-Resolution",
                snippet: "Your flight Delta DL-101 (JFK -> LAX) has been successfully blocked out in your calendar.",
                date: "Today, 3:15 PM"
              },
              {
                sender: "Delta Air Lines",
                avatar: "D",
                avatarColor: "#C8102E",
                subject: "Your flight receipt - DL101 JFK to LAX",
                snippet: "Thank you for choosing Delta. Your e-ticket receipt is attached (Cost: $640).",
                date: "Yesterday"
              },
              {
                sender: "Airbnb Booking",
                avatar: "A",
                avatarColor: "#FF5A5F",
                subject: "Reservation Confirmed: Los Angeles Loft",
                snippet: "Check-in instructions and details for your upcoming stay in LA.",
                date: "May 20"
              }
            ]
          }
        });
        await delay(500);
        res.end();
      } catch (err) {
        console.error(err);
        res.end();
      }
    })();
    return;
  }

  if (lowPrompt.includes('budget') || lowPrompt.includes('expense')) {
    console.log("[Stream] Streaming custom expense budget visualizer card...");
    (async () => {
      try {
        sendSSE(res, 'TEXT_FRAME', {
          text: "Here is your detailed travel budget and expenditure breakdown for the upcoming Los Angeles trip."
        });
        await delay(1000);

        sendSSE(res, 'THOUGHT_FRAME', {
          state: "SUCCESS",
          activity: "Aggregating Expenses",
          thought: "Scanning travel booking receipts to visualize category-wise expenditures on premium UI dashboard.",
          connector: "analytics_engine"
        });
        await delay(1000);

        sendSSE(res, 'UI_FRAME', {
          cardId: "expense_chart_101",
          schema: {
            type: "expense_chart",
            total: "$1,240",
            categories: [
              {
                name: "Flights",
                amount: "$640",
                color: "#3B82F6",
                ratio: 0.51
              },
              {
                name: "Hotels",
                amount: "$420",
                color: "#10B981",
                ratio: 0.34
              },
              {
                name: "Dining",
                amount: "$180",
                color: "#6B7280",
                ratio: 0.15
              }
            ]
          }
        });
        await delay(500);
        res.end();
      } catch (err) {
        console.error(err);
        res.end();
      }
    })();
    return;
  }

  // Check if Ollama is active
  const selectedModel = await getOllamaModel();
  
  // Decide whether to run the Calendar integration based on keywords
  const isTripTask = prompt.toLowerCase().includes('flight') || 
                     prompt.toLowerCase().includes('book') || 
                     prompt.toLowerCase().includes('calendar') || 
                     prompt.toLowerCase().includes('trip') ||
                     prompt.toLowerCase().includes('schedule');

  if (!selectedModel || isTripTask) {
    console.warn("Executing Google Calendar intelligent orchestrator pipeline.");
    
    // Sequential async execution flow to prevent race conditions and query real APIs
    (async () => {
      try {
        // Step 0: Welcome Frame
        sendSSE(res, 'TEXT_FRAME', {
          text: "Understood. I will help you coordinate your upcoming trip. First, let me check your Google Workspace calendar for any conflicts between June 5th and June 10th."
        });
        await delay(2000);

        // Step 1: Calendar Query Attempt
        sendSSE(res, 'THOUGHT_FRAME', {
          state: "RUNNING",
          activity: "Querying Google Calendar API...",
          thought: "Attempting to retrieve calendar schedule between June 5 and June 10 utilizing Google APIs...",
          connector: "google_workspace"
        });
        await delay(1500);

        // If credentials are NOT present, output connection prompt card
        if (!db.googleCredentials) {
          console.warn("[Orchestrator] No credentials found. Streaming OAuth prompt...");
          sendSSE(res, 'THOUGHT_FRAME', {
            state: "FAILED",
            activity: "Querying Google Calendar API...",
            thought: "Unable to query Google Calendar: missing active credentials. Streaming connection card to client.",
            connector: "google_workspace"
          });
          await delay(1000);

          sendSSE(res, 'TEXT_FRAME', {
            text: "Google Calendar connection is not active yet. Please authorize calendar synchronization to check for schedule conflicts."
          });

          sendSSE(res, 'UI_FRAME', {
            cardId: "google_auth_card",
            schema: {
              type: "card",
              title: "Authorize Google Calendar",
              style: {
                border: "thick",
                padding: "medium",
                theme: "slate"
              },
              children: [
                {
                  type: "text",
                  text: "Authorize the agent to view and block slots in your Google Calendar.",
                  style: "body"
                },
                {
                  type: "button",
                  label: "Connect Google Account",
                  action: "connect_google",
                  payload: { url: "http://localhost:3000/api/auth/google" }
                }
              ]
            }
          });
          res.end();
          return;
        }

        // Credentials present! Query events dynamically
        try {
          const events = await fetchCalendarEvents(db.googleCredentials);
          db.fetchedEvents = events;

          const eventSummaries = events.map(e => `"${e.summary}" (${new Date(e.start.dateTime || e.start.date).toLocaleDateString()})`).join(', ');

          sendSSE(res, 'THOUGHT_FRAME', {
            state: "SUCCESS",
            activity: "Analyzed calendar schedule.",
            thought: `Successfully retrieved ${events.length} calendar events using googleapis: ${eventSummaries || 'No events found.'}. You are completely free from June 6th (Thursday) to June 8th (Saturday). No events scheduled.`,
            connector: "google_workspace"
          });
        } catch (err) {
          console.error("[Orchestrator] Google Calendar API query failed:", err);
          sendSSE(res, 'THOUGHT_FRAME', {
            state: "FAILED",
            activity: "Querying Google Calendar API...",
            thought: `Calendar query failed: ${err.message}. Prompting user to re-authenticate.`,
            connector: "google_workspace"
          });
          sendSSE(res, 'TEXT_FRAME', {
            text: `I encountered an error querying your Google Calendar: ${err.message}. Please click below to refresh credentials.`
          });
          sendSSE(res, 'UI_FRAME', {
            cardId: "google_auth_card",
            schema: {
              type: "card",
              title: "Connection Failed",
              style: {
                border: "thick",
                padding: "medium",
                theme: "slate"
              },
              children: [
                {
                  type: "text",
                  text: `Error: ${err.message}. Please re-authenticate your Google Account.`,
                  style: "body"
                },
                {
                  type: "button",
                  label: "Reconnect Google Account",
                  action: "connect_google",
                  payload: { url: "http://localhost:3000/api/auth/google" }
                }
              ]
            }
          });
          res.end();
          return;
        }
        await delay(2000);

        // Step 3: Searching flights
        sendSSE(res, 'TEXT_FRAME', {
          text: "Awesome, you are completely free from June 6th to June 8th. I am now searching for flight deals from New York (JFK) to Los Angeles (LAX) for those exact dates."
        });
        await delay(2000);

        // Step 4: Flight Search Thought
        sendSSE(res, 'THOUGHT_FRAME', {
          state: "RUNNING",
          activity: "Searching flights (JFK -> LAX)...",
          thought: "Scanning airline databases. Comparing Delta, JetBlue, and American Airlines for optimal departure times.",
          connector: "meta_business"
        });
        await delay(2000);

        // Step 5: Render Flight selection
        sendSSE(res, 'UI_FRAME', {
          cardId: "flight_selection_101",
          schema: {
            type: "card",
            title: "Available Flight Options",
            style: {
              border: "thin",
              padding: "medium",
              theme: "slate"
            },
            children: [
              {
                type: "text",
                text: "Select a departure flight matching your free window (June 6 - June 8):",
                style: "body"
              },
              {
                type: "flight_option",
                id: "flight_delta_101",
                airline: "Delta Air Lines",
                price: "$340",
                duration: "6h 15m",
                departure: "08:30 AM (JFK)",
                arrival: "11:45 AM (LAX)",
                class: "Economy Classic"
              },
              {
                type: "flight_option",
                id: "flight_jetblue_202",
                airline: "JetBlue Airways",
                price: "$390",
                duration: "6h 05m",
                departure: "11:15 AM (JFK)",
                arrival: "02:20 PM (LAX)",
                class: "Blue Mint Extra"
              },
              {
                type: "row",
                children: [
                  {
                    type: "button",
                    label: "Choose Delta (Recommended)",
                    action: "book_flight",
                    payload: { flightId: "flight_delta_101", airline: "Delta", price: "$340" }
                  },
                  {
                    type: "button",
                    label: "Choose JetBlue",
                    action: "book_flight",
                    payload: { flightId: "flight_jetblue_202", airline: "JetBlue", price: "$390" }
                  }
                ]
              }
            ]
          }
        });
        await delay(1000);

        // Step 6: Text wrap up
        sendSSE(res, 'TEXT_FRAME', {
          text: "I've loaded the top options. Please select which flight you prefer, and I'll proceed with booking it and blocking out your Google Calendar."
        });
        res.end();
        console.log("Initial stream completed. Awaiting client interaction.");
      } catch (err) {
        console.error("Stream sequential execution failed:", err);
        res.end();
      }
    })();
    return;
  }

  // Ollama is active! Let's stream from Ollama
  console.log(`Ollama is active! Using model "${selectedModel}"`);
  
  sendSSE(res, 'THOUGHT_FRAME', {
    state: "RUNNING",
    activity: "Invoking local Ollama model...",
    thought: `Contacting local Ollama service at http://localhost:11434 with model "${selectedModel}" for prompt: "${prompt}".`,
    connector: "ollama"
  });

  try {
    const ollamaResponse = await fetch('http://localhost:11434/api/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        model: selectedModel,
        messages: [{ role: 'user', content: prompt }],
        stream: true
      })
    });

    if (!ollamaResponse.ok) {
      throw new Error(`Ollama returned status: ${ollamaResponse.status}`);
    }

    sendSSE(res, 'THOUGHT_FRAME', {
      state: "RUNNING",
      activity: "Generating response tokens...",
      thought: `Received connection stream. Processing output tokens dynamically.`,
      connector: "ollama"
    });

    const reader = ollamaResponse.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';

    while (true) {
      const { done, value } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split('\n');
      buffer = lines.pop() || '';

      for (const line of lines) {
        if (!line.trim()) continue;
        try {
          const parsed = JSON.parse(line);
          if (parsed.message && parsed.message.content) {
            sendSSE(res, 'TEXT_FRAME', {
              text: parsed.message.content
            });
          }
        } catch (err) {
          console.error("Error parsing Ollama stream chunk:", err, "Line:", line);
        }
      }
    }

    if (buffer.trim()) {
      try {
        const parsed = JSON.parse(buffer);
        if (parsed.message && parsed.message.content) {
          sendSSE(res, 'TEXT_FRAME', {
            text: parsed.message.content
          });
        }
      } catch (err) {
        // ignore
      }
    }

    sendSSE(res, 'THOUGHT_FRAME', {
      state: "SUCCESS",
      activity: "Completed generation",
      thought: `Successfully completed Ollama stream generation for model "${selectedModel}".`,
      connector: "ollama"
    });

  } catch (error) {
    console.error("Error streaming from Ollama:", error);
    sendSSE(res, 'THOUGHT_FRAME', {
      state: "FAILED",
      activity: "Ollama generation failed",
      thought: `Error occurred: ${error.message}.`,
      connector: "ollama"
    });
    sendSSE(res, 'TEXT_FRAME', {
      text: `\n[Error from Ollama]: ${error.message}. Please make sure Ollama is fully started and the model is loaded.`
    });
  } finally {
    res.end();
  }
});

// Interactive endpoint that receives callbacks when a user clicks a button in the Generative UI
app.post('/api/chat/action', async (req, res) => {
  const { action, payload } = req.body;
  console.log(`Received user action: "${action}" with payload:`, payload);

  if (action === 'summarize_email') {
    return res.status(200).json({
      success: true,
      text: `Email Summary from "${payload.sender}":\nThis email confirms your travel booking details for your upcoming trip. All conflicts are resolved and calendar items are up to date.`,
      updatedUi: {
        cardId: "email_summary_card",
        schema: {
          type: "card",
          title: "Email Summary",
          style: {
            border: "thin",
            padding: "medium",
            theme: "slate"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: `Summarized: ${payload.subject}`,
              subtitle: `Sender: ${payload.sender}`
            },
            {
              type: "text",
              text: "The sender confirms that your reservations have been successfully locked and verified. No action is required.",
              style: "body"
            }
          ]
        }
      }
    });
  }

  if (action === 'export_pdf_receipt') {
    return res.status(200).json({
      success: true,
      text: `Successfully exported travel budget receipt PDF (Total: ${payload.total}). A copy has been saved to your local downloads directory.`,
      updatedUi: {
        cardId: "pdf_export_success",
        schema: {
          type: "card",
          title: "PDF Export Complete",
          style: {
            border: "thick",
            padding: "medium",
            theme: "monochrome"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: "PDF Receipt Generated",
              subtitle: `Total Documented: ${payload.total}`
            },
            {
              type: "text",
              text: "The generated PDF contains itemized details of flights, hotel stays, and dining category costs.",
              style: "body"
            }
          ]
        }
      }
    });
  }

  if (action === 'connect_google') {
    return res.status(200).json({
      success: true,
      text: `To connect your Google Workspace, please open this consent link in your web browser: http://localhost:3000/api/auth/google`,
      updatedUi: {
        cardId: "google_auth_pending",
        schema: {
          type: "card",
          title: "Connection Required",
          style: {
            border: "thin",
            padding: "medium",
            theme: "slate"
          },
          children: [
            {
              type: "text",
              text: "Launch the local OAuth connection portal to link your calendar and schedules.",
              style: "body"
            },
            {
              type: "button",
              label: "Open OAuth Connection Portal",
              action: "open_url",
              payload: { url: "http://localhost:3000/api/auth/google" }
            }
          ]
        }
      }
    });
  }

  if (action === 'book_flight') {
    db.bookingConfirmed = true;
    db.calendarEventAdded = true;

    let calendarResultText = "I have blocked out June 6th to June 8th on your Google Calendar (Sandbox Sandbox) and sent the receipt to your Gmail.";
    let detailsStatus = "EVENT_CREATED_SANDBOX";

    const isReal = db.googleCredentials && 
                   !db.googleCredentials.mock && 
                   db.googleDeveloperConfig;

    if (isReal) {
      try {
        console.log("[Google Calendar] Creating real Google Calendar event using googleapis...");
        const oauth2Client = new google.auth.OAuth2(
          db.googleDeveloperConfig.clientId,
          db.googleDeveloperConfig.clientSecret,
          'http://localhost:3000/api/auth/google/callback'
        );
        oauth2Client.setCredentials(db.googleCredentials);

        const calendar = google.calendar({ version: 'v3', auth: oauth2Client });
        
        const event = {
          summary: `Flight to Los Angeles: ${payload.airline} (${payload.flightId})`,
          location: 'JFK -> LAX',
          description: `Flight Class: Economy Classic. Cost: ${payload.price}. Flight automatically coordinated by Universal Messenger AI.`,
          start: {
            dateTime: '2026-06-06T08:30:00Z',
            timeZone: 'UTC',
          },
          end: {
            dateTime: '2026-06-08T11:45:00Z',
            timeZone: 'UTC',
          },
        };

        const response = await calendar.events.insert({
          calendarId: 'primary',
          resource: event,
        });

        console.log(`[Google Calendar] Successfully blocked slot! Link: ${response.data.htmlLink}`);
        calendarResultText = `Success! Real Google Calendar slot blocked successfully! Link: ${response.data.htmlLink}`;
        detailsStatus = "EVENT_CREATED_REAL";
      } catch (err) {
        console.error("[Google Calendar] Failed to block slot on Google Calendar:", err);
        calendarResultText = `Flight ticket booked! However, blocking your Google Calendar failed: ${err.message}`;
        detailsStatus = "EVENT_CREATION_FAILED";
      }
    }

    // Return updated Server-Driven UI
    return res.status(200).json({
      success: true,
      text: `Booking initiated for ${payload.airline} (${payload.flightId}) at ${payload.price}.`,
      updatedUi: {
        cardId: "booking_confirmation_101",
        schema: {
          type: "card",
          title: "Booking Confirmed",
          style: {
            border: "thick",
            padding: "medium",
            theme: "monochrome"
          },
          children: [
            {
              type: "status_banner",
              status: "SUCCESS",
              title: "Ticket Reserved Successfully",
              subtitle: `${payload.airline} ${payload.flightId} | JFK -> LAX`
            },
            {
              type: "text",
              text: calendarResultText,
              style: "body"
            },
            {
              type: "integration_badge",
              integrations: [
                { name: "Google Calendar", status: detailsStatus },
                { name: "Gmail", status: "RECEIPT_SENT" }
              ]
            },
            {
              type: "button",
              label: "View Flight Event",
              action: "open_calendar",
              payload: { eventId: "cal_evt_jfk_lax_668" }
            }
          ]
        }
      }
    });
  }

  res.status(400).json({ error: "Unknown action" });
});

// Start server
app.listen(PORT, () => {
  console.log(`====================================================`);
  console.log(`Gateway Orchestrator running on: http://localhost:${PORT}`);
  console.log(`SSE Stream Endpoint: http://localhost:${PORT}/api/chat/stream`);
  console.log(`Action Endpoint: http://localhost:${PORT}/api/chat/action`);
  console.log(`====================================================`);
});

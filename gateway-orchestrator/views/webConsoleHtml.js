// Web console HTML — extracted from server.js.
// Pure string template; no server state.
export function renderWebConsole() {
  return `<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Universal AI Agent Messenger - Web Console</title>
    <link href="https://fonts.googleapis.com/css2?family=Outfit:wght@300;400;600;800&family=Inter:wght@300;400;600;700&display=swap" rel="stylesheet">
    <style>
        :root {
            --bg-obsidian: #0B0C0E;
            --bg-charcoal: #13151A;
            --accent-blue: #A5C3F4;
            --border-slate: #1E222B;
            --text-white: #F3F4F6;
            --text-grey: #9CA3AF;
            --tag-img: #2E333D;
            --tag-pdf: #3B2E2E;
            --tag-xlsx: #2D3C34;
        }
        * {
            box-sizing: border-box;
            margin: 0;
            padding: 0;
        }
        body {
            font-family: 'Inter', sans-serif;
            background-color: var(--bg-obsidian);
            color: var(--text-white);
            height: 100vh;
            display: flex;
            flex-direction: column;
            overflow: hidden;
        }
        header {
            font-family: 'Outfit', sans-serif;
            display: flex;
            justify-content: space-between;
            align-items: center;
            padding: 16px 24px;
            background-color: var(--bg-obsidian);
            border-bottom: 1px solid var(--border-slate);
        }
        .header-title {
            font-size: 14px;
            font-weight: 800;
            letter-spacing: 2px;
            color: var(--text-white);
        }
        .agent-pill {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 8px 16px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 20px;
            cursor: pointer;
            font-size: 11px;
            font-weight: 600;
            letter-spacing: 1px;
            color: var(--text-white);
            transition: border-color 0.2s;
        }
        .agent-pill:hover {
            border-color: var(--accent-blue);
        }
        .agent-indicator {
            width: 6px;
            height: 6px;
            background-color: var(--accent-blue);
            border-radius: 50%;
        }
        .chat-container {
            flex: 1;
            display: flex;
            flex-direction: column;
            overflow-y: auto;
            padding: 24px;
            gap: 20px;
            max-width: 800px;
            width: 100%;
            margin: 0 auto;
            scroll-behavior: smooth;
        }
        /* Message Bubbles */
        .bubble-wrapper {
            display: flex;
            width: 100%;
            animation: slideUp 0.4s cubic-bezier(0.16, 1, 0.3, 1) forwards;
        }
        .bubble-wrapper.user {
            justify-content: flex-end;
        }
        .bubble-wrapper.agent {
            justify-content: flex-start;
        }
        .bubble {
            max-width: 85%;
            padding: 14px 18px;
            border-radius: 16px;
            font-size: 14px;
            line-height: 1.5;
            border: 1px solid var(--border-slate);
        }
        .bubble-wrapper.user .bubble {
            background-color: var(--bg-charcoal);
            border-bottom-right-radius: 2px;
        }
        .bubble-wrapper.agent .bubble {
            background-color: var(--bg-obsidian);
            border-bottom-left-radius: 2px;
        }
        /* SDUI Cards */
        .sdui-card {
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 16px;
            padding: 20px;
            max-width: 85%;
            width: 100%;
            animation: slideUp 0.4s cubic-bezier(0.16, 1, 0.3, 1) forwards;
            display: flex;
            flex-direction: column;
            gap: 16px;
        }
        .sdui-title {
            font-family: 'Outfit', sans-serif;
            font-size: 16px;
            font-weight: 600;
            color: var(--text-white);
        }
        .sdui-body {
            font-size: 13px;
            color: var(--text-grey);
            line-height: 1.4;
        }
        .map-itinerary-card {
            gap: 18px;
        }
        .route-visual {
            display: grid;
            grid-template-columns: minmax(0, 1fr) 80px minmax(0, 1fr);
            align-items: center;
            gap: 12px;
            padding: 4px 0;
        }
        .route-stop {
            display: flex;
            flex-direction: column;
            gap: 4px;
            padding: 14px;
            border-radius: 14px;
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
        }
        .route-stop-end {
            align-items: flex-end;
            text-align: right;
        }
        .route-label {
            font-size: 10px;
            letter-spacing: 1px;
            text-transform: uppercase;
            color: var(--text-grey);
        }
        .route-code {
            font-family: 'Outfit', sans-serif;
            font-size: 22px;
            font-weight: 700;
            color: var(--text-white);
        }
        .route-line {
            position: relative;
            height: 2px;
            background: linear-gradient(90deg, rgba(165, 195, 244, 0.2), rgba(165, 195, 244, 0.85), rgba(165, 195, 244, 0.2));
            border-radius: 999px;
        }
        .route-line::before,
        .route-line::after {
            content: '';
            position: absolute;
            top: 50%;
            transform: translateY(-50%);
            width: 10px;
            height: 10px;
            border-radius: 50%;
            background-color: var(--accent-blue);
            box-shadow: 0 0 10px rgba(165, 195, 244, 0.55);
        }
        .route-line::before {
            left: -2px;
        }
        .route-line::after {
            right: -2px;
        }
        .route-duration {
            position: absolute;
            left: 50%;
            top: -26px;
            transform: translateX(-50%);
            padding: 4px 8px;
            border-radius: 999px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            color: var(--accent-blue);
            font-size: 10px;
            font-weight: 700;
            white-space: nowrap;
        }
        .gmail-list-card {
            gap: 14px;
        }
        .gmail-list {
            display: flex;
            flex-direction: column;
            gap: 10px;
        }
        .gmail-item {
            display: grid;
            grid-template-columns: 40px minmax(0, 1fr);
            gap: 12px;
            padding: 12px;
            border-radius: 14px;
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
        }
        .gmail-avatar {
            width: 40px;
            height: 40px;
            border-radius: 12px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-family: 'Outfit', sans-serif;
            font-weight: 700;
            color: var(--bg-obsidian);
            background: linear-gradient(135deg, #A5C3F4 0%, #D6B8FF 100%);
        }
        .gmail-meta {
            display: flex;
            justify-content: space-between;
            gap: 12px;
            align-items: baseline;
            margin-bottom: 4px;
        }
        .gmail-sender {
            font-weight: 600;
            color: var(--text-white);
            font-size: 13px;
        }
        .gmail-date {
            font-size: 10px;
            color: var(--text-grey);
            flex-shrink: 0;
        }
        .gmail-subject {
            font-size: 13px;
            font-weight: 600;
            color: var(--accent-blue);
            margin-bottom: 4px;
        }
        .gmail-snippet {
            font-size: 12px;
            line-height: 1.45;
            color: var(--text-grey);
        }
        .sdui-flight-option {
            background-color: var(--bg-obsidian);
            border: 1px solid var(--border-slate);
            border-radius: 12px;
            padding: 12px 16px;
            display: flex;
            justify-content: space-between;
            align-items: center;
        }
        .flight-airline {
            font-weight: 600;
            font-size: 13px;
        }
        .flight-details {
            font-size: 11px;
            color: var(--text-grey);
            margin-top: 4px;
        }
        .flight-price {
            font-family: 'Outfit', sans-serif;
            font-weight: 800;
            font-size: 16px;
            color: var(--accent-blue);
        }
        .sdui-btn-row {
            display: flex;
            gap: 12px;
            margin-top: 4px;
        }
        .sdui-btn {
            flex: 1;
            padding: 10px 16px;
            border-radius: 20px;
            border: none;
            font-size: 12px;
            font-weight: 600;
            cursor: pointer;
            transition: opacity 0.2s;
            text-align: center;
            text-decoration: none;
        }
        .sdui-btn.primary {
            background-color: var(--accent-blue);
            color: var(--bg-obsidian);
        }
        .sdui-btn.secondary {
            background-color: var(--bg-obsidian);
            color: var(--text-white);
            border: 1px solid var(--border-slate);
        }
        .sdui-btn:hover {
            opacity: 0.9;
        }
        /* Cognitive Pipeline Thoughts */
        .pipeline-container {
            width: 100%;
            border-left: 2px solid var(--border-slate);
            padding-left: 16px;
            margin: 8px 0;
            display: flex;
            flex-direction: column;
            gap: 12px;
        }
        .pipeline-header {
            font-size: 10px;
            font-weight: 700;
            letter-spacing: 1px;
            color: var(--text-grey);
            margin-bottom: 4px;
        }
        .thought-item {
            display: flex;
            align-items: flex-start;
            gap: 12px;
            animation: fadeIn 0.3s ease forwards;
        }
        .thought-dot {
            width: 8px;
            height: 8px;
            border-radius: 50%;
            margin-top: 4px;
            flex-shrink: 0;
        }
        .thought-dot.running {
            background-color: var(--accent-blue);
            box-shadow: 0 0 8px var(--accent-blue);
            animation: pulse 1.5s infinite;
        }
        .thought-dot.success {
            background-color: #10B981;
            box-shadow: 0 0 8px #10B981;
        }
        .thought-dot.failed {
            background-color: #EF4444;
            box-shadow: 0 0 8px #EF4444;
        }
        .thought-content {
            font-size: 12px;
            line-height: 1.4;
        }
        .thought-activity {
            font-weight: 600;
            color: var(--text-white);
        }
        .thought-body {
            color: var(--text-grey);
            margin-top: 2px;
        }
        .thought-connector {
            display: inline-block;
            font-size: 8px;
            font-weight: 700;
            padding: 1px 4px;
            border-radius: 4px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            color: var(--accent-blue);
            margin-top: 4px;
        }
        /* Bottom Input Bar */
        .bottom-bar {
            background-color: var(--bg-obsidian);
            border-top: 1px solid var(--border-slate);
            padding: 16px 24px;
            display: flex;
            flex-direction: column;
            gap: 12px;
            max-width: 800px;
            width: 100%;
            margin: 0 auto;
        }
        /* Attachment list */
        .attachments-strip {
            display: flex;
            gap: 8px;
            overflow-x: auto;
            padding-bottom: 4px;
            transition: all 0.3s ease;
        }
        .attachment-tag {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 6px 12px;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 12px;
            font-size: 11px;
            flex-shrink: 0;
            animation: scaleIn 0.2s cubic-bezier(0.16, 1, 0.3, 1) forwards;
        }
        .tag-badge {
            font-size: 8px;
            font-weight: 700;
            padding: 2px 4px;
            border-radius: 4px;
            color: var(--text-white);
        }
        .tag-badge.img { background-color: var(--tag-img); }
        .tag-badge.pdf { background-color: var(--tag-pdf); }
        .tag-badge.xlsx { background-color: var(--tag-xlsx); }
        .tag-close {
            cursor: pointer;
            color: var(--text-grey);
            font-weight: 700;
            font-size: 10px;
            padding: 2px;
        }
        .tag-close:hover {
            color: var(--text-white);
        }
        .input-row {
            display: flex;
            align-items: center;
            gap: 12px;
        }
        .action-btn {
            width: 40px;
            height: 40px;
            border-radius: 50%;
            border: 1px solid var(--border-slate);
            background-color: var(--bg-charcoal);
            color: var(--accent-blue);
            font-size: 18px;
            font-weight: 600;
            cursor: pointer;
            display: flex;
            justify-content: center;
            align-items: center;
            transition: border-color 0.2s;
        }
        .action-btn:hover {
            border-color: var(--accent-blue);
        }
        .input-box {
            flex: 1;
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 24px;
            padding: 12px 18px;
            color: var(--text-white);
            font-family: inherit;
            font-size: 14px;
            outline: none;
            transition: border-color 0.2s;
        }
        .input-box:focus {
            border-color: var(--accent-blue);
        }
        .send-btn {
            width: 40px;
            height: 40px;
            border-radius: 50%;
            border: none;
            background-color: var(--accent-blue);
            color: var(--bg-obsidian);
            cursor: pointer;
            display: flex;
            justify-content: center;
            align-items: center;
            transition: opacity 0.2s;
        }
        .send-btn:hover {
            opacity: 0.9;
        }
        .send-icon {
            border: solid var(--bg-obsidian);
            border-width: 0 2px 2px 0;
            display: inline-block;
            padding: 3px;
            transform: rotate(-45deg) translate(-2px, -2px);
        }
        /* Custom UI Card Renderers */
        .expense-chart-card {
            background-color: var(--bg-charcoal);
            border: 1px solid var(--border-slate);
            border-radius: 16px;
            padding: 20px;
            width: 100%;
            max-width: 85%;
        }
        .expense-bar-container {
            display: flex;
            height: 24px;
            border-radius: 12px;
            overflow: hidden;
            background-color: var(--bg-obsidian);
            margin: 16px 0;
        }
        .expense-bar-segment {
            height: 100%;
            transition: width 0.5s ease;
        }
        .expense-legends {
            display: flex;
            flex-direction: column;
            gap: 8px;
        }
        .legend-item {
            display: flex;
            justify-content: space-between;
            align-items: center;
            font-size: 12px;
        }
        .legend-label {
            display: flex;
            align-items: center;
            gap: 8px;
            color: var(--text-grey);
        }
        .legend-color {
            width: 10px;
            height: 10px;
            border-radius: 50%;
        }
        .legend-value {
            font-weight: 600;
        }
        /* Keyframes */
        @keyframes slideUp {
            from { opacity: 0; transform: translateY(20px); }
            to { opacity: 1; transform: translateY(0); }
        }
        @keyframes scaleIn {
            from { opacity: 0; transform: scale(0.9); }
            to { opacity: 1; transform: scale(1); }
        }
        @keyframes fadeIn {
            from { opacity: 0; }
            to { opacity: 1; }
        }
        @keyframes pulse {
            0% { transform: scale(1); opacity: 0.8; }
            50% { transform: scale(1.1); opacity: 1; }
            100% { transform: scale(1); opacity: 0.8; }
        }
    </style>
</head>
<body>
    <header>
        <div class="header-title">UNIVERSAL MESSENGER WEB CONSOLE</div>
        <div class="agent-pill">
            <div class="agent-indicator"></div>
            <span id="activeAgentLabel">HERMES</span>
        </div>
    </header>

    <div class="chat-container" id="chatContainer">
        <!-- Initial Greetings -->
        <div class="bubble-wrapper agent">
            <div class="bubble">
                Welcome to the Awwal Web Console. I am <strong>Hermes</strong>, your travel and Workspace coordinator. Feel free to type a prompt (like "find me a flight") or attach files to test the MVI ingestion flow!
            </div>
        </div>
    </div>

    <div class="bottom-bar">
        <div class="attachments-strip" id="attachmentsStrip" style="display: none;"></div>
        <div class="input-row">
            <button class="action-btn" id="attachBtn" title="Attach file">+</button>
            <input type="text" class="input-box" id="messageInput" placeholder="Message Agent..." autocomplete="off">
            <button class="send-btn" id="sendBtn" title="Send message">
                <span class="send-icon"></span>
            </button>
        </div>
    </div>

    <script>
        const chatContainer = document.getElementById('chatContainer');
        const messageInput = document.getElementById('messageInput');
        const sendBtn = document.getElementById('sendBtn');
        const attachBtn = document.getElementById('attachBtn');
        const attachmentsStrip = document.getElementById('attachmentsStrip');
        
        const attachedFiles = [];
        const mockFiles = ["receipt_snapshot.jpg", "itinerary_lax.pdf", "expense_breakdown.xlsx"];
        let cycleCount = 0;

        // Attachment click
        attachBtn.addEventListener('click', () => {
            if (attachedFiles.length >= 5) return;
            const file = mockFiles[cycleCount % mockFiles.length];
            attachedFiles.push(file);
            cycleCount++;
            renderAttachments();
        });

        function renderAttachments() {
            if (attachedFiles.length === 0) {
                attachmentsStrip.style.display = 'none';
                return;
            }
            attachmentsStrip.style.display = 'flex';
            attachmentsStrip.innerHTML = '';
            attachedFiles.forEach((file, index) => {
                const badgeClass = file.endsWith('.jpg') ? 'img' : (file.endsWith('.pdf') ? 'pdf' : 'xlsx');
                const badgeLabel = badgeClass.toUpperCase();
                
                const tag = document.createElement('div');
                tag.className = 'attachment-tag';
                tag.innerHTML = \\\`
                    <span class="tag-badge \\\${badgeClass}">\\\${badgeLabel}</span>
                    <span>\\\${file}</span>
                    <span class="tag-close" onclick="removeAttachment(\\\${index})">✕</span>
                \\\`;
                attachmentsStrip.appendChild(tag);
            });
        }

        window.removeAttachment = function(index) {
            attachedFiles.splice(index, 1);
            renderAttachments();
        };

        // Send Click
        sendBtn.addEventListener('click', sendMessage);
        messageInput.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') sendMessage();
        });

        function sendMessage() {
            const prompt = messageInput.value.trim();
            if (!prompt && attachedFiles.length === 0) return;
            
            let fullText = prompt;
            if (attachedFiles.length > 0) {
                fullText += " [Attached: " + attachedFiles.join(', ') + "]";
            }

            // Render User Bubble
            appendUserBubble(fullText);
            messageInput.value = '';
            
            // If attachments are active, mock visual OCR ingestion instantly
            if (attachedFiles.length > 0) {
                mockAttachmentResponse([...attachedFiles]);
                attachedFiles.length = 0;
                renderAttachments();
                return;
            }

            // Stream from server SSE endpoint
            startSseStream(prompt);
        }

        function appendUserBubble(text) {
            const wrapper = document.createElement('div');
            wrapper.className = 'bubble-wrapper user';
            wrapper.innerHTML = \\\`<div class="bubble">\\\${escapeHtml(text)}</div>\\\`;
            chatContainer.appendChild(wrapper);
            scrollToBottom();
        }

        function scrollToBottom() {
            chatContainer.scrollTop = chatContainer.scrollHeight;
        }

        function escapeHtml(text) {
            return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
        }

        // Mock Attachment Action
        function mockAttachmentResponse(files) {
            const agentWrapper = document.createElement('div');
            agentWrapper.className = 'bubble-wrapper agent';
            
            const bubble = document.createElement('div');
            bubble.className = 'bubble';
            bubble.innerHTML = \\\`I see you have attached \\\${files.length} document(s): <strong>\\\${files.join(', ')}</strong>. Initializing OCR Vision parser...\\\`;
            agentWrapper.appendChild(bubble);
            chatContainer.appendChild(agentWrapper);

            // Add pipeline thoughts
            const pipeline = document.createElement('div');
            pipeline.className = 'pipeline-container';
            pipeline.innerHTML = \\\`
                <div class="pipeline-header">COGNITIVE PIPELINE LOGS</div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Multi-Modal Ingestion</span>
                        <div class="thought-body">Successfully ingested \\\${files.join(', ')}. Activating image enhancement...</div>
                        <span class="thought-connector">gemini_vision</span>
                    </div>
                </div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Extracting Tables</span>
                        <div class="thought-body">Extracted structural receipt metadata and invoice totals. Processing coordinates...</div>
                        <span class="thought-connector">gateway_orchestrator</span>
                    </div>
                </div>
                <div class="thought-item">
                    <div class="thought-dot success"></div>
                    <div class="thought-content">
                        <span class="thought-activity">Recalculating Ledger</span>
                        <div class="thought-body">Adjusted budget sheets dynamically. Live ledger charts re-rendered on dashboard widget!</div>
                        <span class="thought-connector">analytics_engine</span>
                    </div>
                </div>
            \\\`;
            bubble.appendChild(pipeline);
            scrollToBottom();
        }

        // SSE connection
        function startSseStream(prompt) {
            const agentWrapper = document.createElement('div');
            agentWrapper.className = 'bubble-wrapper agent';
            const bubble = document.createElement('div');
            bubble.className = 'bubble';
            bubble.innerHTML = '<em>Agent is thinking...</em>';
            agentWrapper.appendChild(bubble);
            chatContainer.appendChild(agentWrapper);
            scrollToBottom();

            let activeThoughtContainer = null;
            let currentText = '';

            const es = new EventSource('/api/chat/stream?prompt=' + encodeURIComponent(prompt));
            
            es.onmessage = (event) => {
                const data = JSON.parse(event.data);
                
                if (data.type === 'TEXT_FRAME') {
                    if (bubble.innerHTML.startsWith('<em>')) {
                        bubble.innerHTML = '';
                    }
                    currentText += " " + data.payload.text;
                    bubble.innerHTML = escapeHtml(currentText.trim());
                    scrollToBottom();
                } 
                else if (data.type === 'THOUGHT_FRAME') {
                    if (!activeThoughtContainer) {
                        activeThoughtContainer = document.createElement('div');
                        activeThoughtContainer.className = 'pipeline-container';
                        activeThoughtContainer.innerHTML = '<div class="pipeline-header">COGNITIVE PIPELINE LOGS</div>';
                        bubble.appendChild(activeThoughtContainer);
                    }
                    
                    const p = data.payload;
                    const dotClass = p.state === 'RUNNING' ? 'running' : (p.state === 'SUCCESS' ? 'success' : 'failed');
                    
                    // Create or update thought item
                    const item = document.createElement('div');
                    item.className = 'thought-item';
                    item.innerHTML = \\\`
                        <div class="thought-dot \\\${dotClass}"></div>
                        <div class="thought-content">
                            <span class="thought-activity">\\\${escapeHtml(p.activity)}</span>
                            <div class="thought-body">\\\${escapeHtml(p.thought)}</div>
                            <span class="thought-connector">\\\${escapeHtml(p.connector)}</span>
                        </div>
                    \\\`;
                    activeThoughtContainer.appendChild(item);
                    scrollToBottom();
                }
                else if (data.type === 'UI_FRAME') {
                    es.close();
                    renderSduiCard(data.payload.schema);
                }
            };

            es.onerror = () => {
                es.close();
                if (bubble.innerHTML.includes('thinking')) {
                    bubble.innerHTML = '<span style="color:#EF4444;">Connection failed. Ensure the server is online.</span>';
                }
            };
        }

        // Render SDUI Cards
        function renderSduiCard(schema) {
            const card = document.createElement('div');
            const payload = schema.payload || schema;
            
            if (schema.type === 'card') {
                card.className = 'sdui-card';
                card.innerHTML = \\\`<div class="sdui-title">\\\${escapeHtml(schema.title)}</div>\\\`;
                
                schema.children.forEach(child => {
                    if (child.type === 'text') {
                        const t = document.createElement('div');
                        t.className = 'sdui-body';
                        t.textContent = child.text;
                        card.appendChild(t);
                    }
                    else if (child.type === 'flight_option') {
                        const opt = document.createElement('div');
                        opt.className = 'sdui-flight-option';
                        opt.innerHTML = \\\`
                            <div>
                                <div class="flight-airline">\\\${escapeHtml(child.airline)}</div>
                                <div class="flight-details">&bull; \\\${escapeHtml(child.departure)} to \\\${escapeHtml(child.arrival)} (\\\${child.duration})</div>
                            </div>
                            <div class="flight-price">\\\${escapeHtml(child.price)}</div>
                        \\\`;
                        card.appendChild(opt);
                    }
                    else if (child.type === 'button') {
                        const btn = document.createElement('a');
                        btn.className = 'sdui-btn primary';
                        btn.textContent = child.label;
                        
                        btn.href = '#';
                        btn.onclick = (e) => {
                            e.preventDefault();
                            triggerAction(child.action, child.payload, card);
                        };
                        card.appendChild(btn);
                    }
                    else if (child.type === 'row') {
                        const row = document.createElement('div');
                        row.className = 'sdui-btn-row';
                        child.children.forEach((c, idx) => {
                            const btn = document.createElement('button');
                            btn.className = 'sdui-btn ' + (idx === 0 ? 'primary' : 'secondary');
                            btn.textContent = c.label;
                            btn.onclick = () => triggerAction(c.action, c.payload, card);
                            row.appendChild(btn);
                        });
                        card.appendChild(row);
                    }
                });
            }
            else if (schema.type === 'map_itinerary') {
                card.className = 'sdui-card map-itinerary-card';
                card.innerHTML = \\\`
                    <div class="sdui-title">Interactive Route Map</div>
                    <div class="sdui-body">A premium route preview for \\\${escapeHtml(payload.origin)} to \\\${escapeHtml(payload.destination)}.</div>
                    <div class="route-visual">
                        <div class="route-stop">
                            <span class="route-label">Origin</span>
                            <span class="route-code">\\\${escapeHtml(payload.origin)}</span>
                        </div>
                        <div class="route-line">
                            <span class="route-duration">\\\${escapeHtml(payload.duration)}</span>
                        </div>
                        <div class="route-stop route-stop-end">
                            <span class="route-label">Destination</span>
                            <span class="route-code">\\\${escapeHtml(payload.destination)}</span>
                        </div>
                    </div>
                \\\`;
            }
            else if (schema.type === 'gmail_list') {
                card.className = 'sdui-card gmail-list-card';
                card.innerHTML = \\\`<div class="sdui-title">Recent Workspace Mail</div>\\\`;

                const list = document.createElement('div');
                list.className = 'gmail-list';

                (payload.emails || []).forEach((email) => {
                    const item = document.createElement('div');
                    item.className = 'gmail-item';
                    const avatarLabel = (email.avatar || email.sender || '?').toString().slice(0, 1).toUpperCase();
                    item.innerHTML = \\\`
                        <div class="gmail-avatar" style="background-color: \\\${email.avatarColor || '#A5C3F4'}">\\\${escapeHtml(avatarLabel)}</div>
                        <div>
                            <div class="gmail-meta">
                                <span class="gmail-sender">\\\${escapeHtml(email.sender || 'Unknown Sender')}</span>
                                <span class="gmail-date">\\\${escapeHtml(email.date || '')}</span>
                            </div>
                            <div class="gmail-subject">\\\${escapeHtml(email.subject || 'No subject')}</div>
                            <div class="gmail-snippet">\\\${escapeHtml(email.snippet || '')}</div>
                        </div>
                    \\\`;
                    list.appendChild(item);
                });

                card.appendChild(list);
            }
            else if (schema.type === 'expense_chart') {
                card.className = 'expense-chart-card';
                
                let barsHtml = '';
                let legendsHtml = '';
                
                (payload.categories || []).forEach(cat => {
                    const pct = (cat.ratio * 100).toFixed(0) + '%';
                    barsHtml += \\\`<div class="expense-bar-segment" style="width: \\\${pct}; background-color: \\\${cat.color};" title="\\\${cat.name}: \\\${cat.amount}"></div>\\\`;
                    legendsHtml += \\\`
                        <div class="legend-item">
                            <div class="legend-label">
                                <span class="legend-color" style="background-color: \\\${cat.color};"></span>
                                <span>\\\${cat.name}</span>
                            </div>
                            <span class="legend-value">\\\${cat.amount} (\\\${pct})</span>
                        </div>
                    \\\`;
                });

                card.innerHTML = \\\`
                    <div class="sdui-title">Expense Summary Indicator</div>
                    <div class="flight-details">Total expenditure analyzed: <strong style="color:var(--text-white);">\\\${escapeHtml(payload.total || '')}</strong></div>
                    <div class="expense-bar-container">\\\${barsHtml}</div>
                    <div class="expense-legends">\\\${legendsHtml}</div>
                \\\`;
            }

            chatContainer.appendChild(card);
            scrollToBottom();
        }

        // Trigger SDUI Action
        function triggerAction(action, payload, cardElement) {
            cardElement.style.opacity = '0.5';
            
            fetch('/api/chat/action', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ action, payload })
            })
            .then(res => res.json())
            .then(data => {
                cardElement.remove();
                if (data.payload && data.payload.schema) {
                    renderSduiCard(data.payload.schema);
                } else if (data.text) {
                    const confirmWrapper = document.createElement('div');
                    confirmWrapper.className = 'bubble-wrapper agent';
                    confirmWrapper.innerHTML = \\\`<div class="bubble">\\\${escapeHtml(data.text)}</div>\\\`;
                    chatContainer.appendChild(confirmWrapper);
                    scrollToBottom();
                }
            })
            .catch(err => {
                cardElement.style.opacity = '1';
                alert('Action execution failed: ' + err.message);
            });
        }

        function formatMarkdown(text) {
            return escapeHtml(text)
                .replace(/\\*\\*(.*?)\\*\\*/g, '<strong>$1</strong>')
                .replace(/\\*(.*?)\\*/g, '<em>$1</em>')
                .replace(/_(.*?)_/g, '<em>$1</em>');
        }
    </script>
</body>
</html>`;
}

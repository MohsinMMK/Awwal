#!/usr/bin/env node
/**
 * Claim a pairing token against the Awwal gateway from a VPS.
 *
 * Usage:
 *   node scripts/claim-agent.js ./connection.json
 *
 * connection.json shape (from Android Vault):
 * {
 *   "tokenId": "...",
 *   "secret": "um_...",
 *   "gatewayUrl": "https://awwal.example.com",
 *   "agentType": "hermes",
 *   "capabilities": ["chat", "tools"]
 * }
 *
 * Optional env:
 *   AGENT_ENDPOINT=https://awwal.example.com/agents/hermes
 *   AGENT_NAME=Hermes VPS
 *   GATEWAY_API_KEY=...
 */
import { readFileSync } from 'node:fs';

const connectionPath = process.argv[2];
if (!connectionPath) {
  console.error('Usage: node scripts/claim-agent.js <connection.json>');
  process.exit(1);
}

const connection = JSON.parse(readFileSync(connectionPath, 'utf8'));
const gatewayUrl = String(connection.gatewayUrl || process.env.GATEWAY_URL || '').replace(/\/+$/, '');
const tokenId = connection.tokenId;
const secret = connection.secret;
const agentType = connection.agentType || 'hermes';

if (!gatewayUrl || !tokenId || !secret) {
  console.error('connection.json must include gatewayUrl, tokenId, and secret.');
  process.exit(1);
}

const defaultPaths = {
  hermes: '/agents/hermes',
  openclaw: '/agents/openclaw',
  aether: '/agents/aether'
};
const endpoint = process.env.AGENT_ENDPOINT
  || `${gatewayUrl}${defaultPaths[agentType] || `/agents/${agentType}`}`;
const name = process.env.AGENT_NAME || `${agentType} VPS`;

const headers = { 'Content-Type': 'application/json' };
if (process.env.GATEWAY_API_KEY) {
  headers.Authorization = `Bearer ${process.env.GATEWAY_API_KEY}`;
}

const response = await fetch(`${gatewayUrl}/api/agents/claim`, {
  method: 'POST',
  headers,
  body: JSON.stringify({
    tokenId,
    secret,
    endpoint,
    name,
    type: agentType,
    capabilities: connection.capabilities || []
  })
});

const payload = await response.json().catch(() => ({}));
if (!response.ok || !payload.success) {
  console.error(`Claim failed (${response.status}):`, payload.error || payload);
  process.exit(1);
}

console.log(`Claimed agent "${payload.agent?.name}" (${payload.agent?.agentId}) at ${endpoint}`);
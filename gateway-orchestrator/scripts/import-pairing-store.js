#!/usr/bin/env node
/**
 * One-time import from the JSON pairing store into Postgres.
 * Usage: DATABASE_URL=postgres://... node scripts/import-pairing-store.js [path-to-store.json]
 */
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { createPostgresStore } from '../store/postgresStore.js';

const databaseUrl = process.env.DATABASE_URL;
if (!databaseUrl) {
  console.error('DATABASE_URL is required.');
  process.exit(1);
}

const sourcePath = process.argv[2] || join(process.cwd(), '.awwal-gateway-store.json');
const store = JSON.parse(readFileSync(sourcePath, 'utf8'));
const pairingTokens = new Map();

for (const token of store.pairingTokens || []) {
  if (!token?.tokenId || !token?.secretHash || token.revokedAt) continue;
  pairingTokens.set(token.tokenId, {
    tokenId: token.tokenId,
    label: String(token.label || token.tokenId),
    secret: token.secret || '',
    secretHash: token.secretHash,
    agentType: String(token.agentType || 'hermes'),
    capabilities: Array.isArray(token.capabilities) ? token.capabilities : [],
    createdAt: Number(token.createdAt) || Date.now(),
    claimedAt: token.claimedAt || null,
    revokedAt: null
  });
}

const postgresStore = createPostgresStore(databaseUrl);
await postgresStore.init();
await postgresStore.persist({ pairingTokens, agents: new Map() });
await postgresStore.close();
console.log(`Imported ${pairingTokens.size} pairing token(s) from ${sourcePath}`);
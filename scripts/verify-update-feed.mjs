#!/usr/bin/env node
import { createPublicKey, verify } from 'node:crypto';
import { readFileSync } from 'node:fs';

const [feedPath, publicKeyPath] = process.argv.slice(2);
if (!feedPath || !publicKeyPath) throw new Error('Usage: verify-update-feed.mjs <feed.json> <public-key.pem>');
const envelope = JSON.parse(readFileSync(feedPath, 'utf8'));
if (envelope.schema !== 1 || typeof envelope.keyId !== 'string') throw new Error('Unsupported update envelope.');
const payloadBytes = Buffer.from(envelope.payload, 'base64url');
const signature = Buffer.from(envelope.signature, 'base64url');
const publicKey = createPublicKey(readFileSync(publicKeyPath));
if (!verify('sha256', payloadBytes, publicKey, signature)) throw new Error('Update feed signature is invalid.');
const payload = JSON.parse(payloadBytes.toString('utf8'));
if (payload.channel !== 'stable' || payload.apk?.packageName !== 'com.universal.messenger') {
  throw new Error('Update feed payload is not an Awwal stable release.');
}
process.stdout.write(`${JSON.stringify(payload, null, 2)}\n`);

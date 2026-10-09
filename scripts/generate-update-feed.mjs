#!/usr/bin/env node
import { createHash, createPrivateKey, createPublicKey, sign, verify } from 'node:crypto';
import { readFileSync, statSync, writeFileSync } from 'node:fs';

const args = new Map();
for (let index = 2; index < process.argv.length; index += 2) {
  const key = process.argv[index];
  const value = process.argv[index + 1];
  if (!key?.startsWith('--') || value === undefined) throw new Error(`Invalid argument near ${key || '<end>'}`);
  args.set(key.slice(2), value);
}
const required = (name) => {
  const value = args.get(name);
  if (!value) throw new Error(`Missing --${name}`);
  return value;
};
const integer = (name, minimum, maximum = Number.MAX_SAFE_INTEGER) => {
  const value = Number(required(name));
  if (!Number.isInteger(value) || value < minimum || value > maximum) {
    throw new Error(`--${name} must be an integer from ${minimum} to ${maximum}`);
  }
  return value;
};

const apkPath = required('apk');
const outputPath = required('output');
const privateKeyPath = required('private-key');
const publicKeyPath = required('public-key');
const keyId = required('key-id');
const versionName = required('version-name');
const versionCode = integer('version-code', 1);
const minimumSupportedVersion = integer('minimum-supported-version', 1, versionCode);
const rolloutPercent = integer('rollout-percent', 0, 100);
const rolloutSalt = required('rollout-salt');
const publishedAt = required('published-at');
const requiredAfterArg = args.get('required-after');
const requiredAfter = !requiredAfterArg || requiredAfterArg === 'null' ? null : requiredAfterArg;
const notes = args.get('notes-file')
  ? readFileSync(args.get('notes-file'), 'utf8').split('\n').map((line) => line.trim()).filter(Boolean)
  : [];
const apkBytes = readFileSync(apkPath);
const apkName = `AwwalAndroidClient-${versionName}.apk`;
const apkUrl = `https://github.com/MohsinMMK/awwal-releases/releases/download/v${versionName}/${apkName}`;

/** @param {string} timestamp */
const isAndroidTimestamp = (timestamp) => {
  // Date.parse accepts date-only values and normalizes impossible calendar days.
  // Require the full instant format consumed by Android's Instant.parse.
  const parts = /^(\d{4})-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d{1,9})?(?:Z|[+-](?:0\d|1[0-7]):[0-5]\d|[+-]18:00)$/i.exec(timestamp);
  if (!parts) return false;
  const year = Number(parts[1]);
  const month = Number(parts[2]);
  const day = Number(parts[3]);
  const leapYear = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  const days = [31, leapYear ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
  return day <= days[month - 1] && Number.isFinite(Date.parse(timestamp));
};
for (const timestamp of [publishedAt, requiredAfter].filter(Boolean)) {
  if (!isAndroidTimestamp(timestamp)) throw new Error(`Invalid RFC3339 timestamp: ${timestamp}`);
}
if (!/^\d+\.\d+\.\d+$/.test(versionName)) throw new Error('Version name must be semantic X.Y.Z.');
if (!/^[A-Za-z0-9._-]{16,128}$/.test(rolloutSalt)) throw new Error('Rollout salt must be 16-128 safe characters.');
if (notes.length > 20 || notes.some((note) => note.length < 1 || note.length > 500)) {
  throw new Error('Release notes must contain at most 20 items of 1-500 characters.');
}

const payload = {
  channel: 'stable',
  versionCode,
  versionName,
  minimumSupportedVersion,
  publishedAt,
  requiredAfter,
  notes,
  rolloutPercent,
  rolloutSalt,
  apk: {
    url: apkUrl,
    size: statSync(apkPath).size,
    sha256: createHash('sha256').update(apkBytes).digest('hex'),
    packageName: 'com.universal.messenger',
    certificateSha256: 'acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c'
  }
};
const payloadBytes = Buffer.from(JSON.stringify(payload));
const privateKey = createPrivateKey(readFileSync(privateKeyPath));
const publicKey = createPublicKey(readFileSync(publicKeyPath));
const signature = sign('sha256', payloadBytes, privateKey);
if (!verify('sha256', payloadBytes, publicKey, signature)) throw new Error('Generated update signature did not verify.');

const envelope = {
  schema: 1,
  keyId,
  payload: payloadBytes.toString('base64url'),
  signature: signature.toString('base64url')
};
writeFileSync(outputPath, `${JSON.stringify(envelope, null, 2)}\n`, { mode: 0o644 });
process.stdout.write(`${JSON.stringify(payload, null, 2)}\n`);

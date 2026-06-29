import { readFileSync } from 'node:fs';
import { config } from '../config.js';

export function loadTlsOptions() {
  const { tlsKeyPath, tlsCertPath } = config;
  if (!tlsKeyPath || !tlsCertPath) {
    return null;
  }
  return {
    key: readFileSync(tlsKeyPath),
    cert: readFileSync(tlsCertPath)
  };
}
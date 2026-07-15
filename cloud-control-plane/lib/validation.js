import crypto from 'node:crypto';

export const normalizeEmail = (value) => String(value || '').trim().toLowerCase();

export const validEmail = (value) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizeEmail(value));

export const normalizeDomain = (value) => String(value || '')
  .trim()
  .toLowerCase()
  .replace(/^https?:\/\//, '')
  .split('/')[0]
  .replace(/\.$/, '');

export const validPublicDomain = (value) => {
  const domain = normalizeDomain(value);
  if (!/^(?=.{4,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/.test(domain)) return false;
  return domain !== 'localhost' && !domain.endsWith('.local');
};

export const validUuid = (value) => /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(String(value || ''));

export const randomOpaqueToken = (prefix = '') => `${prefix}${crypto.randomBytes(32).toString('base64url')}`;

export const sha256 = (value) => crypto.createHash('sha256').update(String(value || '')).digest('hex');

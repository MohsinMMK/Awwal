import { config } from '../config.js';

const DEFAULT_ALLOWED_ORIGINS = [
  `http://localhost:${config.port}`,
  `http://127.0.0.1:${config.port}`
];

const allowedBrowserOrigins = new Set(
  config.allowedOrigins.length > 0 ? config.allowedOrigins : DEFAULT_ALLOWED_ORIGINS
);

export const isTrustedOrigin = (origin) => !origin || allowedBrowserOrigins.has(origin);

export const requireTrustedOrigin = (req, res, next) => {
  const origin = req.get('origin');
  if (!isTrustedOrigin(origin)) {
    return res.status(403).json({ error: 'Origin is not allowed.' });
  }
  next();
};

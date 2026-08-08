import crypto from 'node:crypto';
import { renderWebConsole } from '../views/webConsoleHtml.js';

export function registerWebConsoleRoute(app) {
  // Serve interactive Web Console for quick testing
  app.get('/', (_req, res) => {
    const nonce = crypto.randomBytes(18).toString('base64');
    res.setHeader(
      'Content-Security-Policy',
      `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'unsafe-inline'; ` +
        "img-src data:; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'"
    );
    res.send(renderWebConsole({ nonce }));
  });
}

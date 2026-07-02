import { renderWebConsole } from '../views/webConsoleHtml.js';

export function registerWebConsoleRoute(app) {
  // Serve interactive Web Console for quick testing
  app.get('/', (_req, res) => {
    res.send(renderWebConsole());
  });
}

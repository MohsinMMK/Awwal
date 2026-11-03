// Static registry of reviewed, in-tree plugins. There is no dynamic import from paths,
// URLs or environment variables: adding a plugin is a reviewed code change here, and
// AWWAL_GATEWAY_PLUGINS can only enable names listed below.
import runMetrics from './run-metrics/index.js';
import secretRedaction from './secret-redaction/index.js';

export const BUILTIN_PLUGINS = Object.freeze({
  [secretRedaction.name]: secretRedaction,
  [runMetrics.name]: runMetrics
});

export const PLUGIN_NAME_PATTERN = /^[a-z][a-z0-9-]{1,40}$/;
export const MAX_ENABLED_PLUGINS = 8;

/** Splits the comma list; validation happens in validateRuntimeConfig. */
export const parsePluginList = (value) => String(value || '')
  .split(',')
  .map((item) => item.trim())
  .filter(Boolean);

/** Throws on an invalid, unknown, duplicate or oversized allowlist (fail fast at startup). */
export function validatePluginAllowlist(names, registry = BUILTIN_PLUGINS) {
  const list = Array.isArray(names) ? names : [];
  if (list.length > MAX_ENABLED_PLUGINS) {
    throw new Error(`AWWAL_GATEWAY_PLUGINS enables more than ${MAX_ENABLED_PLUGINS} plugins.`);
  }
  const seen = new Set();
  for (const name of list) {
    if (!PLUGIN_NAME_PATTERN.test(name)) throw new Error(`AWWAL_GATEWAY_PLUGINS contains an invalid plugin name "${String(name).slice(0, 48)}".`);
    if (!Object.hasOwn(registry, name)) throw new Error(`AWWAL_GATEWAY_PLUGINS names an unknown plugin "${name}".`);
    if (seen.has(name)) throw new Error(`AWWAL_GATEWAY_PLUGINS lists "${name}" twice.`);
    seen.add(name);
  }
  return list;
}

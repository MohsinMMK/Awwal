// Node 26 runtime globals used by the services and tests (no browser globals).
const nodeGlobals = Object.fromEntries([
  'AbortController',
  'AbortSignal',
  'Buffer',
  'Headers',
  'ReadableStream',
  'TextDecoder',
  'TextEncoder',
  'URL',
  'URLSearchParams',
  'clearImmediate',
  'clearInterval',
  'clearTimeout',
  'console',
  'fetch',
  'process',
  'queueMicrotask',
  'setImmediate',
  'setInterval',
  'setTimeout',
  'structuredClone'
].map((name) => [name, 'readonly']));

export default [
  { ignores: ['node_modules/**', 'data/**', 'test/fixtures/**'] },
  {
    files: ['**/*.js'],
    languageOptions: { ecmaVersion: 2023, sourceType: 'module', globals: nodeGlobals },
    rules: {
      'constructor-super': 'error',
      'for-direction': 'error',
      'getter-return': 'error',
      'no-async-promise-executor': 'error',
      'no-constant-binary-expression': 'error',
      'no-dupe-args': 'error',
      'no-dupe-class-members': 'error',
      'no-dupe-else-if': 'error',
      'no-dupe-keys': 'error',
      'no-duplicate-case': 'error',
      'no-invalid-regexp': 'error',
      'no-undef': 'error',
      'no-self-assign': 'error',
      'no-setter-return': 'error',
      'no-unreachable': 'error',
      'no-unsafe-finally': 'error',
      'use-isnan': 'error',
      'valid-typeof': 'error'
    }
  },
  {
    // Plugins load only from the static registry: no dynamic import() anywhere in the host or plugins.
    files: ['plugins/**/*.js', 'lib/pluginHost.js'],
    rules: {
      'no-restricted-syntax': ['error', {
        selector: 'ImportExpression',
        message: 'Plugins must be registered statically in plugins/index.js.'
      }]
    }
  }
];

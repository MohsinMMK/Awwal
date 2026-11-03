// Built-in plugin: run outcome counters and latency percentiles for /api/system/status.
const WINDOW_SIZE = 200;
const OUTCOMES = ['completed', 'failed', 'cancelled', 'interrupted', 'abandoned'];

/** Nearest-rank percentile over a numeric array (null when empty). */
export function percentile(values, p) {
  const sorted = values.filter((value) => Number.isFinite(value)).sort((a, b) => a - b);
  if (sorted.length === 0) return null;
  const rank = Math.ceil((p / 100) * sorted.length);
  return sorted[Math.min(sorted.length, Math.max(1, rank)) - 1];
}

export default Object.freeze({
  name: 'run-metrics',
  version: '1.0.0',
  apiVersion: 1,
  description: 'Collects run counts and latency percentiles for system status.',
  hooks: Object.freeze(['onStreamFrame', 'onRunCompleted']),
  async setup({ now = () => Date.now() } = {}) {
    const firstTextAt = new Map();
    const window = [];
    const totals = Object.fromEntries(OUTCOMES.map((outcome) => [outcome, 0]));
    return {
      onStreamFrame(frame, meta) {
        if (frame?.type !== 'TEXT_FRAME' || firstTextAt.has(meta.streamId)) return;
        firstTextAt.set(meta.streamId, now());
        while (firstTextAt.size > WINDOW_SIZE) firstTextAt.delete(firstTextAt.keys().next().value);
      },
      onRunCompleted(run) {
        if (Object.hasOwn(totals, run.outcome)) totals[run.outcome] += 1;
        const observedFirstText = firstTextAt.get(run.streamId);
        firstTextAt.delete(run.streamId);
        const startedAt = Date.parse(run.startedAt);
        const firstTextMs = Number.isFinite(run.firstTextMs)
          ? run.firstTextMs
          : observedFirstText && Number.isFinite(startedAt) ? Math.max(0, observedFirstText - startedAt) : null;
        window.push({ durationMs: Number.isFinite(run.durationMs) ? run.durationMs : null, firstTextMs });
        if (window.length > WINDOW_SIZE) window.shift();
      },
      status() {
        const durations = window.map((entry) => entry.durationMs);
        const firstTexts = window.map((entry) => entry.firstTextMs);
        return {
          runs: { ...totals },
          durationMs: { p50: percentile(durations, 50), p95: percentile(durations, 95) },
          firstTextMs: { p50: percentile(firstTexts, 50), p95: percentile(firstTexts, 95) },
          windowSize: window.length
        };
      }
    };
  }
});

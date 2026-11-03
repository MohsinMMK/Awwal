import crypto from 'node:crypto';
import { config } from '../config.js';
import { buildFrame, formatSseFrame, startSseHeartbeat, writeSseRetry } from '../adapters/awwalAgentContract.js';
import { emitGatewayEvent, hasGatewayListeners } from './gatewayEvents.js';

// Resumable SSE chat streams (WHATWG HTML "Server-sent events": `id:`, `retry:`,
// `Last-Event-ID`). A StreamRun decouples the upstream agent stream from the phone
// connection(s): frames are numbered, kept in a bounded replay buffer, and fanned out to
// up to `maxSubscribers` readers, each with its own cursor.

export const LAST_EVENT_ID_PATTERN = /^(str_[A-Za-z0-9_-]{22}):(\d{1,9})$/;
export const CLIENT_REQUEST_ID_PATTERN = /^[A-Za-z0-9._:-]{8,128}$/;
export const RUN_STATUSES = Object.freeze(['streaming', 'detached', 'completed', 'failed', 'cancelled', 'interrupted', 'abandoned']);
export const LAST_EVENT_ID_PATTERN_SOURCE = LAST_EVENT_ID_PATTERN.source;
const TERMINAL_THOUGHT_STATES = new Set(['SUCCESS', 'FAILED', 'CANCELLED']);

const TOMBSTONE_TTL_MS = 30 * 60 * 1000;
const MAX_TOMBSTONES = 2000;
const MAX_SUBSCRIBERS = 3;

export const newStreamId = () => `str_${crypto.randomBytes(16).toString('base64url')}`;

export const parseLastEventId = (value) => {
  const match = LAST_EVENT_ID_PATTERN.exec(String(value ?? '').trim());
  if (!match) return null;
  return { streamId: match[1], seq: Number.parseInt(match[2], 10) };
};

const iso = (ms) => (Number.isFinite(ms) ? new Date(ms).toISOString() : null);

export class StreamRunRegistry {
  constructor({
    retryMs = config.stream.retryMs,
    maxFrames = config.stream.replayMaxFrames,
    maxBytes = config.stream.replayMaxBytes,
    totalBytes = config.stream.replayTotalBytes,
    retentionMs = config.stream.retentionMs,
    detachGraceMs = config.stream.detachGraceMs,
    maxRuns = config.stream.maxRuns,
    tombstoneTtlMs = TOMBSTONE_TTL_MS,
    maxTombstones = MAX_TOMBSTONES,
    maxSubscribers = MAX_SUBSCRIBERS,
    heartbeatMs = 5_000,
    now = () => Date.now(),
    setTimer = (fn, ms) => setTimeout(fn, ms),
    clearTimer = (timer) => clearTimeout(timer),
    emit = emitGatewayEvent,
    hasListeners = hasGatewayListeners,
    processKey = crypto.randomBytes(32)
  } = {}) {
    Object.assign(this, {
      retryMs, maxFrames, maxBytes, totalBytesLimit: totalBytes, retentionMs, detachGraceMs, maxRuns,
      tombstoneTtlMs, maxTombstones, maxSubscribers, heartbeatMs, now, setTimer, clearTimer, emit, hasListeners
    });
    this.processKey = processKey;
    this.runs = new Map();
    this.byClientRequestId = new Map();
    this.tombstones = new Map();
    this.tombstonesByClientRequestId = new Map();
    this.bufferedBytes = 0;
  }

  static clientKey(principalId, clientRequestId) {
    return `${principalId}\0${clientRequestId}`;
  }

  /**
   * HMAC-SHA256(processKey, agentId \0 prompt \0 sortedAttachmentIds). `sessionId` is
   * deliberately excluded (the phone may rebind to the canonical stored session id).
   */
  fingerprint({ agentId = '', prompt = '', attachmentIds = [] } = {}) {
    const ids = [...(Array.isArray(attachmentIds) ? attachmentIds : [])].map(String).sort().join(',');
    return crypto.createHmac('sha256', this.processKey)
      .update(`${agentId}\0${prompt}\0${ids}`)
      .digest('base64url');
  }

  create({ principalId, clientRequestId = null, agentId, sessionId, requestId = null, requestFingerprint = null }) {
    this.evictForNewRun();
    const createdAt = this.now();
    const controller = new AbortController();
    const run = {
      streamId: newStreamId(),
      principalId: String(principalId),
      clientRequestId: clientRequestId || null,
      requestFingerprint,
      agentId: String(agentId || ''),
      sessionId: String(sessionId || ''),
      requestId,
      runId: null,
      status: 'streaming',
      terminal: false,
      outcome: null,
      errorCode: null,
      frames: [],
      bytes: 0,
      lastSeq: 0,
      firstRetainedSeq: 1,
      subscribers: new Set(),
      controller,
      signal: controller.signal,
      createdAt,
      updatedAt: createdAt,
      finishedAt: null,
      expiresAt: null,
      detachedAt: null,
      detachTimer: null,
      retentionTimer: null,
      lastTerminalThoughtState: null,
      lastRunThoughtState: null,
      firstTextAt: null
    };
    this.runs.set(run.streamId, run);
    if (run.clientRequestId) {
      this.byClientRequestId.set(StreamRunRegistry.clientKey(run.principalId, run.clientRequestId), run.streamId);
    }
    return run;
  }

  get({ principalId, streamId }) {
    const run = this.runs.get(String(streamId || ''));
    return run && run.principalId === String(principalId) ? run : null;
  }

  getTombstone({ principalId, streamId }) {
    this.pruneTombstones();
    const tombstone = this.tombstones.get(String(streamId || ''));
    return tombstone && tombstone.principalId === String(principalId) ? tombstone : null;
  }

  getByClientRequestId({ principalId, clientRequestId }) {
    if (!clientRequestId) return null;
    const streamId = this.byClientRequestId.get(StreamRunRegistry.clientKey(principalId, clientRequestId));
    return streamId ? this.get({ principalId, streamId }) : null;
  }

  getTombstoneByClientRequestId({ principalId, clientRequestId }) {
    if (!clientRequestId) return null;
    this.pruneTombstones();
    const streamId = this.tombstonesByClientRequestId.get(StreamRunRegistry.clientKey(principalId, clientRequestId));
    return streamId ? this.getTombstone({ principalId, streamId }) : null;
  }

  canAttach(run) {
    return run.terminal || run.subscribers.size < this.maxSubscribers;
  }

  /** Appends one frame, writes it to every live subscriber and returns its `seq`. */
  append(run, frame) {
    if (!run || run.terminal) return null;
    const json = JSON.stringify(frame);
    const seq = ++run.lastSeq;
    const wire = formatSseFrame({ id: `${run.streamId}:${seq}`, data: json });
    const bytes = Buffer.byteLength(wire);
    run.frames.push({ seq, wire, bytes });
    run.bytes += bytes;
    this.bufferedBytes += bytes;
    run.updatedAt = this.now();
    this.trackOutcome(run, frame);
    for (const subscriber of run.subscribers) this.writeTo(subscriber, wire);
    this.enforceRunBounds(run);
    this.enforceGlobalBudget();
    if (this.hasListeners('stream.frame')) {
      this.emit('stream.frame', {
        streamId: run.streamId,
        seq,
        agentId: run.agentId,
        sessionId: run.sessionId,
        runId: run.runId,
        frame
      });
    }
    if (frame?.type === 'ACTION_FRAME' && frame.payload?.kind === 'approval_request' && this.hasListeners('approval.requested')) {
      this.emit('approval.requested', {
        streamId: run.streamId,
        runId: run.runId || (typeof frame.payload.runId === 'string' ? frame.payload.runId : null),
        agentId: run.agentId,
        sessionId: run.sessionId,
        approvalId: String(frame.payload.approvalId || frame.payload.actionId || ''),
        title: String(frame.payload.title || 'Approval needed').slice(0, 200)
      });
    }
    return seq;
  }

  /** Convenience: append a `{type, timestamp, payload}` frame. */
  appendFrame(run, type, payload) {
    return this.append(run, buildFrame(type, payload));
  }

  trackOutcome(run, frame) {
    const payload = frame?.payload;
    if (!payload || typeof payload !== 'object') return;
    if (!run.runId && typeof payload.runId === 'string' && payload.runId) run.runId = payload.runId.slice(0, 128);
    if (frame.type === 'TEXT_FRAME' && run.firstTextAt === null) run.firstTextAt = this.now();
    if (frame.type !== 'THOUGHT_FRAME') return;
    if (TERMINAL_THOUGHT_STATES.has(payload.state)) run.lastTerminalThoughtState = payload.state;
    if (payload.category === 'run') run.lastRunThoughtState = payload.state;
  }

  computeOutcome(run) {
    switch (run.lastTerminalThoughtState) {
      case 'CANCELLED': return 'cancelled';
      case 'FAILED': return 'failed';
      case 'SUCCESS': return 'completed';
      default: return run.lastRunThoughtState === 'RUNNING' ? 'interrupted' : 'completed';
    }
  }

  writeTo(subscriber, chunk) {
    const { res } = subscriber;
    if (res.writableEnded || res.destroyed) return;
    try {
      res.write(chunk);
    } catch (error) {
      console.warn(`[stream] subscriber write failed error=${error?.name || 'Error'}`);
    }
  }

  /**
   * Writes `retry:`, replays frames with `seq > afterSeq`, then keeps `res` as a live
   * subscriber (or ends it when the run is already terminal).
   */
  attach(run, res, { afterSeq = 0 } = {}) {
    writeSseRetry(res, this.retryMs);
    for (const entry of run.frames) {
      if (entry.seq > afterSeq) res.write(entry.wire);
    }
    if (run.terminal) {
      res.end();
      return null;
    }
    const subscriber = { res, stopHeartbeat: startSseHeartbeat(res, this.heartbeatMs) };
    run.subscribers.add(subscriber);
    if (run.detachTimer) {
      this.clearTimer(run.detachTimer);
      run.detachTimer = null;
    }
    run.detachedAt = null;
    run.status = 'streaming';
    const onClose = () => this.detach(run, subscriber);
    subscriber.onClose = onClose;
    res.once?.('close', onClose);
    return subscriber;
  }

  detach(run, subscriber) {
    if (!run.subscribers.delete(subscriber)) return;
    subscriber.stopHeartbeat?.();
    subscriber.res.off?.('close', subscriber.onClose);
    if (run.terminal || run.subscribers.size > 0) return;
    run.status = 'detached';
    run.detachedAt = this.now();
    run.updatedAt = run.detachedAt;
    const timer = this.setTimer(() => this.abandon(run), this.detachGraceMs);
    timer?.unref?.();
    run.detachTimer = timer;
  }

  abandon(run) {
    run.detachTimer = null;
    if (run.terminal || run.subscribers.size > 0) return;
    run.controller.abort();
    this.appendFrame(run, 'THOUGHT_FRAME', {
      state: 'RUNNING',
      category: 'stream',
      code: 'STREAM_DETACHED',
      activity: 'Live stream ended',
      thought: 'Reconnect took too long. Awwal will load the result from history.',
      ...(run.runId ? { runId: run.runId } : {})
    });
    this.finish(run, { outcome: 'abandoned' });
  }

  finish(run, { outcome, error = null, emit = true } = {}) {
    if (!run || run.terminal) return;
    const resolved = RUN_STATUSES.includes(outcome) && !['streaming', 'detached'].includes(outcome)
      ? outcome
      : this.computeOutcome(run);
    run.terminal = true;
    run.status = resolved;
    run.outcome = resolved;
    run.errorCode = error ? String(error).slice(0, 64) : null;
    run.finishedAt = this.now();
    run.updatedAt = run.finishedAt;
    run.expiresAt = run.finishedAt + this.retentionMs;
    if (run.detachTimer) {
      this.clearTimer(run.detachTimer);
      run.detachTimer = null;
    }
    for (const subscriber of [...run.subscribers]) {
      run.subscribers.delete(subscriber);
      subscriber.stopHeartbeat?.();
      subscriber.res.off?.('close', subscriber.onClose);
      if (!subscriber.res.writableEnded) subscriber.res.end();
    }
    const timer = this.setTimer(() => this.expire(run.streamId), this.retentionMs);
    timer?.unref?.();
    run.retentionTimer = timer;
    if (emit && this.hasListeners('run.finished')) this.emit('run.finished', this.runSummary(run));
  }

  runSummary(run) {
    return {
      streamId: run.streamId,
      runId: run.runId,
      agentId: run.agentId,
      sessionId: run.sessionId,
      outcome: run.outcome,
      status: run.status,
      startedAt: iso(run.createdAt),
      finishedAt: iso(run.finishedAt),
      durationMs: run.finishedAt === null ? null : Math.max(0, run.finishedAt - run.createdAt),
      frameCount: run.lastSeq,
      firstTextMs: run.firstTextAt === null ? null : Math.max(0, run.firstTextAt - run.createdAt),
      errorCode: run.errorCode
    };
  }

  /** Removes a run's buffer and keeps an id-only tombstone for idempotent retries. */
  expire(streamId) {
    const run = this.runs.get(streamId);
    if (!run) return;
    if (run.retentionTimer) {
      this.clearTimer(run.retentionTimer);
      run.retentionTimer = null;
    }
    this.runs.delete(streamId);
    this.bufferedBytes -= run.bytes;
    run.frames = [];
    run.bytes = 0;
    if (run.clientRequestId) {
      const key = StreamRunRegistry.clientKey(run.principalId, run.clientRequestId);
      if (this.byClientRequestId.get(key) === streamId) this.byClientRequestId.delete(key);
    }
    this.addTombstone(run);
  }

  addTombstone(run) {
    const tombstone = {
      streamId: run.streamId,
      principalId: run.principalId,
      clientRequestId: run.clientRequestId,
      requestFingerprint: run.requestFingerprint,
      expiredAt: this.now()
    };
    this.tombstones.set(tombstone.streamId, tombstone);
    if (tombstone.clientRequestId) {
      this.tombstonesByClientRequestId.set(
        StreamRunRegistry.clientKey(tombstone.principalId, tombstone.clientRequestId),
        tombstone.streamId
      );
    }
    while (this.tombstones.size > this.maxTombstones) {
      const oldest = this.tombstones.keys().next().value;
      this.removeTombstone(oldest);
    }
  }

  removeTombstone(streamId) {
    const tombstone = this.tombstones.get(streamId);
    if (!tombstone) return;
    this.tombstones.delete(streamId);
    if (tombstone.clientRequestId) {
      const key = StreamRunRegistry.clientKey(tombstone.principalId, tombstone.clientRequestId);
      if (this.tombstonesByClientRequestId.get(key) === streamId) this.tombstonesByClientRequestId.delete(key);
    }
  }

  pruneTombstones() {
    const cutoff = this.now() - this.tombstoneTtlMs;
    for (const [streamId, tombstone] of this.tombstones) {
      if (tombstone.expiredAt > cutoff) break; // insertion order == expiry order
      this.removeTombstone(streamId);
    }
  }

  dropOldestFrame(run) {
    const dropped = run.frames.shift();
    if (!dropped) return false;
    run.bytes -= dropped.bytes;
    this.bufferedBytes -= dropped.bytes;
    run.firstRetainedSeq = run.frames.length > 0 ? run.frames[0].seq : run.lastSeq + 1;
    return true;
  }

  enforceRunBounds(run) {
    while (run.frames.length > 1 && (run.frames.length > this.maxFrames || run.bytes > this.maxBytes)) {
      this.dropOldestFrame(run);
    }
    if (run.frames.length > this.maxFrames) this.dropOldestFrame(run);
  }

  oldestTerminalRun() {
    let oldest = null;
    for (const run of this.runs.values()) {
      if (!run.terminal) continue;
      if (!oldest || run.finishedAt < oldest.finishedAt) oldest = run;
    }
    return oldest;
  }

  largestRun() {
    let largest = null;
    for (const run of this.runs.values()) {
      if (run.frames.length === 0) continue;
      if (!largest || run.bytes > largest.bytes) largest = run;
    }
    return largest;
  }

  enforceGlobalBudget() {
    while (this.bufferedBytes > this.totalBytesLimit) {
      const terminal = this.oldestTerminalRun();
      if (terminal) {
        this.expire(terminal.streamId);
        continue;
      }
      const largest = this.largestRun();
      if (!largest || !this.dropOldestFrame(largest)) break;
    }
  }

  evictForNewRun() {
    while (this.runs.size >= this.maxRuns) {
      const terminal = this.oldestTerminalRun();
      if (!terminal) break; // live runs are bounded by the chat-stream rate limit
      this.expire(terminal.streamId);
    }
  }

  describe(run) {
    const eventId = (seq) => `${run.streamId}:${seq}`;
    return {
      streamId: run.streamId,
      status: run.status,
      terminal: run.terminal,
      outcome: run.outcome,
      lastEventId: run.lastSeq > 0 ? eventId(run.lastSeq) : null,
      firstRetainedEventId: run.frames.length > 0 ? eventId(run.frames[0].seq) : null,
      agentId: run.agentId,
      sessionId: run.sessionId,
      runId: run.runId,
      clientRequestId: run.clientRequestId,
      subscribers: run.subscribers.size,
      createdAt: iso(run.createdAt),
      updatedAt: iso(run.updatedAt),
      finishedAt: iso(run.finishedAt),
      expiresAt: iso(run.expiresAt)
    };
  }

  stats() {
    let active = 0;
    let detached = 0;
    let retained = 0;
    for (const run of this.runs.values()) {
      if (run.terminal) retained += 1;
      else if (run.status === 'detached') detached += 1;
      else active += 1;
    }
    return {
      active,
      detached,
      retained,
      bufferedBytes: this.bufferedBytes,
      limits: {
        retryMs: this.retryMs,
        maxFramesPerStream: this.maxFrames,
        maxBytesPerStream: this.maxBytes,
        totalBytes: this.totalBytesLimit,
        retentionSeconds: Math.round(this.retentionMs / 1000),
        detachGraceSeconds: Math.round(this.detachGraceMs / 1000)
      }
    };
  }

  /** Shutdown: abort every upstream and end every subscriber. */
  closeAll() {
    for (const run of [...this.runs.values()]) {
      if (!run.terminal) {
        run.controller.abort();
        this.finish(run, { outcome: 'interrupted', emit: false });
      }
      if (run.retentionTimer) {
        this.clearTimer(run.retentionTimer);
        run.retentionTimer = null;
      }
    }
  }
}

export const streamRuns = new StreamRunRegistry();

import { EventEmitter } from 'node:events';
import WebSocket from 'ws';

export class HermesRpcError extends Error {
  constructor(message, { code = null, data = null, sent = false, rejected = false } = {}) {
    super(message);
    this.name = 'HermesRpcError';
    this.code = code;
    this.data = data;
    this.sent = sent;
    // Hermes answered with an error: the request was received and definitively not accepted.
    this.rejected = rejected;
  }
}

const socketOpen = (socket) => socket?.readyState === WebSocket.OPEN;

export class HermesRpcClient extends EventEmitter {
  constructor({
    url,
    token = '',
    requestTimeoutMs = 15_000,
    reconnectMinMs = 250,
    reconnectMaxMs = 5_000,
    WebSocketImpl = WebSocket
  }) {
    super();
    this.url = String(url || '').trim();
    this.token = String(token || '').trim();
    this.requestTimeoutMs = requestTimeoutMs;
    this.reconnectMinMs = reconnectMinMs;
    this.reconnectMaxMs = reconnectMaxMs;
    this.WebSocketImpl = WebSocketImpl;
    this.socket = null;
    this.connectPromise = null;
    this.connectResolve = null;
    this.connectReject = null;
    this.reconnectTimer = null;
    this.reconnectAttempt = 0;
    this.closed = false;
    this.nextId = 1;
    this.pending = new Map();
  }

  get connected() {
    return socketOpen(this.socket);
  }

  async connect() {
    if (!this.url) throw new HermesRpcError('HERMES_RPC_URL is not configured.');
    if (this.closed) throw new HermesRpcError('Hermes RPC client is closed.');
    if (this.connected) return;
    if (this.connectPromise) return this.connectPromise;

    this.connectPromise = new Promise((resolve, reject) => {
      this.connectResolve = resolve;
      this.connectReject = reject;
    });

    const target = new URL(this.url);
    if (this.token) target.searchParams.set('token', this.token);
    const socket = new this.WebSocketImpl(target.toString());
    this.socket = socket;

    const connectTimeout = setTimeout(() => {
      if (socketOpen(socket)) return;
      const error = new HermesRpcError('Hermes RPC connection timed out.');
      this.connectReject?.(error);
      this.resetConnectPromise();
      socket.terminate?.();
    }, this.requestTimeoutMs);
    connectTimeout.unref?.();

    socket.on('open', () => {
      clearTimeout(connectTimeout);
      this.reconnectAttempt = 0;
      this.connectResolve?.();
      this.resetConnectPromise();
      this.emit('connected');
    });

    socket.on('message', (data) => {
      const raw = Buffer.isBuffer(data) ? data.toString('utf8') : String(data || '');
      for (const line of raw.split('\n').map((item) => item.trim()).filter(Boolean)) {
        this.handleMessage(line);
      }
    });

    socket.on('error', (error) => {
      if (!socketOpen(socket)) {
        this.connectReject?.(new HermesRpcError(`Hermes RPC connection failed: ${error.message}`));
        this.resetConnectPromise();
      }
      this.emit('socketError', error);
    });

    socket.on('close', () => {
      clearTimeout(connectTimeout);
      if (this.socket === socket) this.socket = null;
      this.connectReject?.(new HermesRpcError('Hermes RPC connection closed.'));
      this.resetConnectPromise();
      const error = new HermesRpcError('Hermes RPC disconnected before the request completed.', { sent: true });
      for (const pending of this.pending.values()) {
        clearTimeout(pending.timer);
        pending.reject(error);
      }
      this.pending.clear();
      this.emit('disconnected');
      this.scheduleReconnect();
    });

    return this.connectPromise;
  }

  resetConnectPromise() {
    this.connectPromise = null;
    this.connectResolve = null;
    this.connectReject = null;
  }

  scheduleReconnect() {
    if (this.closed || this.reconnectTimer || !this.url) return;
    const delay = Math.min(this.reconnectMaxMs, this.reconnectMinMs * (2 ** this.reconnectAttempt));
    this.reconnectAttempt += 1;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect().catch(() => this.scheduleReconnect());
    }, delay);
    this.reconnectTimer.unref?.();
  }

  handleMessage(line) {
    let message;
    try {
      message = JSON.parse(line);
    } catch (_) {
      this.emit('protocolError', new HermesRpcError('Hermes RPC returned malformed JSON.'));
      return;
    }

    if (message?.method === 'event' && message.params && typeof message.params === 'object') {
      this.emit('event', message.params);
      return;
    }

    if (message?.id === undefined || message?.id === null) return;
    const pending = this.pending.get(String(message.id));
    if (!pending) return;
    this.pending.delete(String(message.id));
    clearTimeout(pending.timer);
    if (message.error) {
      pending.reject(new HermesRpcError(
        String(message.error.message || 'Hermes RPC request failed.'),
        { code: message.error.code, data: message.error.data, sent: true, rejected: true }
      ));
      return;
    }
    pending.resolve(message.result);
  }

  async request(method, params = {}, { timeoutMs = this.requestTimeoutMs } = {}) {
    await this.connect();
    const socket = this.socket;
    if (!socketOpen(socket)) throw new HermesRpcError('Hermes RPC is unavailable.');

    const id = String(this.nextId++);
    const request = JSON.stringify({ jsonrpc: '2.0', id, method, params });
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        reject(new HermesRpcError(`Hermes RPC ${method} timed out.`, { sent: true }));
      }, timeoutMs);
      timer.unref?.();
      this.pending.set(id, { resolve, reject, timer, method });
      socket.send(request, (error) => {
        if (!error) return;
        const pending = this.pending.get(id);
        if (!pending) return;
        this.pending.delete(id);
        clearTimeout(timer);
        reject(new HermesRpcError(`Hermes RPC ${method} could not be sent: ${error.message}`, { sent: false }));
      });
    });
  }

  async close() {
    this.closed = true;
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    this.reconnectTimer = null;
    const error = new HermesRpcError('Hermes RPC client closed.');
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer);
      pending.reject(error);
    }
    this.pending.clear();
    const socket = this.socket;
    this.socket = null;
    if (!socket || socket.readyState === WebSocket.CLOSED) return;
    await new Promise((resolve) => {
      const timeout = setTimeout(() => {
        socket.terminate?.();
        resolve();
      }, 2_000);
      timeout.unref?.();
      socket.once?.('close', () => {
        clearTimeout(timeout);
        resolve();
      });
      try {
        socket.close?.();
      } catch (_) {
        clearTimeout(timeout);
        socket.terminate?.();
        resolve();
      }
    });
  }
}

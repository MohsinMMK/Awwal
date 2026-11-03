import { EventEmitter } from 'node:events';

// In-process gateway event bus shared by stream runs (F1), plugins (F3) and webhooks (F2).
// Node docs: listeners run synchronously in registration order, async listeners need
// `captureRejections`, and an emitter without an 'error' listener crashes the process.
export const gatewayEvents = new EventEmitter({ captureRejections: true });
gatewayEvents.setMaxListeners(50);

gatewayEvents.on('error', (error) => {
  console.warn(`[events] listener error=${error?.name || 'Error'}`);
});
gatewayEvents[Symbol.for('nodejs.rejection')] = (error, eventName) => {
  console.warn(`[events] listener rejection event=${String(eventName)} error=${error?.name || 'Error'}`);
};

/** True when at least one consumer listens, so producers can skip building payloads. */
export const hasGatewayListeners = (type) => gatewayEvents.listenerCount(type) > 0;

export function emitGatewayEvent(type, data) {
  if (!hasGatewayListeners(type)) return false;
  try {
    return gatewayEvents.emit(type, data);
  } catch (error) {
    // Listeners are wrapped below; this only guards emitters used directly.
    console.warn(`[events] emit failed event=${type} error=${error?.name || 'Error'}`);
    return false;
  }
}

/**
 * Subscribes `fn` so a throwing or rejecting consumer can never break the producer
 * (the chat stream path). Returns an unsubscribe function.
 */
export function onGatewayEvent(type, fn) {
  const wrapped = (data) => {
    try {
      const result = fn(data);
      if (result && typeof result.then === 'function') {
        result.then(undefined, (error) => {
          console.warn(`[events] async listener failed event=${type} error=${error?.name || 'Error'}`);
        });
      }
    } catch (error) {
      console.warn(`[events] listener failed event=${type} error=${error?.name || 'Error'}`);
    }
  };
  gatewayEvents.on(type, wrapped);
  return () => gatewayEvents.off(type, wrapped);
}

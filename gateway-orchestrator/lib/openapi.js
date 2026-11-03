import { WEBHOOK_EVENT_TYPES } from './webhooks/eventTypes.js';

// OpenAPI 3.2.0 description of the phone contract, owner automation and diagnostics.
// 3.2 is the first OAS version that models `text/event-stream` (`itemSchema`, §4.14).
// Static descriptions only: no configuration values or secrets are embedded.

export const OPENAPI_VERSION = '3.2.0';
export const API_VERSION = '2026-07-15';

const ref = (name, kind = 'schemas') => ({ $ref: `#/components/${kind}/${name}` });
const json = (schema, description = 'OK') => ({ description, content: { 'application/json': { schema } } });
const error = (description) => json(ref('ErrorResponse'), description);
const pathParam = (name, description) => ({ name, in: 'path', required: true, description, schema: { type: 'string' } });
const queryParam = (name, description, schema = { type: 'string' }) => ({ name, in: 'query', required: false, description, schema });

const COMMON_ERRORS = {
  401: error('Missing or invalid bearer token.'),
  403: error('The token lacks the required scope.'),
  429: ref('RateLimited', 'responses')
};

/** Builds one operation; `scope` is recorded as the `x-awwal-scope` extension (OAS §4.30). */
const op = ({ id, summary, scope, tags, responses, parameters, requestBody, publicRoute = false, extraErrors = true }) => ({
  operationId: id,
  summary,
  tags,
  'x-awwal-scope': scope,
  ...(publicRoute ? { security: [] } : {}),
  ...(parameters ? { parameters } : {}),
  ...(requestBody ? { requestBody } : {}),
  responses: {
    ...responses,
    ...(extraErrors && !publicRoute ? { 401: COMMON_ERRORS[401], 403: COMMON_ERRORS[403] } : {}),
    ...(extraErrors ? { 429: COMMON_ERRORS[429] } : {})
  }
});

const jsonBody = (schema, required = true) => ({ required, content: { 'application/json': { schema } } });
const looseObject = (description) => ({ type: 'object', description, additionalProperties: true });

const framePayload = (required, properties = {}) => ({
  type: 'object',
  required,
  properties,
  additionalProperties: true
});

const frameSchema = (type, payload) => ({
  type: 'object',
  required: ['type', 'timestamp', 'payload'],
  properties: {
    type: { const: type },
    timestamp: { type: 'string', format: 'date-time' },
    payload
  }
});

const webhookDataSchemas = {
  'run.completed': ref('WebhookRunData'),
  'run.failed': ref('WebhookRunData'),
  'run.cancelled': ref('WebhookRunData'),
  'approval.requested': {
    type: 'object',
    required: ['streamId', 'agentId', 'sessionId', 'approvalId', 'title', 'gatewayId'],
    properties: {
      gatewayId: { type: 'string' },
      streamId: { type: 'string' },
      runId: { type: ['string', 'null'] },
      agentId: { type: 'string' },
      sessionId: { type: 'string' },
      approvalId: { type: 'string' },
      title: { type: 'string' }
    }
  },
  'device.paired': {
    type: 'object',
    required: ['deviceId', 'method', 'gatewayId'],
    properties: {
      gatewayId: { type: 'string' },
      deviceId: { type: 'string' },
      method: { enum: ['cloud', 'local_recovery', 'migration'] }
    }
  },
  'device.revoked': {
    type: 'object',
    required: ['deviceId', 'gatewayId'],
    properties: { gatewayId: { type: 'string' }, deviceId: { type: 'string' } }
  },
  'agent.status_changed': {
    type: 'object',
    required: ['agentId', 'previousStatus', 'status', 'source', 'gatewayId'],
    properties: {
      gatewayId: { type: 'string' },
      agentId: { type: 'string' },
      previousStatus: { type: ['string', 'null'] },
      status: { enum: ['connected', 'disconnected', 'reconnecting', 'removed'] },
      source: { enum: ['registry', 'bridge', 'setup'] }
    }
  },
  'webhook.test': {
    type: 'object',
    required: ['endpointId', 'message', 'gatewayId'],
    properties: { gatewayId: { type: 'string' }, endpointId: { type: 'string' }, message: { type: 'string' } }
  }
};

const webhookEventSchemaName = (type) => `WebhookEvent_${type.replace(/\./g, '_')}`;

const components = () => ({
  securitySchemes: {
    bearerAuth: {
      type: 'http',
      scheme: 'bearer',
      description: 'Per-device token (awd_…) or operator key. Scopes: gateway:read, chat:write, agents:read, agents:execute, attachments:write, owner:manage.'
    }
  },
  headers: {
    RateLimit: {
      description: 'IETF RateLimit field (draft-8 shape): one `"<policy>"; r=<remaining>; t=<reset seconds>` member per applied policy.',
      schema: { type: 'string' }
    },
    'RateLimit-Policy': {
      description: 'IETF RateLimit-Policy field: one `"<policy>"; q=<quota>; w=<window seconds>; pk=:<partition key>:` member per applied policy.',
      schema: { type: 'string' }
    },
    'Retry-After': {
      description: 'Delay in seconds before retrying (RFC 9110 §10.2.3). Takes precedence over RateLimit.',
      required: true,
      schema: { type: 'integer', minimum: 0 }
    },
    'Awwal-Stream-Id': {
      description: 'Stream identifier (`str_` + 22 base64url characters).',
      schema: { type: 'string', pattern: '^str_[A-Za-z0-9_-]{22}$' }
    },
    'Awwal-Resume-Status': {
      description: 'Why the stream cannot be resumed; the client stops reconnecting and reconciles from history.',
      required: true,
      schema: { enum: ['complete', 'expired', 'gap', 'unknown'] }
    },
    'X-Request-Id': {
      description: 'Request correlation id (echoed when the client sends a valid one).',
      schema: { type: 'string' }
    }
  },
  parameters: {
    LastEventId: {
      name: 'Last-Event-ID',
      in: 'header',
      required: false,
      description: 'Resume a stream after `<streamId>:<seq>` (WHATWG SSE). The prompt is never re-submitted.',
      schema: { type: 'string', pattern: '^(str_[A-Za-z0-9_-]{22}):(\\d{1,9})$' }
    }
  },
  responses: {
    RateLimited: {
      description: 'Rate limited.',
      headers: {
        'Retry-After': ref('Retry-After', 'headers'),
        RateLimit: ref('RateLimit', 'headers'),
        'RateLimit-Policy': ref('RateLimit-Policy', 'headers')
      },
      content: { 'application/json': { schema: ref('RateLimitedResponse') } }
    },
    ServiceUnavailable: {
      description: 'Temporarily unavailable.',
      headers: { 'Retry-After': ref('Retry-After', 'headers') },
      content: { 'application/json': { schema: ref('ServiceUnavailableResponse') } }
    }
  },
  schemas: {
    ErrorResponse: {
      type: 'object',
      properties: {
        success: { const: false },
        error: { type: 'string', description: 'Human-readable message.' },
        code: { type: 'string', description: 'Machine-readable error code.' },
        requestId: { type: 'string' }
      },
      required: ['error'],
      additionalProperties: true
    },
    RateLimitedResponse: {
      type: 'object',
      required: ['success', 'error', 'code', 'retryAfterSeconds'],
      properties: {
        success: { const: false },
        error: { type: 'string' },
        code: { const: 'RATE_LIMITED' },
        policy: { enum: ['api', 'setup', 'chat-stream'] },
        retryAfterSeconds: { type: 'integer', minimum: 0 },
        requestId: { type: 'string' }
      }
    },
    ServiceUnavailableResponse: {
      type: 'object',
      required: ['retryAfterSeconds'],
      properties: {
        success: { const: false },
        error: { type: 'string' },
        code: { type: 'string' },
        retryAfterSeconds: { type: 'integer', minimum: 0 },
        requestId: { type: 'string' }
      },
      additionalProperties: true
    },
    SseEvent: {
      type: 'object',
      description: 'OAS 3.2 generic Server-Sent Event (§4.14.6.3). The first event of every stream carries only `retry`.',
      properties: {
        data: { type: 'string' },
        event: { type: 'string' },
        id: { type: 'string', description: '`<streamId>:<seq>`; seq starts at 1 and increases by 1.' },
        retry: { type: 'integer', minimum: 0 }
      }
    },
    AgentFrame: {
      oneOf: [ref('TextFrame'), ref('ThoughtFrame'), ref('UiFrame'), ref('ActionFrame')],
      discriminator: { propertyName: 'type', mapping: {
        TEXT_FRAME: '#/components/schemas/TextFrame',
        THOUGHT_FRAME: '#/components/schemas/ThoughtFrame',
        UI_FRAME: '#/components/schemas/UiFrame',
        ACTION_FRAME: '#/components/schemas/ActionFrame'
      } }
    },
    TextFrame: frameSchema('TEXT_FRAME', framePayload(['text'], { text: { type: 'string' }, runId: { type: 'string' } })),
    ThoughtFrame: frameSchema('THOUGHT_FRAME', framePayload(['state', 'activity'], {
      state: { type: 'string', description: 'RUNNING, SUCCESS, FAILED, CANCELLED, WAITING_APPROVAL, …' },
      activity: { type: 'string' },
      thought: { type: 'string' },
      category: { type: 'string', description: 'run, tool, approval, attachment, stream, plugin, …' },
      code: { type: 'string', description: 'For example STREAM_DETACHED, PLUGIN_REJECTED, AGENT_STREAM_FAILED.' },
      runId: { type: 'string' }
    })),
    UiFrame: frameSchema('UI_FRAME', framePayload(['cardId', 'schema'], {
      cardId: { type: 'string' },
      schema: { type: 'object', additionalProperties: true }
    })),
    ActionFrame: frameSchema('ACTION_FRAME', framePayload(['actionId', 'status'], {
      actionId: { type: 'string' },
      status: { type: 'string' },
      kind: { type: 'string', description: '`approval_request` for approvals.' }
    })),
    ChatStreamRequest: {
      type: 'object',
      properties: {
        prompt: { type: 'string' },
        agentId: { type: 'string', default: 'hermes' },
        sessionId: { type: 'string', default: 'default' },
        attachments: { type: 'array', items: { type: 'string' }, description: 'Attachment ids from POST /api/chat/attachments.' },
        clientRequestId: {
          type: 'string',
          pattern: '^[A-Za-z0-9._:-]{8,128}$',
          description: 'One UUIDv4 per user send, reused on retries; reuse with a different message returns 422.'
        }
      }
    },
    StreamStatus: {
      type: 'object',
      required: ['streamId', 'status', 'terminal'],
      properties: {
        streamId: { type: 'string' },
        status: { enum: ['streaming', 'detached', 'completed', 'failed', 'cancelled', 'interrupted', 'abandoned'] },
        terminal: { type: 'boolean' },
        outcome: { type: ['string', 'null'] },
        lastEventId: { type: ['string', 'null'] },
        firstRetainedEventId: { type: ['string', 'null'] },
        agentId: { type: 'string' },
        sessionId: { type: 'string' },
        runId: { type: ['string', 'null'] },
        clientRequestId: { type: ['string', 'null'] },
        subscribers: { type: 'integer', minimum: 0 },
        createdAt: { type: 'string', format: 'date-time' },
        updatedAt: { type: 'string', format: 'date-time' },
        finishedAt: { type: ['string', 'null'], format: 'date-time' },
        expiresAt: { type: ['string', 'null'], format: 'date-time' }
      }
    },
    RunStatus: looseObject('Agent run status proxied from the connected agent (secrets redacted).'),
    RuntimeCapabilities: {
      type: 'object',
      additionalProperties: true,
      properties: {
        streaming: { type: 'boolean' },
        runs: { type: 'boolean' },
        commands: { type: 'boolean' },
        approvals: { type: 'boolean' },
        sessions: { type: 'boolean' },
        rewind: { type: 'boolean', description: 'POST /api/agents/{agentId}/sessions/{sessionId}/rewind is supported (Hermes-native).' },
        attachments: {
          type: 'object',
          properties: { files: { type: 'boolean' }, images: { type: 'boolean' }, vision: { type: 'boolean' } }
        },
        source: { type: 'string' }
      }
    },
    Command: {
      type: 'object',
      required: ['name'],
      additionalProperties: true,
      properties: {
        name: { type: 'string' },
        description: { type: 'string' },
        args: { type: 'array', items: { type: 'object', additionalProperties: true } },
        scope: { type: 'array', items: { type: 'string' } }
      }
    },
    Agent: {
      type: 'object',
      required: ['agentId', 'name', 'type', 'status'],
      additionalProperties: true,
      properties: {
        agentId: { type: 'string' },
        name: { type: 'string' },
        avatarUrl: { type: 'string' },
        description: { type: 'string' },
        endpoint: { type: 'string' },
        type: { type: 'string' },
        status: { type: 'string' },
        capabilities: { type: 'array', items: { type: 'string' } },
        runtimeCapabilities: ref('RuntimeCapabilities'),
        commands: { type: 'array', items: ref('Command') },
        streamUrl: { type: 'string' },
        actionUrl: { type: 'string' },
        commandUrl: { type: 'string' },
        validatedAt: { type: 'string' }
      }
    },
    RewindRequest: {
      type: 'object',
      required: ['expectedLastUserMessageId', 'clientRequestId'],
      additionalProperties: false,
      properties: {
        turns: { const: 1, default: 1, description: 'Only the last turn can be rewound; omitted means 1.' },
        expectedLastUserMessageId: { type: 'string', minLength: 1, maxLength: 200, description: 'remoteMessageId of the phone\'s newest user row (precondition).' },
        clientRequestId: { type: 'string', pattern: '^[A-Za-z0-9._:-]{8,128}$', description: 'Idempotency key (10-minute replay window).' }
      }
    },
    RewindResult: {
      type: 'object',
      required: ['success', 'sessionId', 'rewoundTurns', 'prefill', 'notice'],
      properties: {
        success: { const: true },
        sessionId: { type: 'string', description: 'Canonical stored session id.' },
        rewoundTurns: { const: 1 },
        prefill: { type: 'string', description: 'Text of the removed user turn.' },
        notice: { type: 'string', description: 'Hermes undo notice.' }
      }
    },
    Session: {
      type: 'object',
      required: ['agentId', 'sessionId'],
      additionalProperties: true,
      properties: {
        agentId: { type: 'string' },
        sessionId: { type: 'string' },
        title: { type: 'string' },
        summary: { type: 'string' },
        status: { type: 'string' },
        messageCount: { type: 'integer' }
      }
    },
    WellKnownGateway: {
      type: 'object',
      properties: {
        gatewayId: { type: 'string' },
        apiVersion: { type: 'string' },
        pairing: { type: 'boolean' },
        localRecovery: { type: 'boolean' },
        cloudIssuer: { type: 'string' },
        healthUrl: { type: 'string' },
        readinessUrl: { type: 'string' }
      }
    },
    DeviceCredential: {
      type: 'object',
      properties: {
        gatewayId: { type: 'string' },
        gatewayUrl: { type: 'string' },
        deviceId: { type: 'string' },
        deviceToken: { type: 'string', description: 'Returned once.' },
        scopes: { type: 'array', items: { type: 'string' } },
        agentId: { type: 'string' },
        connectHermes: { type: 'boolean' }
      }
    },
    Device: {
      type: 'object',
      properties: {
        deviceId: { type: 'string' },
        label: { type: 'string' },
        accountId: { type: 'string' },
        scopes: { type: 'array', items: { type: 'string' } },
        createdAt: { type: 'integer' },
        lastSeenAt: { type: ['integer', 'null'] },
        revokedAt: { type: ['integer', 'null'] }
      }
    },
    Attachment: {
      type: 'object',
      properties: {
        attachmentId: { type: 'string' },
        clientAttachmentId: { type: 'string' },
        displayName: { type: 'string' },
        mimeType: { type: 'string' },
        sizeBytes: { type: 'integer' },
        status: { type: 'string' },
        capabilities: { type: 'array', items: { type: 'string' } }
      }
    },
    PairingToken: looseObject('Agent pairing token (the secret is only returned on creation).'),
    AuditEvent: {
      type: 'object',
      properties: {
        id: { type: 'string' },
        type: { type: 'string' },
        timestamp: { type: 'string', format: 'date-time' },
        actor: { type: 'string' },
        details: { type: 'object', additionalProperties: true }
      }
    },
    SystemStatus: {
      type: 'object',
      required: ['status', 'checkedAt', 'gateway', 'store', 'bridges', 'agents', 'streams', 'webhooks', 'plugins', 'rateLimits', 'devices'],
      properties: {
        status: { enum: ['ok', 'degraded', 'down'] },
        checkedAt: { type: 'string', format: 'date-time' },
        gateway: {
          type: 'object',
          properties: {
            gatewayId: { type: 'string' },
            version: { type: 'string' },
            packageVersion: { type: 'string' },
            apiVersion: { type: 'string' },
            nodeVersion: { type: 'string' },
            environment: { type: 'string' },
            startedAt: { type: 'string', format: 'date-time' },
            uptimeSeconds: { type: 'integer', minimum: 0 },
            draining: { type: 'boolean' },
            publicBaseUrl: { type: 'string', description: 'Empty string when unset.' }
          }
        },
        store: {
          type: 'object',
          properties: { kind: { type: 'string' }, healthy: { type: 'boolean' }, latencyMs: { type: 'integer' } }
        },
        bridges: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              id: { type: 'string' },
              type: { type: 'string' },
              enabled: { type: 'boolean' },
              basePath: { type: 'string' },
              transport: { enum: ['native-rpc', 'openai-compatible'] },
              healthy: { type: ['boolean', 'null'] },
              latencyMs: { type: ['integer', 'null'] },
              checkedAt: { type: ['string', 'null'], format: 'date-time' },
              cached: { type: 'boolean' },
              errorCode: { enum: [null, 'RPC_UNAVAILABLE', 'RPC_TIMEOUT', 'UPSTREAM_UNHEALTHY', 'UPSTREAM_UNREACHABLE', 'NOT_CONFIGURED'] }
            }
          }
        },
        agents: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              agentId: { type: 'string' },
              name: { type: 'string' },
              type: { type: 'string' },
              status: { type: 'string' },
              source: { enum: ['bridge', 'external', 'mock'] },
              capabilities: { type: 'array', items: { type: 'string' } }
            }
          }
        },
        streams: { type: 'object', additionalProperties: true },
        webhooks: {
          type: 'object',
          properties: {
            enabled: { type: 'boolean' },
            endpoints: { type: 'integer' },
            enabledEndpoints: { type: 'integer' },
            pendingDeliveries: { type: 'integer' },
            failedDeliveries24h: { type: 'integer' },
            lastDeliveryAt: { type: ['string', 'null'], format: 'date-time' }
          }
        },
        plugins: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              name: { type: 'string' },
              version: { type: 'string' },
              hooks: { type: 'array', items: { type: 'string' } },
              status: { const: 'loaded' },
              stats: { type: 'object', additionalProperties: true },
              metrics: { type: ['object', 'null'], additionalProperties: true }
            }
          }
        },
        rateLimits: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              name: { type: 'string' },
              limit: { type: 'integer' },
              windowSeconds: { type: 'integer' },
              partition: { enum: ['ip', 'principal'] }
            }
          }
        },
        devices: { type: 'object', properties: { active: { type: 'integer' } } }
      }
    },
    WebhookEventType: {
      type: 'object',
      properties: { type: { type: 'string' }, description: { type: 'string' } }
    },
    WebhookEndpoint: {
      type: 'object',
      description: 'Never contains secret material.',
      properties: {
        endpointId: { type: 'string' },
        url: { type: 'string', format: 'uri' },
        description: { type: 'string' },
        events: { type: 'array', items: { type: 'string' } },
        enabled: { type: 'boolean' },
        disabledReason: { type: ['string', 'null'], description: 'gone, consecutive_failures, manual or null.' },
        createdAt: { type: 'string', format: 'date-time' },
        updatedAt: { type: 'string', format: 'date-time' },
        secretRotatedAt: { type: ['string', 'null'], format: 'date-time' },
        stats: {
          type: 'object',
          properties: {
            lastDeliveryAt: { type: ['string', 'null'], format: 'date-time' },
            lastStatus: { enum: ['succeeded', 'failed', null] },
            consecutiveFailures: { type: 'integer', minimum: 0 }
          }
        }
      }
    },
    WebhookEndpointWithSecret: {
      type: 'object',
      required: ['endpoint', 'secret'],
      properties: {
        endpoint: ref('WebhookEndpoint'),
        secret: { type: 'string', pattern: '^whsec_', description: 'Shown only in this response.' }
      }
    },
    WebhookDelivery: {
      type: 'object',
      properties: {
        deliveryId: { type: 'string' },
        endpointId: { type: 'string' },
        messageId: { type: 'string' },
        eventType: { type: 'string' },
        status: { enum: ['pending', 'delivering', 'succeeded', 'failed', 'dropped'] },
        attemptCount: { type: 'integer' },
        attempts: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              attemptedAt: { type: 'string', format: 'date-time' },
              statusCode: { type: ['integer', 'null'] },
              durationMs: { type: ['integer', 'null'] },
              error: { enum: [null, 'DNS_BLOCKED', 'TIMEOUT', 'CONNECTION', 'TLS'] }
            }
          }
        },
        nextAttemptAt: { type: ['string', 'null'], format: 'date-time' },
        createdAt: { type: 'string', format: 'date-time' },
        payloadBytes: { type: 'integer' }
      }
    },
    WebhookRunData: {
      type: 'object',
      required: ['streamId', 'agentId', 'sessionId', 'status', 'gatewayId'],
      properties: {
        gatewayId: { type: 'string' },
        streamId: { type: 'string' },
        runId: { type: ['string', 'null'] },
        agentId: { type: 'string' },
        sessionId: { type: 'string' },
        status: { enum: ['completed', 'failed', 'cancelled'] },
        startedAt: { type: 'string', format: 'date-time' },
        finishedAt: { type: 'string', format: 'date-time' },
        durationMs: { type: 'integer' },
        frameCount: { type: 'integer' },
        errorCode: { type: 'string' }
      }
    },
    ...Object.fromEntries(WEBHOOK_EVENT_TYPES.map(({ type }) => [webhookEventSchemaName(type), {
      type: 'object',
      required: ['type', 'timestamp', 'data'],
      properties: {
        type: { const: type },
        timestamp: { type: 'string', format: 'date-time' },
        data: webhookDataSchemas[type]
      }
    }])),
    WebhookEvent: {
      oneOf: WEBHOOK_EVENT_TYPES.map(({ type }) => ref(webhookEventSchemaName(type))),
      discriminator: {
        propertyName: 'type',
        mapping: Object.fromEntries(WEBHOOK_EVENT_TYPES.map(({ type }) => [type, `#/components/schemas/${webhookEventSchemaName(type)}`]))
      }
    }
  }
});

const AGENT_ID = pathParam('agentId', 'Connected agent id.');
const SESSION_ID = pathParam('sessionId', 'Session id.');
const ENDPOINT_ID = pathParam('endpointId', 'Webhook endpoint id (`whe_…`).');
const PROXIED = (description) => json(looseObject(description));
const UNAVAILABLE = ref('ServiceUnavailable', 'responses');

const streamQuery = [
  queryParam('prompt', 'Prompt text (GET only; defaults to a demo prompt).'),
  queryParam('agentId', 'Agent id (default hermes).'),
  queryParam('sessionId', 'Session id (default `default`).'),
  queryParam('clientRequestId', 'Idempotency id; see ChatStreamRequest.', { type: 'string', pattern: '^[A-Za-z0-9._:-]{8,128}$' }),
  ref('LastEventId', 'parameters')
];

const streamResponses = {
  200: {
    description: 'SSE stream: `retry:` first, then one `id: <streamId>:<seq>` + `data: <AgentFrame JSON>` event per frame, `: keepalive` comments every 5 s.',
    headers: {
      'Awwal-Stream-Id': ref('Awwal-Stream-Id', 'headers'),
      'X-Request-Id': ref('X-Request-Id', 'headers'),
      RateLimit: ref('RateLimit', 'headers'),
      'RateLimit-Policy': ref('RateLimit-Policy', 'headers')
    },
    content: {
      'text/event-stream': {
        itemSchema: {
          $ref: '#/components/schemas/SseEvent',
          properties: {
            data: { contentMediaType: 'application/json', contentSchema: ref('AgentFrame') }
          }
        }
      }
    }
  },
  204: {
    description: 'Stop reconnecting (WHATWG SSE) and reconcile from run status / history.',
    headers: { 'Awwal-Resume-Status': ref('Awwal-Resume-Status', 'headers') }
  },
  400: error('LAST_EVENT_ID_INVALID or CLIENT_REQUEST_ID_INVALID.'),
  409: error('STREAM_SUBSCRIBERS_EXCEEDED (more than 3 concurrent readers).'),
  422: error('CLIENT_REQUEST_ID_CONFLICT: the id was already used for a different message (non-retryable).')
};

const paths = () => ({
  '/.well-known/awwal-gateway': {
    get: op({ id: 'getGatewayIdentity', summary: 'Gateway identity and pairing capability', scope: 'none', tags: ['setup'], publicRoute: true, extraErrors: false, responses: { 200: json(ref('WellKnownGateway')) } })
  },
  '/healthz': {
    get: op({ id: 'getLiveness', summary: 'Liveness probe', scope: 'none', tags: ['health'], publicRoute: true, extraErrors: false, responses: { 200: json({ type: 'object', properties: { status: { const: 'ok' }, service: { type: 'string' } } }) } })
  },
  '/readyz': {
    get: op({ id: 'getReadiness', summary: 'Readiness probe (store and enabled bridges)', scope: 'none', tags: ['health'], publicRoute: true, extraErrors: false, responses: {
      200: json({ type: 'object', properties: { status: { const: 'ready' }, checks: { type: 'object', additionalProperties: { type: 'boolean' } } } }),
      503: UNAVAILABLE
    } })
  },
  '/api/setup/exchange': {
    post: op({ id: 'exchangePairingGrant', summary: 'Exchange a 60-second signed cloud grant for a device credential', scope: 'none', tags: ['setup'], publicRoute: true,
      requestBody: jsonBody({ type: 'object', required: ['grant'], properties: { grant: { type: 'string' }, label: { type: 'string' } } }),
      responses: { 201: json(ref('DeviceCredential'), 'Created'), 400: error('Grant rejected.'), 403: error('Grant owner mismatch.'), 409: error('Grant already used.'), 503: UNAVAILABLE } })
  },
  '/api/setup/local-exchange': {
    post: op({ id: 'exchangeLocalRecoveryCode', summary: 'Cloud-independent recovery with a five-minute local code', scope: 'none', tags: ['setup'], publicRoute: true,
      requestBody: jsonBody({ type: 'object', required: ['code'], properties: { code: { type: 'string' }, deviceId: { type: 'string', format: 'uuid' }, label: { type: 'string' } } }),
      responses: { 201: json(ref('DeviceCredential'), 'Created'), 400: error('Invalid deviceId.'), 404: error('Code invalid or expired.') } })
  },
  '/api/setup/migrate-device': {
    post: op({ id: 'migrateDevice', summary: 'Replace a legacy phone key with a device credential', scope: 'operator', tags: ['setup'],
      requestBody: jsonBody({ type: 'object', properties: { deviceId: { type: 'string', format: 'uuid' }, label: { type: 'string' } } }, false),
      responses: { 201: json(ref('DeviceCredential'), 'Created'), 400: error('Invalid deviceId.') } })
  },
  '/api/setup/discover': {
    get: op({ id: 'discoverGateway', summary: 'Gateway and agent health', scope: 'gateway:read', tags: ['setup'], responses: { 200: PROXIED('Discovery document.') } })
  },
  '/api/setup/connect-hermes': {
    post: op({ id: 'connectHermes', summary: 'Register Hermes through the gateway bridge', scope: 'owner:manage', tags: ['setup'],
      responses: { 200: PROXIED('Already connected.'), 201: PROXIED('Connected.'), 400: error('Bridge not enabled or connection failed.'), 503: UNAVAILABLE } })
  },
  '/api/chat/stream': {
    get: op({ id: 'streamChatGet', summary: 'SSE chat stream (query parameters)', scope: 'chat:write', tags: ['chat'], parameters: streamQuery, responses: streamResponses }),
    post: op({ id: 'streamChatPost', summary: 'SSE chat stream', scope: 'chat:write', tags: ['chat'], parameters: [ref('LastEventId', 'parameters')],
      requestBody: jsonBody(ref('ChatStreamRequest')), responses: streamResponses })
  },
  '/api/chat/streams/{streamId}': {
    get: op({ id: 'getChatStream', summary: 'Inspect a resumable stream', scope: 'chat:write', tags: ['chat'], parameters: [pathParam('streamId', 'Stream id.')],
      responses: { 200: json(ref('StreamStatus')), 404: error('Unknown stream or another principal.') } })
  },
  '/api/chat/runs/{runId}': {
    get: op({ id: 'getChatRun', summary: 'Poll a run status after a dropped stream', scope: 'chat:write', tags: ['chat'],
      parameters: [pathParam('runId', 'Upstream run id.'), queryParam('agentId', 'Agent id (default hermes).')],
      responses: { 200: json(ref('RunStatus')), 400: error('Invalid run id.'), 404: error('Agent or run not found.'), 502: error('Run status unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/chat/attachments': {
    post: op({ id: 'uploadAttachment', summary: 'Upload a capability-gated attachment', scope: 'attachments:write', tags: ['chat'],
      parameters: [queryParam('agentId', 'Agent id.'), queryParam('sessionId', 'Session id.'), queryParam('clientAttachmentId', 'Client id.'), queryParam('displayName', 'File name.')],
      requestBody: { required: true, content: { 'application/octet-stream': { schema: { type: 'string', contentMediaType: 'application/octet-stream' } } } },
      responses: { 201: json(ref('Attachment'), 'Created'), 400: error('Missing fields.'), 404: error('Agent not found.'), 413: error('Too large.'), 415: error('Unsupported type.') } })
  },
  '/api/chat/attachments/{attachmentId}': {
    delete: op({ id: 'deleteAttachment', summary: 'Delete an upload reference', scope: 'attachments:write', tags: ['chat'], parameters: [pathParam('attachmentId', 'Attachment id.')],
      responses: { 200: json({ type: 'object', properties: { success: { type: 'boolean' } } }), 404: error('Not found.') } })
  },
  '/api/chat/action': {
    post: op({ id: 'postChatAction', summary: 'Route an SDUI/runtime action', scope: 'chat:write', tags: ['chat'],
      requestBody: jsonBody({ type: 'object', required: ['action'], properties: { agentId: { type: 'string' }, sessionId: { type: 'string' }, action: { type: 'string', maxLength: 128 }, payload: { type: 'object', additionalProperties: true } } }),
      responses: { 200: PROXIED('Agent action result.'), 400: error('Invalid action.'), 404: error('Agent not found.'), 501: error('Unsupported.'), 502: error('Upstream rejected.'), 503: UNAVAILABLE } })
  },
  '/api/agents': {
    get: op({ id: 'listAgents', summary: 'List connected agents', scope: 'agents:read', tags: ['agents'], responses: { 200: json({ type: 'object', properties: { agents: { type: 'array', items: ref('Agent') } } }) } })
  },
  '/api/agents/{agentId}/capabilities': {
    get: op({ id: 'getAgentCapabilities', summary: 'Agent capabilities', scope: 'agents:read', tags: ['agents'], parameters: [AGENT_ID],
      responses: { 200: json({ type: 'object', properties: { agentId: { type: 'string' }, capabilities: { type: 'array', items: { type: 'string' } }, runtimeCapabilities: ref('RuntimeCapabilities'), status: { type: 'string' }, type: { type: 'string' } } }), 404: error('Agent not found.') } })
  },
  '/api/agents/{agentId}/sessions': {
    get: op({ id: 'listAgentSessions', summary: 'List native stored sessions', scope: 'agents:read', tags: ['agents'], parameters: [AGENT_ID],
      responses: { 200: json({ type: 'object', properties: { sessions: { type: 'array', items: ref('Session') } } }) } }),
    post: op({ id: 'createAgentSession', summary: 'Create a native session', scope: 'agents:execute', tags: ['agents'], parameters: [AGENT_ID],
      requestBody: jsonBody({ type: 'object', properties: { title: { type: 'string' } } }, false),
      responses: { 201: PROXIED('Created session.'), 404: error('Agent not found.'), 502: error('Unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/agents/{agentId}/sessions/{sessionId}/activate': {
    post: op({ id: 'activateAgentSession', summary: 'Activate a stored session', scope: 'agents:execute', tags: ['agents'], parameters: [AGENT_ID, SESSION_ID],
      responses: { 200: PROXIED('Activated session.'), 404: error('Not found.'), 502: error('Unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/agents/{agentId}/sessions/{sessionId}/rewind': {
    post: op({ id: 'rewindAgentSession', summary: 'Rewind the last turn (edit / regenerate)', scope: 'agents:execute', tags: ['agents'], parameters: [AGENT_ID, SESSION_ID],
      requestBody: jsonBody(ref('RewindRequest')),
      responses: {
        200: json(ref('RewindResult'), 'Rewound; the phone truncates its copy and resends.'),
        400: error('INVALID_REQUEST or INVALID_TURNS.'),
        404: error('AGENT_NOT_FOUND or SESSION_NOT_FOUND.'),
        409: error('SESSION_BUSY, TRANSCRIPT_DIVERGED or NOTHING_TO_UNDO.'),
        501: error('REWIND_UNSUPPORTED: the agent cannot rewind history.'),
        502: error('REWIND_FAILED: nothing is known to have changed.'),
        503: UNAVAILABLE
      } })
  },
  '/api/agents/{agentId}/sessions/{sessionId}/messages': {
    get: op({ id: 'listAgentSessionMessages', summary: 'Page native session history', scope: 'agents:read', tags: ['agents'],
      parameters: [AGENT_ID, SESSION_ID, queryParam('offset', 'Offset.', { type: 'integer', minimum: 0 }), queryParam('limit', 'Page size 1-200.', { type: 'integer', minimum: 1, maximum: 200 })],
      responses: { 200: PROXIED('Session messages.'), 404: error('Not found.'), 502: error('Unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/agents/{agentId}/commands': {
    get: op({ id: 'listAgentCommands', summary: 'Live mobile-safe command catalog', scope: 'agents:read', tags: ['agents'], parameters: [AGENT_ID],
      responses: { 200: json({ type: 'object', properties: { agentId: { type: 'string' }, commands: { type: 'array', items: ref('Command') }, warning: { type: 'string' } } }), 404: error('Agent not found.'), 501: error('Unsupported.'), 502: error('Unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/agents/{agentId}/commands/complete': {
    get: op({ id: 'completeAgentCommand', summary: 'Complete live slash commands', scope: 'agents:read', tags: ['agents'],
      parameters: [AGENT_ID, queryParam('text', 'Partial command text.'), queryParam('sessionId', 'Session id.')],
      responses: { 200: PROXIED('Completions.'), 404: error('Agent not found.'), 502: error('Unavailable.'), 503: UNAVAILABLE } })
  },
  '/api/agents/{agentId}/commands/execute': {
    post: op({ id: 'executeAgentCommand', summary: 'Execute a slash command', scope: 'agents:execute', tags: ['agents'], parameters: [AGENT_ID],
      requestBody: jsonBody({ type: 'object', required: ['command'], properties: { command: { type: 'string' }, rawText: { type: 'string' }, sessionId: { type: 'string' }, args: { type: 'object', additionalProperties: true } } }),
      responses: { 200: PROXIED('Command result.'), 400: error('Command required.'), 404: error('Agent not found.'), 422: error('PLUGIN_REJECTED: a gateway policy plugin blocked the command.'), 501: error('Unsupported.'), 502: error('Unreachable.'), 503: UNAVAILABLE } })
  },
  '/api/devices': {
    get: op({ id: 'listDevices', summary: 'List active phones', scope: 'owner:manage', tags: ['owner'], responses: { 200: json({ type: 'object', properties: { devices: { type: 'array', items: ref('Device') } } }) } })
  },
  '/api/devices/{deviceId}': {
    delete: op({ id: 'revokeDevice', summary: 'Revoke a phone', scope: 'owner:manage', tags: ['owner'], parameters: [pathParam('deviceId', 'Device id.')],
      responses: { 200: json({ type: 'object', properties: { success: { type: 'boolean' } } }), 404: error('Device not found.') } })
  },
  '/api/vault/pairing-tokens': {
    get: op({ id: 'listPairingTokens', summary: 'List agent pairing tokens', scope: 'owner:manage', tags: ['owner'], responses: { 200: PROXIED('Pairing tokens (no secrets).') } }),
    post: op({ id: 'createPairingToken', summary: 'Create an agent pairing token', scope: 'owner:manage', tags: ['owner'],
      requestBody: jsonBody(looseObject('Token label, agent type and capabilities.'), false),
      responses: { 201: json(ref('PairingToken'), 'Created (secret shown once).'), 400: error('Invalid request.') } })
  },
  // The Android vault screen edits and re-issues pairing tokens through these two routes.
  '/api/vault/pairing-tokens/{tokenId}': {
    patch: op({ id: 'updatePairingToken', summary: 'Update a pairing token label, agent type or capabilities', scope: 'owner:manage', tags: ['owner'],
      parameters: [pathParam('tokenId', 'Pairing token id.')],
      requestBody: jsonBody(looseObject('Optional label, agentType and capabilities.'), false),
      responses: { 200: json({ type: 'object', properties: { success: { const: true }, token: ref('PairingToken') } }), 404: error('Pairing token not found.') } })
  },
  '/api/vault/pairing-tokens/{tokenId}/regenerate': {
    post: op({ id: 'regeneratePairingToken', summary: 'Issue a new pairing secret (shown once) and reset the claim', scope: 'owner:manage', tags: ['owner'],
      parameters: [pathParam('tokenId', 'Pairing token id.')],
      responses: { 200: json({ type: 'object', properties: { success: { const: true }, token: ref('PairingToken') } }), 404: error('Pairing token not found.') } })
  },
  '/api/audit/events': {
    get: op({ id: 'listAuditEvents', summary: 'Recent audit events', scope: 'owner:manage', tags: ['owner'],
      parameters: [queryParam('limit', 'Page size 1-250.', { type: 'integer', minimum: 1, maximum: 250 })],
      responses: { 200: json({ type: 'object', properties: { events: { type: 'array', items: ref('AuditEvent') } } }) } })
  },
  '/api/system/status': {
    get: op({ id: 'getSystemStatus', summary: 'Diagnostic system status (always 200, even when degraded)', scope: 'gateway:read', tags: ['system'], responses: { 200: json(ref('SystemStatus')) } })
  },
  '/api/openapi.json': {
    get: op({ id: 'getOpenApiDocument', summary: 'This OpenAPI 3.2 document', scope: 'gateway:read', tags: ['system'], responses: { 200: json({ type: 'object', additionalProperties: true }) } })
  },
  '/api/webhooks/event-types': {
    get: op({ id: 'listWebhookEventTypes', summary: 'Webhook event catalog', scope: 'owner:manage', tags: ['webhooks'],
      responses: { 200: json({ type: 'object', properties: { eventTypes: { type: 'array', items: ref('WebhookEventType') } } }), 503: UNAVAILABLE } })
  },
  '/api/webhooks/endpoints': {
    get: op({ id: 'listWebhookEndpoints', summary: 'List webhook endpoints', scope: 'owner:manage', tags: ['webhooks'],
      responses: { 200: json({ type: 'object', properties: { endpoints: { type: 'array', items: ref('WebhookEndpoint') } } }), 503: UNAVAILABLE } }),
    post: op({ id: 'createWebhookEndpoint', summary: 'Register a webhook endpoint (secret returned once)', scope: 'owner:manage', tags: ['webhooks'],
      requestBody: jsonBody({ type: 'object', required: ['url', 'events'], properties: { url: { type: 'string', format: 'uri', maxLength: 2048 }, description: { type: 'string', maxLength: 200 }, events: { type: 'array', minItems: 1, maxItems: 16, items: { type: 'string' } } } }),
      responses: { 201: json(ref('WebhookEndpointWithSecret'), 'Created'), 400: error('WEBHOOK_URL_INVALID or WEBHOOK_EVENTS_INVALID.'), 409: error('WEBHOOK_ENDPOINT_LIMIT.'), 503: UNAVAILABLE } })
  },
  '/api/webhooks/endpoints/{endpointId}': {
    get: op({ id: 'getWebhookEndpoint', summary: 'Get a webhook endpoint', scope: 'owner:manage', tags: ['webhooks'], parameters: [ENDPOINT_ID],
      responses: { 200: json({ type: 'object', properties: { endpoint: ref('WebhookEndpoint') } }), 404: error('Not found.'), 503: UNAVAILABLE } }),
    patch: op({ id: 'updateWebhookEndpoint', summary: 'Update description, events or enabled (URL is immutable)', scope: 'owner:manage', tags: ['webhooks'], parameters: [ENDPOINT_ID],
      requestBody: jsonBody({ type: 'object', properties: { description: { type: 'string', maxLength: 200 }, events: { type: 'array', items: { type: 'string' } }, enabled: { type: 'boolean' } } }),
      responses: { 200: json({ type: 'object', properties: { endpoint: ref('WebhookEndpoint') } }), 400: error('Invalid change.'), 404: error('Not found.'), 503: UNAVAILABLE } }),
    delete: op({ id: 'deleteWebhookEndpoint', summary: 'Delete a webhook endpoint and drop pending deliveries', scope: 'owner:manage', tags: ['webhooks'], parameters: [ENDPOINT_ID],
      responses: { 200: json({ type: 'object', properties: { success: { const: true } } }), 404: error('Not found.'), 503: UNAVAILABLE } })
  },
  '/api/webhooks/endpoints/{endpointId}/rotate-secret': {
    post: op({ id: 'rotateWebhookSecret', summary: 'Rotate the signing secret (old secret keeps signing for 24 h)', scope: 'owner:manage', tags: ['webhooks'], parameters: [ENDPOINT_ID],
      responses: { 200: json(ref('WebhookEndpointWithSecret')), 404: error('Not found.'), 503: UNAVAILABLE } })
  },
  '/api/webhooks/endpoints/{endpointId}/test': {
    post: op({ id: 'sendWebhookTest', summary: 'Queue a webhook.test event', scope: 'owner:manage', tags: ['webhooks'], parameters: [ENDPOINT_ID],
      responses: { 202: json({ type: 'object', properties: { deliveryId: { type: 'string' }, messageId: { type: 'string' } } }, 'Accepted'), 404: error('Not found.'), 409: error('WEBHOOK_ENDPOINT_DISABLED.'), 503: UNAVAILABLE } })
  },
  '/api/webhooks/endpoints/{endpointId}/deliveries': {
    get: op({ id: 'listWebhookDeliveries', summary: 'Recent deliveries, newest first', scope: 'owner:manage', tags: ['webhooks'],
      parameters: [ENDPOINT_ID, queryParam('limit', 'Page size 1-50.', { type: 'integer', minimum: 1, maximum: 50 })],
      responses: { 200: json({ type: 'object', properties: { deliveries: { type: 'array', items: ref('WebhookDelivery') } } }), 404: error('Not found.'), 503: UNAVAILABLE } })
  },
  '/api/webhooks/deliveries/{deliveryId}/retry': {
    post: op({ id: 'retryWebhookDelivery', summary: 'Retry a failed delivery', scope: 'owner:manage', tags: ['webhooks'], parameters: [pathParam('deliveryId', 'Delivery id (`whd_…`).')],
      responses: { 202: json({ type: 'object', properties: { deliveryId: { type: 'string' } } }, 'Accepted'), 404: error('Not found.'), 409: error('WEBHOOK_DELIVERY_NOT_RETRYABLE.'), 503: UNAVAILABLE } })
  }
});

const webhookHeaders = [
  { name: 'webhook-id', in: 'header', required: true, description: 'Message id, identical across retries (`msg_…`).', schema: { type: 'string' } },
  { name: 'webhook-timestamp', in: 'header', required: true, description: 'Unix seconds of this attempt.', schema: { type: 'string', pattern: '^\\d+$' } },
  { name: 'webhook-signature', in: 'header', required: true, description: 'Space-separated `v1,<base64 HMAC-SHA256>` entries (Standard Webhooks).', schema: { type: 'string' } }
];

const webhooks = () => Object.fromEntries(WEBHOOK_EVENT_TYPES.map(({ type, description }) => [type, {
  post: {
    operationId: `webhook_${type.replace(/\./g, '_')}`,
    summary: description,
    tags: ['webhooks'],
    'x-awwal-scope': 'receiver',
    security: [],
    parameters: webhookHeaders,
    requestBody: { required: true, content: { 'application/json': { schema: ref(webhookEventSchemaName(type)) } } },
    responses: {
      200: { description: 'Any 2xx acknowledges the delivery.' },
      410: { description: 'Gone: the gateway disables the endpoint.' }
    }
  }
}]));

/** Static document; `serverUrl` is PUBLIC_GATEWAY_BASE_URL or the request origin. */
export function buildOpenApiDocument({ serverUrl = '', gatewayVersion = 'unknown' } = {}) {
  return {
    openapi: OPENAPI_VERSION,
    info: {
      title: 'Awwal Gateway API',
      version: API_VERSION,
      description: `Phone contract, owner automation and diagnostics for the Awwal Gateway (build ${gatewayVersion}). ` +
        'Every 429 and 503 carries Retry-After. Chat streams are resumable Server-Sent Events.'
    },
    servers: serverUrl ? [{ url: serverUrl }] : [],
    security: [{ bearerAuth: [] }],
    tags: [
      { name: 'setup' }, { name: 'health' }, { name: 'chat' }, { name: 'agents' },
      { name: 'owner' }, { name: 'system' }, { name: 'webhooks' }
    ],
    paths: paths(),
    webhooks: webhooks(),
    components: components()
  };
}

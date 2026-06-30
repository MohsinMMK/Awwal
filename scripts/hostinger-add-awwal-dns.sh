#!/usr/bin/env bash
set -euo pipefail

# Add awwal.khanect.com → VPS A record via Docker MCP Hostinger gateway.
# Requires: Docker Desktop MCP gateway running with hostinger-mcp-server + API token.
#
# Usage:
#   ./scripts/hostinger-add-awwal-dns.sh
#   DOMAIN=khanect.com SUBDOMAIN=awwal VPS_IP=194.164.149.3 ./scripts/hostinger-add-awwal-dns.sh

DOMAIN="${DOMAIN:-khanect.com}"
SUBDOMAIN="${SUBDOMAIN:-awwal}"
VPS_IP="${VPS_IP:-194.164.149.3}"
GATEWAY_PORT="${MCP_GATEWAY_PORT:-8810}"

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
TMP_LOG="$(mktemp)"
cleanup() { rm -f "$TMP_LOG"; }
trap cleanup EXIT

if curl -sf "http://127.0.0.1:${GATEWAY_PORT}/mcp" -o /dev/null 2>&1 || nc -z 127.0.0.1 "$GATEWAY_PORT" 2>/dev/null; then
  echo "Reusing MCP gateway already listening on port ${GATEWAY_PORT}"
  STARTED_GATEWAY=0
  GATEWAY_PID=""
  echo "Start gateway manually to read bearer token if needed:"
  echo "  docker mcp gateway run --profile servers --port ${GATEWAY_PORT} --transport streaming"
  TOKEN="${MCP_GATEWAY_TOKEN:-}"
else
  echo "Starting Docker MCP gateway on port ${GATEWAY_PORT}..."
  docker mcp gateway run --profile servers --port "$GATEWAY_PORT" --transport streaming >"$TMP_LOG" 2>&1 &
  GATEWAY_PID=$!
  for _ in $(seq 1 30); do
    if grep -q "Gateway URL" "$TMP_LOG" 2>/dev/null; then break; fi
    sleep 1
  done
  if ! grep -q "Gateway URL" "$TMP_LOG"; then
    echo "Failed to start MCP gateway. Log:"
    cat "$TMP_LOG"
    kill "$GATEWAY_PID" 2>/dev/null || true
    exit 1
  fi
  STARTED_GATEWAY=1
  TOKEN="$(grep 'Use Bearer token' "$TMP_LOG" | tail -1 | awk '{print $NF}')"
fi

if [[ -z "${TOKEN:-}" ]]; then
  TOKEN="${MCP_GATEWAY_TOKEN:-}"
fi
if [[ -z "$TOKEN" ]]; then
  echo "Could not read MCP gateway bearer token. Start gateway manually:"
  echo "  docker mcp gateway run --profile servers --port ${GATEWAY_PORT} --transport streaming"
  exit 1
fi

MCP_URL="http://127.0.0.1:${GATEWAY_PORT}/mcp"
mcp_post() {
  local payload="$1"
  curl -s -X POST "$MCP_URL" \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Accept: application/json, text/event-stream" \
    ${MCP_SESSION_ID:+-H "mcp-session-id: ${MCP_SESSION_ID}"} \
    -d "$payload"
}

INIT_HEADERS="$(curl -si -X POST "$MCP_URL" \
  -H "Authorization: Bearer ${TOKEN}" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{},"clientInfo":{"name":"awwal-dns","version":"1.0"}}}')"
MCP_SESSION_ID="$(echo "$INIT_HEADERS" | tr -d '\r' | grep -i '^mcp-session-id:' | awk '{print $2}')"

mcp_post '{"jsonrpc":"2.0","method":"notifications/initialized","params":{}}' >/dev/null

ZONE_JSON=$(python3 - <<PY
import json
print(json.dumps({
  "domain": "${DOMAIN}",
  "zone": [{
    "name": "${SUBDOMAIN}",
    "type": "A",
    "ttl": 300,
    "records": [{"content": "${VPS_IP}"}]
  }],
  "overwrite": False
}))
PY
)

echo "Validating DNS for ${SUBDOMAIN}.${DOMAIN} → ${VPS_IP}..."
VALIDATE_RESP="$(mcp_post "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"DNS_validateDNSRecordsV1\",\"arguments\":${ZONE_JSON}}}")"
echo "$VALIDATE_RESP" | sed -n 's/^data: //p' | tail -1

echo "Updating DNS..."
UPDATE_RESP="$(mcp_post "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"DNS_updateDNSRecordsV1\",\"arguments\":${ZONE_JSON}}}")"
echo "$UPDATE_RESP" | sed -n 's/^data: //p' | tail -1

if [[ "$STARTED_GATEWAY" == "1" && -n "${GATEWAY_PID}" ]]; then
  kill "$GATEWAY_PID" 2>/dev/null || true
fi

echo "Done. Verify: dig +short ${SUBDOMAIN}.${DOMAIN}"
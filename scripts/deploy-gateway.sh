#!/usr/bin/env bash
set -euo pipefail

# Sync gateway-orchestrator to a VPS and restart the systemd service.
# Usage:
#   DEPLOY_HOST=user@your-vps ./scripts/deploy-gateway.sh

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DEPLOY_HOST="${DEPLOY_HOST:-}"
REMOTE_DIR="${REMOTE_DIR:-/opt/awwal/gateway-orchestrator}"
SERVICE_NAME="${SERVICE_NAME:-awwal-gateway}"

if [[ -z "$DEPLOY_HOST" ]]; then
  echo "Set DEPLOY_HOST=user@your-vps before running."
  exit 1
fi

echo "Syncing gateway to ${DEPLOY_HOST}:${REMOTE_DIR}"
rsync -az --delete \
  --exclude node_modules \
  --exclude .awwal-gateway-store.json \
  "${ROOT_DIR}/gateway-orchestrator/" "${DEPLOY_HOST}:${REMOTE_DIR}/"

echo "Installing production dependencies"
ssh "$DEPLOY_HOST" "cd '${REMOTE_DIR}' && npm ci --omit=dev"

echo "Restarting ${SERVICE_NAME}"
ssh "$DEPLOY_HOST" "sudo systemctl restart '${SERVICE_NAME}' && sudo systemctl --no-pager --full status '${SERVICE_NAME}'"

echo "Deploy complete."
#!/usr/bin/env bash
set -euo pipefail

# Bootstrap Awwal gateway on Khanect Hostinger VPS.
#
# Prerequisites:
#   - SSH access: DEPLOY_HOST=root@194.164.149.3 (or ubuntu@...)
#   - DNS: awwal.khanect.com → 194.164.149.3 (run ./scripts/hostinger-add-awwal-dns.sh)
#   - Hermes listening on VPS loopback :8642 (see deploy/hermes-gateway.service)
#
# Usage:
#   DEPLOY_HOST=root@194.164.149.3 ./scripts/bootstrap-khanect-vps.sh
#   DEPLOY_HOST=root@194.164.149.3 SKIP_DNS=1 ./scripts/bootstrap-khanect-vps.sh

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DEPLOY_HOST="${DEPLOY_HOST:-root@194.164.149.3}"
REMOTE_DIR="${REMOTE_DIR:-/opt/awwal/gateway-orchestrator}"
DOMAIN="${DOMAIN:-awwal.khanect.com}"
VPS_IP="${VPS_IP:-194.164.149.3}"
SSH_IDENTITY="${SSH_IDENTITY:-${HOME}/.ssh/codex-hostinger-admin}"
SSH_OPTS=(-o StrictHostKeyChecking=accept-new)
if [[ -f "${SSH_IDENTITY}" ]]; then
  SSH_OPTS+=(-i "${SSH_IDENTITY}")
  export RSYNC_RSH="ssh ${SSH_OPTS[*]}"
fi
ssh_cmd() { ssh "${SSH_OPTS[@]}" "$@"; }

if [[ "${SKIP_DNS:-0}" != "1" ]]; then
  echo "==> Ensuring DNS ${DOMAIN} → ${VPS_IP}"
  if [[ -x "${ROOT_DIR}/scripts/hostinger-add-awwal-dns.sh" ]]; then
    DOMAIN=khanect.com SUBDOMAIN=awwal VPS_IP="$VPS_IP" "${ROOT_DIR}/scripts/hostinger-add-awwal-dns.sh" || {
      echo "WARN: DNS update via MCP failed — add A record manually in hPanel if needed."
    }
  fi
fi

echo "==> Syncing gateway-orchestrator to ${DEPLOY_HOST}:${REMOTE_DIR}"
ssh_cmd "$DEPLOY_HOST" "sudo mkdir -p /opt/awwal /etc/awwal /var/lib/awwal && sudo chown -R \$(whoami):\$(whoami) /opt/awwal /var/lib/awwal 2>/dev/null || true"
rsync -az --delete \
  --exclude node_modules \
  --exclude .awwal-gateway-store.json \
  "${ROOT_DIR}/gateway-orchestrator/" "${DEPLOY_HOST}:${REMOTE_DIR}/"
rsync -az "${ROOT_DIR}/deploy/" "${DEPLOY_HOST}:/opt/awwal/deploy/"

echo "==> Remote bootstrap (Node, nginx, systemd, secrets)"
ssh_cmd "$DEPLOY_HOST" bash -s <<REMOTE
set -euo pipefail
DOMAIN="${DOMAIN}"
REMOTE_DIR="${REMOTE_DIR}"

if ! command -v node >/dev/null 2>&1 || [[ "\$(node -v | sed 's/v//' | cut -d. -f1)" -lt 20 ]]; then
  echo "Installing Node.js 20..."
  curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash -
  sudo apt-get install -y nodejs
fi

for pkg in nginx certbot python3-certbot-nginx rsync curl; do
  if ! dpkg -s "\$pkg" >/dev/null 2>&1; then
    sudo apt-get update
    sudo apt-get install -y "\$pkg"
    break
  fi
done

if ! id awwal >/dev/null 2>&1; then
  sudo useradd --system --home /opt/awwal --shell /usr/sbin/nologin awwal || true
fi
sudo mkdir -p /opt/awwal /etc/awwal /var/lib/awwal
sudo chown -R awwal:awwal /opt/awwal /var/lib/awwal

if [[ ! -f /etc/awwal/gateway.env ]]; then
  GATEWAY_API_KEY=\$(openssl rand -hex 32)
  HERMES_BRIDGE_KEY=\$(openssl rand -hex 24)
  sudo tee /etc/awwal/gateway.env >/dev/null <<ENV
NODE_ENV=production
PORT=3000
TRUST_PROXY=1
GATEWAY_API_KEY=\${GATEWAY_API_KEY}
PUBLIC_GATEWAY_BASE_URL=https://\${DOMAIN}
HERMES_ALLOWED_ORIGINS=https://\${DOMAIN}
ENABLE_MOCK_AGENTS=false
ENABLE_DEV_SEED=false
ENABLE_BRIDGE_SEED=true
HERMES_REQUEST_TIMEOUT_MS=120000
HERMES_BRIDGE_ENABLED=true
HERMES_BRIDGE_KEY=\${HERMES_BRIDGE_KEY}
HERMES_UPSTREAM_URL=http://127.0.0.1:8642
HERMES_UPSTREAM_KEY=REPLACE_WITH_HERMES_UPSTREAM_KEY
HERMES_BRIDGE_BASE_PATH=/agents/hermes
OPENCLAW_BRIDGE_ENABLED=false
AWWAL_GATEWAY_DATA_FILE=/var/lib/awwal/gateway-store.json
ENV
  sudo chmod 600 /etc/awwal/gateway.env
  echo "Created /etc/awwal/gateway.env with generated GATEWAY_API_KEY and HERMES_BRIDGE_KEY"
  echo ">>> EDIT HERMES_UPSTREAM_KEY on VPS: sudo nano /etc/awwal/gateway.env"
else
  echo "Keeping existing /etc/awwal/gateway.env"
fi

sudo cp /opt/awwal/deploy/awwal-gateway.service /etc/systemd/system/awwal-gateway.service
sudo systemctl daemon-reload
sudo systemctl enable awwal-gateway

cd "\${REMOTE_DIR}"
npm ci --omit=dev
sudo systemctl restart awwal-gateway
sudo systemctl --no-pager --full status awwal-gateway || true

if [[ ! -f /etc/letsencrypt/live/\${DOMAIN}/fullchain.pem ]]; then
  echo "Installing temporary HTTP-only nginx site for first certificate request..."
  sudo tee /etc/nginx/sites-available/\${DOMAIN} >/dev/null <<NGINX_BOOTSTRAP
server {
    listen 80;
    server_name \${DOMAIN};

    location / {
        proxy_pass http://127.0.0.1:3000;
        proxy_http_version 1.1;
        proxy_set_header Host \\\$host;
        proxy_set_header X-Real-IP \\\$remote_addr;
        proxy_set_header X-Forwarded-For \\\$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \\\$scheme;
        proxy_buffering off;
        proxy_read_timeout 300s;
        proxy_send_timeout 300s;
    }
}
NGINX_BOOTSTRAP
  sudo ln -sf /etc/nginx/sites-available/\${DOMAIN} /etc/nginx/sites-enabled/\${DOMAIN}
  sudo nginx -t && sudo systemctl reload nginx
  echo "Requesting TLS certificate for \${DOMAIN}..."
  sudo certbot --nginx -d \${DOMAIN} --non-interactive --agree-tos -m admin@\${DOMAIN#*.} || {
    echo "WARN: certbot failed — run manually after DNS propagates:"
    echo "  sudo certbot --nginx -d \${DOMAIN}"
  }
fi

if [[ -f /etc/letsencrypt/live/\${DOMAIN}/fullchain.pem ]]; then
  sed "s/awwal.khanect.com/\${DOMAIN}/g" /opt/awwal/deploy/khanect/nginx-awwal.khanect.com.conf | sudo tee /etc/nginx/sites-available/\${DOMAIN} >/dev/null
  sudo ln -sf /etc/nginx/sites-available/\${DOMAIN} /etc/nginx/sites-enabled/\${DOMAIN}
  sudo nginx -t && sudo systemctl reload nginx
else
  echo "WARN: TLS certificate missing; leaving HTTP-only nginx site in place until certbot succeeds."
fi

echo ""
echo "=== Hermes upstream check (127.0.0.1:8642) ==="
if curl -sf --max-time 3 http://127.0.0.1:8642/ >/dev/null 2>&1; then
  echo "Hermes appears reachable on :8642"
else
  echo "WARN: Nothing on 127.0.0.1:8642 — install/start Hermes before chatting."
  echo "  See /opt/awwal/deploy/hermes-gateway.service"
fi

echo ""
echo "=== Secrets (save for Android build) ==="
sudo grep -E '^(GATEWAY_API_KEY|HERMES_BRIDGE_KEY)=' /etc/awwal/gateway.env | sed 's/=.*/=***redacted***/'
echo "Full values: sudo cat /etc/awwal/gateway.env"
REMOTE

echo ""
echo "==> Bootstrap complete."
echo "Next:"
echo "  1. SSH: ssh ${DEPLOY_HOST} 'sudo nano /etc/awwal/gateway.env' → set HERMES_UPSTREAM_KEY"
echo "  2. Ensure Hermes runs on 127.0.0.1:8642"
echo "  3. curl -s https://${DOMAIN}/"
echo "  4. Android Settings → https://${DOMAIN}"
echo "  5. Agents → endpoint https://${DOMAIN}/agents/hermes + HERMES_BRIDGE_KEY"
echo "  6. Build APK: ./gradlew assembleDebug -Pawwal.gateway.url=https://${DOMAIN} -Pawwal.gateway.apiKey=<GATEWAY_API_KEY>"
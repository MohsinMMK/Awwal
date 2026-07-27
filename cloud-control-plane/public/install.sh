#!/usr/bin/env bash
set -euo pipefail
umask 077

CLOUD_URL=${AWWAL_CLOUD_URL:-https://cloud.awwal.khanect.com}
ROOT=/srv/awwal
STACK="$ROOT/stack"
DATA="$ROOT/data"
BACKUPS="$ROOT/backups"
ETC=/etc/awwal
STATE_FILE="$ETC/install.state"
CURRENT_INSTALLER_SHA256=$(sha256sum "$0" | awk '{print $1}')
INSTALLER_SHA256=$CURRENT_INSTALLER_SHA256
GATEWAY_IMAGE_DEFAULT=ghcr.io/mohsinmmk/awwal-gateway:83805dc1af3d333ea3699eb9946b2fe5f5a90545
HERMES_IMAGE=nousresearch/hermes-agent@sha256:9c841866021c54c4596849f6135717e8a4d52ba510b7f52c50aef1de1a283973
CADDY_IMAGE=caddy:2.10.2-alpine@sha256:4c6e91c6ed0e2fa03efd5b44747b625fec79bc9cd06ac5235a779726618e530d
NETNS_IMAGE=alpine@sha256:4bcff63911fcb4448bd4fdacec207030997caf25e9bea4045fa6c8c44de311d1
CLI_SHA256=2793967d667982de6ca6c983ec00b236ab2c190d40e4535d9df2c4fe5ef03a97

ENROLLMENT_TOKEN=
DOMAIN=
MODE=
RESUME=0
while (( $# )); do
  case "$1" in
    --enroll) ENROLLMENT_TOKEN=${2:-}; shift 2 ;;
    --domain) DOMAIN=${2:-}; shift 2 ;;
    --mode) MODE=${2:-}; shift 2 ;;
    --resume) RESUME=1; shift ;;
    *) echo "Unknown installer argument: $1" >&2; exit 2 ;;
  esac
done

[[ $(id -u) -eq 0 ]] || { echo "Run this installer through sudo." >&2; exit 2; }

validate_enrollment_state() {
  [[ "$CLOUD_URL" =~ ^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?$ ]] || { echo "Invalid Awwal Cloud URL." >&2; exit 2; }
  [[ "$DOMAIN" =~ ^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$ ]] || { echo "Invalid saved gateway domain." >&2; exit 2; }
  [[ "$MODE" =~ ^(bundled|existing)$ ]] || { echo "Invalid saved Hermes mode." >&2; exit 2; }
  [[ "$GATEWAY_ID" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]] || { echo "Invalid saved gateway identity." >&2; exit 2; }
  [[ "$OWNER_ACCOUNT_ID" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]] || { echo "Invalid saved owner identity." >&2; exit 2; }
  [[ "$INSTALLATION_ID" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]] || { echo "Invalid saved installation identity." >&2; exit 2; }
  [[ "$STATUS_TOKEN" == aws_* ]] || { echo "Invalid saved installation capability." >&2; exit 2; }
  [[ "$JWKS_URL" == "$CLOUD_URL/.well-known/jwks.json" ]] || { echo "Unexpected Cloud signing-key URL." >&2; exit 2; }
  [[ "$HEARTBEAT_URL" == "$CLOUD_URL/v1/gateways/$GATEWAY_ID/heartbeat" ]] || { echo "Unexpected Cloud heartbeat URL." >&2; exit 2; }
}

if (( RESUME )); then
  [[ -f "$STATE_FILE" ]] || { echo "No resumable installation state exists." >&2; exit 2; }
  # shellcheck disable=SC1090
  source "$STATE_FILE"
  [[ "$INSTALLER_SHA256" == "$CURRENT_INSTALLER_SHA256" ]] || {
    echo "Resume must use the installer saved by the original run: sudo awwal install resume" >&2
    exit 2
  }
  validate_enrollment_state
else
  [[ "$ENROLLMENT_TOKEN" == awe_* ]] || { echo "A valid Awwal enrollment capability is required." >&2; exit 2; }
  [[ "$DOMAIN" =~ ^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$ ]] || { echo "A valid lowercase public domain is required." >&2; exit 2; }
  [[ "$MODE" =~ ^(bundled|existing)$ ]] || { echo "Mode must be bundled or existing." >&2; exit 2; }
fi

source /etc/os-release
case "${ID:-}:${VERSION_ID:-}" in
  ubuntu:22.04|ubuntu:24.04|debian:12) ;;
  *) echo "Supported systems: Ubuntu 22.04/24.04 and Debian 12." >&2; exit 2 ;;
esac
[[ $(uname -m) == x86_64 ]] || { echo "This beta supports amd64 VPSs only." >&2; exit 2; }
[[ $(df -Pm / | awk 'NR==2{print $4}') -ge 4096 ]] || { echo "At least 4 GiB free disk is required." >&2; exit 2; }
[[ $(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo) -ge 1900 ]] || { echo "At least 2 GiB RAM is required." >&2; exit 2; }

install_docker() {
  apt-get update -qq
  apt-get install -y ca-certificates curl gnupg jq openssl dnsutils
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL "https://download.docker.com/linux/$ID/gpg" -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  arch=$(dpkg --print-architecture)
  echo "deb [arch=$arch signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/$ID ${VERSION_CODENAME} stable" > /etc/apt/sources.list.d/docker.list
  apt-get update -qq
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  systemctl enable --now docker
}

if ! command -v curl >/dev/null || ! command -v jq >/dev/null ||
   ! command -v openssl >/dev/null || ! command -v dig >/dev/null ||
   ! command -v ss >/dev/null || ! command -v python3 >/dev/null; then
  apt-get update -qq
  apt-get install -y ca-certificates curl jq openssl dnsutils iproute2 python3
fi
if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then install_docker; fi
mkdir -p "$STACK" "$DATA/hermes" "$DATA/caddy/data" "$DATA/caddy/config" "$BACKUPS" "$ETC/identity"
install -d -o 1000 -g 1000 -m 0750 "$DATA/gateway"
chmod 700 "$ETC" "$ETC/identity"
if (( ! RESUME )) && ss -ltnH | awk '{print $4}' | grep -Eq ':3000$'; then
  echo "TCP port 3000 is already occupied. Awwal made no proxy, firewall, or SSH changes." >&2
  exit 2
fi

install -d -m 0755 /usr/local/libexec
trusted_installer="/usr/local/libexec/awwal-installer-$INSTALLER_SHA256"
if [[ $(readlink -f "$0") != $(readlink -f "$trusted_installer") ]]; then
  install -o root -g root -m 0755 "$0" "$trusted_installer"
fi
printf '%s  %s\n' "$INSTALLER_SHA256" "$trusted_installer" | sha256sum -c - >/dev/null
trusted_cli="/usr/local/libexec/awwal-cli-$CLI_SHA256"
if [[ -f "$trusted_cli" ]]; then
  printf '%s  %s\n' "$CLI_SHA256" "$trusted_cli" | sha256sum -c - >/dev/null
else
  cli_temp=$(mktemp)
  trap 'rm -f "$cli_temp"' EXIT
  curl -fsSL "$CLOUD_URL/awwal-cli" -o "$cli_temp"
  printf '%s  %s\n' "$CLI_SHA256" "$cli_temp" | sha256sum -c -
  install -o root -g root -m 0755 "$cli_temp" "$trusted_cli"
  rm -f "$cli_temp"
  trap - EXIT
fi
install -o root -g root -m 0755 "$trusted_cli" /usr/local/bin/awwal

authorized_post() (
  token=$1
  url=$2
  payload=$3
  header_file=$(mktemp)
  trap 'rm -f "$header_file"' EXIT
  chmod 600 "$header_file"
  printf 'header = "Authorization: Bearer %s"\n' "$token" > "$header_file"
  unset token
  printf '%s' "$payload" | curl -fsS --config "$header_file" -X POST "$url" \
    -H 'Content-Type: application/json' --data-binary @-
)

status_update() {
  [[ -n ${STATUS_TOKEN:-} && -n ${INSTALLATION_ID:-} ]] || return 0
  payload=$(jq -n --arg state "$1" --arg errorCode "${2:-}" '{state:$state,errorCode:$errorCode}')
  status_response=$(authorized_post "$STATUS_TOKEN" \
    "$CLOUD_URL/v1/installations/$INSTALLATION_ID/status" "$payload" || true)
  LAST_STATUS_STATE=$(jq -r '.state // empty' <<<"$status_response" 2>/dev/null || true)
}

if (( ! RESUME )); then
  GATEWAY_ID=$(cat /proc/sys/kernel/random/uuid)
  openssl genpkey -algorithm ED25519 -out "$ETC/identity/private.pem"
  openssl pkey -in "$ETC/identity/private.pem" -pubout -out "$ETC/identity/public.pem"
  public_x=$(openssl pkey -pubin -in "$ETC/identity/public.pem" -outform DER | tail -c 32 | openssl base64 -A | tr '+/' '-_' | tr -d '=')
  jq -n --arg x "$public_x" '{kty:"OKP",crv:"Ed25519",x:$x}' > "$ETC/identity/public.jwk"
  public_jwk=$(cat "$ETC/identity/public.jwk")
  enroll_payload=$(jq -n \
    --arg gatewayId "$GATEWAY_ID" --arg publicBaseUrl "https://$DOMAIN" --arg version "installer-beta-1" \
    --argjson publicJwk "$public_jwk" \
    '{gatewayId:$gatewayId,publicBaseUrl:$publicBaseUrl,publicJwk:$publicJwk,version:$version}')
  enroll_response=$(authorized_post "$ENROLLMENT_TOKEN" \
    "$CLOUD_URL/v1/gateways/enroll" "$enroll_payload")
  unset ENROLLMENT_TOKEN
  OWNER_ACCOUNT_ID=$(jq -er '.ownerAccountId' <<<"$enroll_response")
  STATUS_TOKEN=$(jq -er '.statusToken' <<<"$enroll_response")
  JWKS_URL=$(jq -er '.jwksUrl' <<<"$enroll_response")
  HEARTBEAT_URL=$(jq -er '.heartbeatUrl' <<<"$enroll_response")
  INSTALLATION_ID=$(jq -r '.installationId // empty' <<<"$enroll_response")
  [[ -n "$INSTALLATION_ID" ]] || { echo "Cloud enrollment response is missing installationId." >&2; exit 1; }
  validate_enrollment_state
  curl -fsS "$JWKS_URL" -o "$ETC/identity/cloud-jwks.json"
  jq -e '.keys | type == "array" and length > 0 and all(.[]; .kty == "OKP" and .crv == "Ed25519" and (.d | not))' \
    "$ETC/identity/cloud-jwks.json" >/dev/null || { echo "Cloud returned an invalid public signing-key set." >&2; exit 1; }
  {
    printf 'CLOUD_URL=%q\n' "$CLOUD_URL"
    printf 'DOMAIN=%q\n' "$DOMAIN"
    printf 'MODE=%q\n' "$MODE"
    printf 'GATEWAY_ID=%q\n' "$GATEWAY_ID"
    printf 'OWNER_ACCOUNT_ID=%q\n' "$OWNER_ACCOUNT_ID"
    printf 'INSTALLATION_ID=%q\n' "$INSTALLATION_ID"
    printf 'INSTALLER_SHA256=%q\n' "$INSTALLER_SHA256"
    printf 'STATUS_TOKEN=%q\n' "$STATUS_TOKEN"
    printf 'JWKS_URL=%q\n' "$JWKS_URL"
    printf 'HEARTBEAT_URL=%q\n' "$HEARTBEAT_URL"
  } > "$STATE_FILE"
  chmod 600 "$STATE_FILE"
fi

PUBLIC_IPV4=$(curl -4fsS https://api.ipify.org || true)
PUBLIC_IPV6=$(curl -6fsS https://api64.ipify.org || true)
[[ -n "$PUBLIC_IPV4" || -n "$PUBLIC_IPV6" ]] || { echo "Unable to determine a public VPS address." >&2; exit 1; }
a_records=$(dig +short A "$DOMAIN")
aaaa_records=$(dig +short AAAA "$DOMAIN")
dns_ready=0
[[ -n "$PUBLIC_IPV4" ]] && grep -Fxq "$PUBLIC_IPV4" <<<"$a_records" && dns_ready=1
[[ -n "$PUBLIC_IPV6" ]] && grep -Fxiq "$PUBLIC_IPV6" <<<"$aaaa_records" && dns_ready=1
[[ -z "$a_records" || (-n "$PUBLIC_IPV4" && "$a_records" == *"$PUBLIC_IPV4"*) ]] || dns_ready=0
[[ -z "$aaaa_records" || (-n "$PUBLIC_IPV6" && "${aaaa_records,,}" == *"${PUBLIC_IPV6,,}"*) ]] || dns_ready=0
if (( ! dns_ready )); then
  echo "DNS is not ready. Create only the records supported by this VPS:"
  if [[ -n "$PUBLIC_IPV4" ]]; then
    echo "  A     $DOMAIN  $PUBLIC_IPV4"
  fi
  if [[ -n "$PUBLIC_IPV6" ]]; then
    echo "  AAAA  $DOMAIN  $PUBLIC_IPV6"
  fi
  if [[ -n "$a_records" || -n "$aaaa_records" ]]; then
    echo "Remove stale A/AAAA values that point at a different server."
  fi
  if [[ -r /dev/tty ]]; then
    read -r -p "Configure this through Cloudflare now? [y/N] " use_cloudflare < /dev/tty || true
    if [[ ${use_cloudflare:-n} =~ ^[Yy]$ ]]; then
      read -r -p "Cloudflare zone name: " zone_name < /dev/tty
      read -r -s -p "Cloudflare zone-scoped API token: " cloudflare_token < /dev/tty; echo > /dev/tty
      cloudflare_api() (
        local header_file
        header_file=$(mktemp)
        trap 'rm -f "$header_file"' EXIT
        chmod 600 "$header_file"
        printf 'header = "Authorization: Bearer %s"\n' "$cloudflare_token" > "$header_file"
        curl --config "$header_file" "$@"
      )
      zone_id=$(cloudflare_api -fsS "https://api.cloudflare.com/client/v4/zones?name=$zone_name" | jq -er '.result[0].id')
      upsert_cloudflare_record() {
        local record_type=$1 record_content=$2 record_id record
        record_id=$(cloudflare_api -fsS "https://api.cloudflare.com/client/v4/zones/$zone_id/dns_records?type=$record_type&name=$DOMAIN" | jq -r '.result[0].id // empty')
        record=$(jq -n --arg type "$record_type" --arg name "$DOMAIN" --arg content "$record_content" '{type:$type,name:$name,content:$content,ttl:1,proxied:false}')
        if [[ -n "$record_id" ]]; then
          cloudflare_api -fsS -X PUT "https://api.cloudflare.com/client/v4/zones/$zone_id/dns_records/$record_id" -H 'Content-Type: application/json' -d "$record" >/dev/null
        else
          cloudflare_api -fsS -X POST "https://api.cloudflare.com/client/v4/zones/$zone_id/dns_records" -H 'Content-Type: application/json' -d "$record" >/dev/null
        fi
      }
      [[ -z "$PUBLIC_IPV4" ]] || upsert_cloudflare_record A "$PUBLIC_IPV4"
      [[ -z "$PUBLIC_IPV6" ]] || upsert_cloudflare_record AAAA "$PUBLIC_IPV6"
      unset cloudflare_token
    fi
  fi
  status_update dns_waiting
  echo "Run 'sudo awwal install resume' after DNS resolves." >&2
  exit 75
fi

CONFIGURED=0
[[ -f "$ETC/gateway.env" && -f "$ETC/stack.env" && -f "$STACK/compose.yaml" ]] && CONFIGURED=1

migrate_legacy_gateway_network_namespace() {
  grep -Fq 'network_mode: "service:gateway"' "$STACK/compose.yaml" || return 0
  migration_backup="$BACKUPS/netns-migration-$(date -u +%Y%m%dT%H%M%SZ)"
  install -d -m 0700 "$migration_backup"
  cp -a "$STACK/compose.yaml" "$ETC/stack.env" "$migration_backup/"
  [[ ! -f "$STACK/Caddyfile" ]] || cp -a "$STACK/Caddyfile" "$migration_backup/"
  grep -q '^NETNS_IMAGE=' "$ETC/stack.env" || printf 'NETNS_IMAGE=%s\n' "$NETNS_IMAGE" >> "$ETC/stack.env"

  compose_candidate=$(mktemp "$STACK/compose.yaml.netns.XXXXXX")
  python3 - "$STACK/compose.yaml" "$compose_candidate" <<'PY'
import re
import sys

source, target = sys.argv[1:]
with open(source, encoding="utf-8") as handle:
    compose = handle.read()

if 'network_mode: "service:gateway"' not in compose:
    raise SystemExit("legacy shared network namespace was not found")
if "\n  netns:\n" not in compose:
    compose = compose.replace(
        "services:\n  gateway:\n",
        """services:
  netns:
    image: ${NETNS_IMAGE}
    restart: unless-stopped
    command: ["sh", "-c", "trap : TERM INT; sleep infinity & wait"]
    ports: ["127.0.0.1:3000:3000"]
    read_only: true
    tmpfs: ["/tmp:rw,noexec,nosuid,size=1m"]
    security_opt: ["no-new-privileges:true"]
    cap_drop: ["ALL"]
  gateway:
""",
        1,
    )

gateway = re.search(r"(?ms)^  gateway:\n.*?(?=^  [a-zA-Z0-9_-]+:\n)", compose)
if gateway is None:
    raise SystemExit("gateway service block was not found")
gateway_block = re.sub(r'(?m)^    ports: \["127\.0\.0\.1:3000:3000"\]\n', "", gateway.group(0))
if 'network_mode: "service:netns"' not in gateway_block:
    gateway_block = gateway_block.replace(
        "    init: true\n",
        '    init: true\n    network_mode: "service:netns"\n',
        1,
    )
compose = compose[:gateway.start()] + gateway_block + compose[gateway.end():]
compose = compose.replace('network_mode: "service:gateway"', 'network_mode: "service:netns"')

with open(target, "w", encoding="utf-8") as handle:
    handle.write(compose)
PY
  docker compose --project-directory "$STACK" --env-file "$ETC/stack.env" \
    -f "$compose_candidate" config --quiet
  install -o root -g root -m 0600 "$compose_candidate" "$STACK/compose.yaml"
  rm -f "$compose_candidate"
  if [[ -f "$STACK/Caddyfile" ]]; then
    sed -i 's/reverse_proxy gateway:3000/reverse_proxy netns:3000/' "$STACK/Caddyfile"
  fi
  echo "Migrated the restart-sensitive shared Gateway namespace. Backup: $migration_backup"
}

if (( CONFIGURED )); then
  migrate_legacy_gateway_network_namespace
fi

if (( ! CONFIGURED )); then
PROXY_MODE=managed
if ss -ltnH | awk '{print $4}' | grep -Eq ':(80|443)$'; then PROXY_MODE=external; fi
GATEWAY_API_KEY=$(openssl rand -hex 32)
HERMES_BRIDGE_KEY=$(openssl rand -hex 32)

if [[ "$MODE" == bundled ]]; then
  HERMES_UPSTREAM_URL=http://hermes:8642
  HERMES_UPSTREAM_KEY=$(openssl rand -hex 32)
  HERMES_RPC_URL=ws://127.0.0.1:9119/api/ws
  HERMES_RPC_TOKEN=$(openssl rand -hex 32)
  cat > "$ETC/hermes.env" <<EOF
API_SERVER_ENABLED=true
API_SERVER_HOST=0.0.0.0
API_SERVER_PORT=8642
API_SERVER_KEY=$HERMES_UPSTREAM_KEY
EOF
  chmod 600 "$ETC/hermes.env"
  cat > "$ETC/hermes-rpc.env" <<EOF
HERMES_DASHBOARD_SESSION_TOKEN=$HERMES_RPC_TOKEN
GATEWAY_HEALTH_URL=http://hermes:8642
GATEWAY_HEALTH_TIMEOUT=3
EOF
  chmod 600 "$ETC/hermes-rpc.env"
else
  if [[ ! -r /dev/tty ]]; then echo "Existing Hermes setup requires an interactive terminal." >&2; exit 2; fi
  read -r -p "Container-reachable Hermes URL: " HERMES_UPSTREAM_URL < /dev/tty
  read -r -s -p "Hermes API key: " HERMES_UPSTREAM_KEY < /dev/tty; echo > /dev/tty
  read -r -p "Container-reachable Hermes RPC WebSocket URL (ending in /api/ws): " HERMES_RPC_URL < /dev/tty
  read -r -s -p "Hermes dashboard session token: " HERMES_RPC_TOKEN < /dev/tty; echo > /dev/tty
  [[ "$HERMES_UPSTREAM_URL" =~ ^https?://[^[:space:]]+$ ]] || { echo "Hermes URL must be a single HTTP or HTTPS URL." >&2; exit 2; }
  [[ "$HERMES_UPSTREAM_KEY" =~ ^[A-Za-z0-9._~-]{16,512}$ ]] || { echo "Hermes API key contains unsupported characters." >&2; exit 2; }
  [[ "$HERMES_RPC_URL" =~ ^wss?://[^[:space:]]+/api/ws$ ]] || { echo "Hermes RPC URL must be a single WS or WSS URL ending in /api/ws." >&2; exit 2; }
  [[ "$HERMES_RPC_TOKEN" =~ ^[A-Za-z0-9._~-]{32,512}$ ]] || { echo "Hermes dashboard session token is missing or contains unsupported characters." >&2; exit 2; }
fi

cat > "$ETC/gateway.env" <<EOF
NODE_ENV=production
PORT=3000
TRUST_PROXY=1
GATEWAY_API_KEY=$GATEWAY_API_KEY
PUBLIC_GATEWAY_BASE_URL=https://$DOMAIN
HERMES_ALLOWED_ORIGINS=https://$DOMAIN
ENABLE_MOCK_AGENTS=false
ENABLE_DEV_SEED=false
ENABLE_BRIDGE_SEED=true
HERMES_REQUEST_TIMEOUT_MS=120000
HERMES_BRIDGE_ENABLED=true
HERMES_BRIDGE_KEY=$HERMES_BRIDGE_KEY
HERMES_UPSTREAM_URL=$HERMES_UPSTREAM_URL
HERMES_UPSTREAM_KEY=$HERMES_UPSTREAM_KEY
HERMES_BRIDGE_BASE_PATH=/agents/hermes
HERMES_RPC_URL=$HERMES_RPC_URL
HERMES_RPC_TOKEN=$HERMES_RPC_TOKEN
AWWAL_GATEWAY_ID=$GATEWAY_ID
AWWAL_OWNER_ACCOUNT_ID=$OWNER_ACCOUNT_ID
AWWAL_CONTROL_PLANE_ISSUER=$CLOUD_URL
AWWAL_CONTROL_PLANE_JWKS_URL=$JWKS_URL
AWWAL_CONTROL_PLANE_JWKS_PATH=/run/awwal-runtime-identity/cloud-jwks.json
AWWAL_HEARTBEAT_URL=$HEARTBEAT_URL
AWWAL_GATEWAY_PRIVATE_KEY_PATH=/run/awwal-runtime-identity/private.pem
AWWAL_ENABLE_LEGACY_PHONE_AUTH=false
AWWAL_GATEWAY_DATA_FILE=/var/lib/awwal/gateway-store.json
EOF
chmod 600 "$ETC/gateway.env"
cat > "$ETC/stack.env" <<EOF
AWWAL_GATEWAY_IMAGE=${AWWAL_GATEWAY_IMAGE:-$GATEWAY_IMAGE_DEFAULT}
HERMES_IMAGE=$HERMES_IMAGE
CADDY_IMAGE=$CADDY_IMAGE
NETNS_IMAGE=$NETNS_IMAGE
DOMAIN=$DOMAIN
MODE=$MODE
PROXY_MODE=$PROXY_MODE
EOF
chmod 600 "$ETC/stack.env"

cat > "$STACK/compose.yaml" <<'YAML'
name: awwal
services:
  netns:
    image: ${NETNS_IMAGE}
    restart: unless-stopped
    command: ["sh", "-c", "trap : TERM INT; sleep infinity & wait"]
    ports: ["127.0.0.1:3000:3000"]
    read_only: true
    tmpfs: ["/tmp:rw,noexec,nosuid,size=1m"]
    security_opt: ["no-new-privileges:true"]
    cap_drop: ["ALL"]
  gateway:
    image: ${AWWAL_GATEWAY_IMAGE}
    restart: unless-stopped
    init: true
    network_mode: "service:netns"
    env_file: /etc/awwal/gateway.env
    volumes:
      - /srv/awwal/data/gateway:/var/lib/awwal
      - /etc/awwal/identity:/run/awwal-identity:ro
    read_only: true
    tmpfs:
      - /tmp:rw,noexec,nosuid,size=128m
      - /run/awwal-runtime-identity:rw,noexec,nosuid,size=1m
    healthcheck:
      test: ["CMD", "node", "-e", "fetch('http://127.0.0.1:3000/readyz').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"]
      interval: 20s
      timeout: 5s
      retries: 6
      start_period: 30s
    mem_limit: 768m
    cpus: 1.0
    pids_limit: 256
    security_opt: ["no-new-privileges:true"]
    cap_drop: ["ALL"]
    cap_add: ["CHOWN", "SETGID", "SETUID"]
YAML
if [[ "$MODE" == bundled ]]; then
  cat >> "$STACK/compose.yaml" <<'YAML'
    depends_on:
      hermes: {condition: service_healthy}
  hermes:
    image: ${HERMES_IMAGE}
    restart: unless-stopped
    command: ["gateway", "run"]
    env_file: /etc/awwal/hermes.env
    volumes: ["/srv/awwal/data/hermes:/opt/data"]
    shm_size: 1g
    healthcheck:
      test: ["CMD", "python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8642/health')"]
      interval: 20s
      timeout: 5s
      retries: 12
      start_period: 60s
    mem_limit: 2g
    cpus: 1.0
    pids_limit: 512
  hermes-rpc:
    image: ${HERMES_IMAGE}
    restart: unless-stopped
    command: ["serve", "--host", "127.0.0.1", "--port", "9119"]
    env_file: /etc/awwal/hermes-rpc.env
    network_mode: "service:netns"
    volumes: ["/srv/awwal/data/hermes:/opt/data"]
    healthcheck:
      test: ["CMD", "curl", "-fsS", "http://127.0.0.1:9119/api/status"]
      interval: 20s
      timeout: 5s
      retries: 12
      start_period: 60s
    mem_limit: 768m
    cpus: 0.5
    pids_limit: 256
    security_opt: ["no-new-privileges:true"]
YAML
fi
if [[ "$PROXY_MODE" == managed ]]; then
  cat >> "$STACK/compose.yaml" <<'YAML'
  caddy:
    image: ${CADDY_IMAGE}
    restart: unless-stopped
    ports: ["80:80", "443:443", "443:443/udp"]
    volumes:
      - /srv/awwal/stack/Caddyfile:/etc/caddy/Caddyfile:ro
      - /srv/awwal/data/caddy/data:/data
      - /srv/awwal/data/caddy/config:/config
    depends_on: [netns]
    mem_limit: 256m
    pids_limit: 128
    security_opt: ["no-new-privileges:true"]
YAML
  cat > "$STACK/Caddyfile" <<EOF
$DOMAIN {
  encode zstd gzip
  reverse_proxy netns:3000
}
EOF
else
  cat > "$STACK/reverse-proxy.example" <<EOF
# Caddy
$DOMAIN {
  reverse_proxy 127.0.0.1:3000
}

# Nginx upstream target: http://127.0.0.1:3000
EOF
fi

if [[ "$MODE" == bundled && ! -f "$DATA/hermes/config.yaml" ]]; then
  echo "Hermes needs a model provider. Complete its secure portal setup in this same terminal."
  docker compose --project-directory "$STACK" --env-file "$ETC/stack.env" -f "$STACK/compose.yaml" run --rm hermes setup --portal < /dev/tty > /dev/tty
fi
fi
docker compose --project-directory "$STACK" --env-file "$ETC/stack.env" -f "$STACK/compose.yaml" pull
docker compose --project-directory "$STACK" --env-file "$ETC/stack.env" -f "$STACK/compose.yaml" up -d --remove-orphans

rpc_probe() {
  docker compose --project-directory "$STACK" --env-file "$ETC/stack.env" -f "$STACK/compose.yaml" \
    exec -T gateway node -e '
      const raw = String(process.env.HERMES_RPC_URL || "");
      const token = String(process.env.HERMES_RPC_TOKEN || "");
      if (!raw || !token) process.exit(2);
      const url = new URL(raw);
      url.protocol = url.protocol === "wss:" ? "https:" : "http:";
      url.pathname = "/api/sessions";
      url.search = "";
      fetch(url, { headers: { "X-Hermes-Session-Token": token } })
        .then((response) => process.exit(response.ok ? 0 : 1))
        .catch(() => process.exit(1));
    ' >/dev/null 2>&1
}

rpc_ready=0
for _ in $(seq 1 60); do
  if rpc_probe; then rpc_ready=1; break; fi
  sleep 3
done
if (( ! rpc_ready )); then
  status_update failed hermes_rpc_timeout
  echo "Hermes RPC did not become ready. Run: sudo awwal logs hermes-rpc" >&2
  exit 1
fi

PROXY_MODE=$(sed -n 's/^PROXY_MODE=//p' "$ETC/stack.env")
if [[ "$PROXY_MODE" == external ]]; then
  if ! curl -fsS "https://$DOMAIN/readyz" >/dev/null; then
    status_update tls_waiting existing_proxy
    echo "Gateway is loopback-only. Add the configuration from $STACK/reverse-proxy.example to your existing proxy, then run: sudo awwal install resume"
    exit 75
  fi
fi

status_update tls_waiting
timeout 240 bash -c "until curl -fsS https://$DOMAIN/readyz >/dev/null; do sleep 5; done" || {
  status_update failed readiness_timeout
  echo "Gateway did not become ready. Run: sudo awwal logs" >&2
  exit 1
}
status_update gateway_ready

# Exercise the same scoped-device and SSE path the phone will use without exposing an
# operator, Hermes, recovery, or device secret in argv, stdout, or the Cloud payload.
operator_config=$(mktemp)
device_config=$(mktemp)
stream_output=$(mktemp)
probe_device_id=
cleanup_probe() {
  if [[ -n "$probe_device_id" && -s "$operator_config" ]]; then
    curl -fsS --config "$operator_config" -X DELETE \
      "http://127.0.0.1:3000/api/devices/$probe_device_id" >/dev/null 2>&1 || true
  fi
  rm -f "$operator_config" "$device_config" "$stream_output"
}
trap cleanup_probe EXIT
chmod 600 "$operator_config" "$device_config" "$stream_output"
operator_key=$(sed -n 's/^GATEWAY_API_KEY=//p' "$ETC/gateway.env" | head -n 1)
[[ -n "$operator_key" ]] || { echo "Gateway operator credential is missing." >&2; exit 1; }
printf 'header = "Authorization: Bearer %s"\n' "$operator_key" > "$operator_config"
unset operator_key
recovery_payload=$(jq -n --arg label 'Installer streaming probe' '{label:$label}')
recovery_response=$(printf '%s' "$recovery_payload" | curl -fsS --config "$operator_config" -X POST \
  http://127.0.0.1:3000/api/setup/local-codes \
  -H 'Content-Type: application/json' --data-binary @-)
recovery_code=$(jq -er '.code' <<<"$recovery_response")
probe_device_id=$(cat /proc/sys/kernel/random/uuid)
exchange_payload=$(jq -n \
  --arg code "$recovery_code" --arg deviceId "$probe_device_id" --arg label 'Installer streaming probe' \
  '{code:$code,deviceId:$deviceId,label:$label}')
probe_bundle=$(printf '%s' "$exchange_payload" | curl -fsS -X POST \
  http://127.0.0.1:3000/api/setup/local-exchange \
  -H 'Content-Type: application/json' --data-binary @-)
probe_token=$(jq -er '.deviceToken' <<<"$probe_bundle")
printf 'header = "Authorization: Bearer %s"\n' "$probe_token" > "$device_config"
unset recovery_code recovery_response exchange_payload probe_bundle probe_token
curl -sS -N --connect-timeout 5 --max-time 150 --config "$device_config" -G \
  "https://$DOMAIN/api/chat/stream" \
  --data-urlencode 'agentId=hermes' \
  --data-urlencode 'prompt=hi' > "$stream_output" 2>/dev/null || true
if ! grep -Eq '"type"[[:space:]]*:[[:space:]]*"TEXT_FRAME"' "$stream_output"; then
  status_update failed streaming_probe_failed
  echo "Hermes health passed, but its authenticated streaming probe failed. Run: sudo awwal logs" >&2
  exit 1
fi
cleanup_probe
probe_device_id=
trap - EXIT

for _ in $(seq 1 12); do
  status_update hermes_ready
  [[ ${LAST_STATUS_STATE:-} == hermes_ready ]] && break
  sleep 5
done
if [[ ${LAST_STATUS_STATE:-} != hermes_ready ]]; then
  status_update failed signed_heartbeat_timeout
  echo "Gateway is healthy locally, but Cloud did not verify its signed heartbeat. Run: sudo awwal doctor" >&2
  exit 1
fi
rm -f "$STATE_FILE"
echo "Awwal Gateway and Hermes are ready at https://$DOMAIN"
echo "Return to the Awwal app; it will connect automatically."

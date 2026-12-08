#!/usr/bin/env bash
set -euo pipefail

# Awwal production now runs in the canonical `awwal` Docker Compose project.
# The host bootstrap and stack definitions live in MohsinMMK/Khanect-VPS-Infra.
#
# Usage after CI publishes the gateway image:
#   DEPLOY_HOST=codex@khanect-vps ./scripts/bootstrap-khanect-vps.sh [git-sha]

DEPLOY_HOST="${DEPLOY_HOST:-codex@khanect-vps}"
VERSION="${1:-${AWWAL_GATEWAY_VERSION:-$(git rev-parse HEAD)}}"
SSH_IDENTITY="${SSH_IDENTITY:-${HOME}/.ssh/codex-hostinger-admin}"
SSH_OPTS=(-o BatchMode=yes)
if [[ -f "$SSH_IDENTITY" ]]; then
  SSH_OPTS+=(-i "$SSH_IDENTITY")
fi

if [[ ! "$VERSION" =~ ^[0-9a-f]{40}$ ]]; then
  echo "Awwal gateway version must be a full 40-character Git commit SHA." >&2
  exit 2
fi

echo "Deploying Awwal gateway ${VERSION} through the canonical VPS stack"
ssh "${SSH_OPTS[@]}" "$DEPLOY_HOST" "sudo /usr/local/bin/khanect deploy awwal '$VERSION'"

curl -fsS https://awwal.khanect.com/healthz
curl -fsS https://awwal.khanect.com/readyz
echo
echo "Awwal deployment healthy."

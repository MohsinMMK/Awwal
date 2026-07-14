#!/usr/bin/env bash
set -euo pipefail

# Compatibility entry point. Production deployment is owned by the canonical
# `awwal` Compose project installed by MohsinMMK/khanect-vps-infra.

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
exec "$ROOT_DIR/scripts/bootstrap-khanect-vps.sh" "$@"

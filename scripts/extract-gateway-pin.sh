#!/usr/bin/env bash
# Extract SHA-256 SPKI pin for Android Network Security Configuration.
# Official pinning format: https://developer.android.com/privacy-and-security/security-config
#
# Usage:
#   ./scripts/extract-gateway-pin.sh staging.awwal.example.com
#   ./scripts/extract-gateway-pin.sh api.awwal.example.com 443

set -euo pipefail

HOST="${1:-}"
PORT="${2:-443}"

if [ -z "$HOST" ]; then
  echo "Usage: $0 <hostname> [port]" >&2
  exit 1
fi

if ! command -v openssl >/dev/null 2>&1; then
  echo "openssl is required." >&2
  exit 1
fi

PIN="$(
  openssl s_client -servername "$HOST" -connect "${HOST}:${PORT}" -showcerts </dev/null 2>/dev/null \
    | openssl x509 -pubkey -noout \
    | openssl pkey -pubin -outform der \
    | openssl dgst -sha256 -binary \
    | openssl enc -base64
)"

echo "Host: $HOST"
echo "SHA-256 pin: $PIN"
echo
echo "Gradle usage:"
echo "  ./gradlew assembleStagingRelease -Pawwal.gateway.pins=$PIN"
echo
echo "Always include a backup pin in production (see gateway-pins.properties.example)."
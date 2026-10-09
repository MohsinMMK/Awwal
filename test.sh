#!/usr/bin/env bash
# Bounded Gateway contract verification; Android builds/device tests run separately.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OPEN_BROWSER=0
for argument in "$@"; do
  case "$argument" in
    --open) OPEN_BROWSER=1 ;;
    --emulator-smoke)
      cat <<'SMOKE'
Run the Android unit, lint, release-structure and connected-device checks:
  cd android-client-shell
  ./gradlew testDebug lintDebug assembleDebug assembleRelease connectedDebugAndroidTest --no-daemon
Then verify the navigation, sharing, accessibility and account setup cases in agents.md.
Missing device checks are a verification gap, not a pass.
SMOKE
      exit 0 ;;
    --help|-h)
      cat <<'HELP'
Usage: ./test.sh [--open] [--emulator-smoke]
Verifies health, readiness, connected agents, a completed SSE response and action validation.
Environment: GATEWAY_URL, GATEWAY_API_KEY, SSE_AGENT_ID, SSE_PROMPT, SSE_TIMEOUT (seconds).
Use a disposable Gateway/session for local smoke tests. Real-agent requests create a smoke session.
HELP
      exit 0 ;;
    *) echo "Unknown argument: $argument" >&2; exit 2 ;;
  esac
done
node "$ROOT/scripts/gateway-smoke.mjs"
[[ -x "$ROOT/android-client-shell/gradlew" && -f "$ROOT/android-client-shell/settings.gradle.kts" ]]
echo 'PASS Android build scaffold (build/device results are separate)'
if [[ "$OPEN_BROWSER" == 1 && -z "${CI:-}" ]]; then
  open "${GATEWAY_URL:-http://localhost:3000}/"
fi

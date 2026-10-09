#!/usr/bin/env bash
# Full local validation. Existing emulators and unrelated services are preserved.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" && -f "$ROOT/android-client-shell/local.properties" ]]; then
  SDK_ROOT=$(sed -n 's/^sdk.dir=//p' "$ROOT/android-client-shell/local.properties")
fi
SDK_ROOT="${SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}"
export ANDROID_HOME="$SDK_ROOT" ANDROID_SDK_ROOT="$SDK_ROOT"
export PATH="$SDK_ROOT/platform-tools:$SDK_ROOT/emulator:$PATH"
EMULATOR_PID=''
cleanup() {
  if [[ -n "$EMULATOR_PID" ]]; then kill "$EMULATOR_PID" 2>/dev/null || true; fi
}
trap cleanup EXIT
(cd "$ROOT" && ./test.sh)
(cd "$ROOT/gateway-orchestrator" && npm run lint && npm test && npm audit --omit=dev)
(cd "$ROOT/cloud-control-plane" && npm run lint && npm test && npm audit --omit=dev)
(cd "$ROOT/android-client-shell" && ./gradlew testDebug lintDebug assembleDebug assembleRelease --no-daemon)
"$ROOT/scripts/verify-android-release-structure.sh"
SERIAL="${ANDROID_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"
if [[ -z "$SERIAL" ]]; then
  AVD="${AWWAL_SMOKE_AVD:-$(emulator -list-avds | head -n 1)}"
  [[ -n "$AVD" ]] || { echo 'FAIL No Android device or configured emulator.' >&2; exit 1; }
  emulator -avd "$AVD" -no-window -no-snapshot-save -no-boot-anim -gpu swiftshader > /tmp/awwal-smoke-emulator.log 2>&1 &
  EMULATOR_PID=$!
  for _ in $(seq 1 60); do
    SERIAL=$(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2=="device" {print $1; exit}')
    if [[ -n "$SERIAL" && "$(adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
    sleep 3
  done
fi
[[ -n "$SERIAL" ]] || { echo 'FAIL Android emulator did not boot.' >&2; exit 1; }
[[ "$(adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] || { echo "FAIL Android device $SERIAL did not finish booting." >&2; exit 1; }
echo "Android test target: $SERIAL"
(cd "$ROOT/android-client-shell" && ANDROID_SERIAL="$SERIAL" ./gradlew connectedDebugAndroidTest --no-daemon)
echo 'PASS Full local smoke including connected Android tests.'

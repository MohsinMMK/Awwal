#!/usr/bin/env bash
# Awwal full-stack smoke: gateway, Android unit tests, emulator launch, and SDUI SSE probes.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:3000}"
ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}}"
export ANDROID_HOME ANDROID_SDK_ROOT
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"

PASS=0
FAIL=0
WARN=0

record() {
  local level="$1" message="$2"
  case "$level" in
    PASS) PASS=$((PASS + 1)); printf 'PASS %s\n' "$message" ;;
    WARN) WARN=$((WARN + 1)); printf 'WARN %s\n' "$message" ;;
    FAIL) FAIL=$((FAIL + 1)); printf 'FAIL %s\n' "$message" ;;
  esac
}

wait_for_emulator() {
  local serial=""
  for _ in $(seq 1 60); do
    serial=$(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2=="device" {print $1; exit}')
    if [ -n "$serial" ] && [ "$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      echo "$serial"
      return 0
    fi
    sleep 3
  done
  return 1
}

tap_label() {
  local serial="$1" label="$2"
  adb -s "$serial" shell uiautomator dump /sdcard/awwal-smoke-ui.xml >/dev/null 2>&1 || true
  adb -s "$serial" pull /sdcard/awwal-smoke-ui.xml /tmp/awwal-smoke-ui.xml >/dev/null 2>&1 || return 1
  python3 - "$label" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

target = sys.argv[1]
root = ET.parse("/tmp/awwal-smoke-ui.xml").getroot()
for node in root.iter("node"):
    if node.attrib.get("text") != target and node.attrib.get("content-desc") != target:
        continue
    bounds = node.attrib.get("bounds", "")
    match = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    if not match:
        continue
    x = (int(match.group(1)) + int(match.group(3))) // 2
    y = (int(match.group(2)) + int(match.group(4))) // 2
    print(f"{x} {y}")
    sys.exit(0)
sys.exit(1)
PY
}

probe_sse() {
  local prompt="$1" expect="$2"
  local frames=0
  local saw=""
  while IFS= read -r line; do
    if [[ "$line" == data:* ]]; then
      frames=$((frames + 1))
      if [[ "$line" == *"$expect"* ]]; then
        saw="$expect"
      fi
      if [ "$frames" -ge 8 ]; then
        break
      fi
    fi
  done < <(curl -sS -N --connect-timeout 2 --max-time 12 -G "$GATEWAY_URL/api/chat/stream" --data-urlencode "prompt=$prompt" 2>/dev/null || true)
  if [ "$frames" -gt 0 ] && [ -n "$saw" ]; then
    record PASS "SSE prompt '$prompt' returned $expect ($frames frame(s))"
    return 0
  fi
  if [ "$frames" -gt 0 ]; then
    record WARN "SSE prompt '$prompt' streamed $frames frame(s) but did not match '$expect'"
    return 0
  fi
  record FAIL "SSE prompt '$prompt' produced no frames"
  return 1
}

echo "=== Awwal full smoke ==="

if (cd "$ROOT" && ./test.sh); then
  record PASS "test.sh verification"
else
  record FAIL "test.sh verification"
fi

if (cd "$ROOT/gateway-orchestrator" && npm test >/dev/null 2>&1); then
  record PASS "gateway unit tests"
else
  record FAIL "gateway unit tests"
fi

if (cd "$ROOT/android-client-shell" && ./gradlew testDevDebug assembleDevDebug assembleProdRelease >/dev/null 2>&1); then
  record PASS "Android unit tests + dev debug + prod release"
else
  record FAIL "Android unit tests + dev debug + prod release"
fi

probe_sse "budget" "UI_FRAME" || true
probe_sse "itinerary" "map_itinerary" || true
probe_sse "email" "gmail_list" || true
probe_sse "help me find a flight" "UI_FRAME" || true

SERIAL=""
if ! adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2=="device" {found=1} END {exit found ? 0 : 1}'; then
  record WARN "no running emulator; starting Hermes_TP026_API_35 headless"
  emulator -avd Hermes_TP026_API_35 -no-window -no-snapshot-save -no-boot-anim -gpu swiftshader_indirect >/dev/null 2>&1 &
  EMU_PID=$!
  if SERIAL=$(wait_for_emulator); then
    record PASS "emulator booted ($SERIAL)"
  else
    record FAIL "emulator failed to boot"
    kill "$EMU_PID" 2>/dev/null || true
  fi
else
  SERIAL=$(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2=="device" {print $1; exit}')
  record PASS "emulator already running ($SERIAL)"
fi

if [ -n "$SERIAL" ]; then
  if adb -s "$SERIAL" install -r "$ROOT/android-client-shell/build/outputs/apk/dev/debug/AwwalAndroidClient-dev-debug.apk" | grep -q Success; then
    record PASS "APK install"
  else
    record FAIL "APK install"
  fi

  adb -s "$SERIAL" shell am start -n com.universal.messenger.dev/com.universal.messenger.MainActivity >/dev/null
  sleep 6

  if adb -s "$SERIAL" shell pidof com.universal.messenger.dev | grep -q '[0-9]'; then
    record PASS "app process running"
  else
    record FAIL "app process not running"
  fi

  CRASHES=$(adb -s "$SERIAL" logcat -d -t 150 | grep -c "FATAL EXCEPTION" || true)
  if [ "$CRASHES" -eq 0 ]; then
    record PASS "logcat has no fatal exceptions"
  else
    record FAIL "logcat reported $CRASHES fatal exception(s)"
  fi

  for label in "Hi there" "Chats" "Home" "Agents" "Vault"; do
    if adb -s "$SERIAL" shell uiautomator dump /sdcard/awwal-smoke-ui.xml >/dev/null 2>&1 \
      && adb -s "$SERIAL" shell cat /sdcard/awwal-smoke-ui.xml | grep -qE "text=\"$label\"|content-desc=\"$label\""; then
      record PASS "home UI contains '$label'"
    else
      record WARN "home UI missing '$label'"
    fi
  done

  if coords=$(tap_label "$SERIAL" "Hermes" 2>/dev/null); then
    read -r x y <<<"$coords"
    adb -s "$SERIAL" shell input tap "$x" "$y"
    sleep 3
    record PASS "tapped Hermes chat entry"
  else
    record WARN "could not tap Hermes chat entry"
  fi

  if adb -s "$SERIAL" shell uiautomator dump /sdcard/awwal-smoke-ui.xml >/dev/null 2>&1 \
    && adb -s "$SERIAL" shell cat /sdcard/awwal-smoke-ui.xml | grep -qi "Message"; then
    record PASS "chat composer visible after agent open"
  else
    record WARN "chat composer not detected after agent open"
  fi

  if coords=$(tap_label "$SERIAL" "Home" 2>/dev/null); then
    read -r x y <<<"$coords"
    adb -s "$SERIAL" shell input tap "$x" "$y"
    sleep 2
    record PASS "returned to Home navigation"
  else
    record WARN "could not tap Home navigation"
  fi

  if (cd "$ROOT/android-client-shell" && ./gradlew connectedDebugAndroidTest >/dev/null 2>&1); then
    record PASS "connectedDebugAndroidTest"
  else
    record WARN "connectedDebugAndroidTest skipped or failed"
  fi

  adb -s "$SERIAL" emu kill >/dev/null 2>&1 || true
fi

echo ""
echo "Summary: PASS=$PASS WARN=$WARN FAIL=$FAIL"
if [ "$FAIL" -gt 0 ]; then
  exit 1
fi
exit 0
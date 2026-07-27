#!/usr/bin/env bash

# Awwal - Quick Test Utility
# Fast, honest local verification for gateway SSE and Android build availability.

set -u

GREEN='\033[0;32m'
CYAN='\033[0;36m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

GATEWAY_URL="${GATEWAY_URL:-http://localhost:3000}"
GATEWAY_API_KEY="${GATEWAY_API_KEY:-}"
GATEWAY_AUTH_HEADER=()
if [ -n "$GATEWAY_API_KEY" ]; then
    GATEWAY_AUTH_HEADER=(-H "Authorization: Bearer $GATEWAY_API_KEY")
fi
SSE_PROMPT="${SSE_PROMPT:-budget}"
SSE_TIMEOUT="${SSE_TIMEOUT:-8}"
SSE_MAX_FRAMES="${SSE_MAX_FRAMES:-6}"
OPEN_BROWSER=0
FAILURES=0
WARNINGS=0
PASS_COUNT=0
RESULTS=()

prepend_path_if_dir() {
    local dir="$1"
    if [ -d "$dir" ] && [[ ":$PATH:" != *":$dir:"* ]]; then
        PATH="$dir:$PATH"
    fi
}

bootstrap_android_sdk_path() {
    local sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    local homebrew_sdk="/opt/homebrew/share/android-commandlinetools"

    if [ -z "$sdk_root" ] && [ -d "$homebrew_sdk" ]; then
        sdk_root="$homebrew_sdk"
        export ANDROID_HOME="$sdk_root"
        export ANDROID_SDK_ROOT="$sdk_root"
    fi

    if [ -n "$sdk_root" ]; then
        prepend_path_if_dir "$sdk_root/platform-tools"
        prepend_path_if_dir "$sdk_root/emulator"
        prepend_path_if_dir "$sdk_root/cmdline-tools/latest/bin"
        prepend_path_if_dir "$sdk_root/tools/bin"
    fi

    prepend_path_if_dir "/opt/homebrew/share/android-commandlinetools/platform-tools"
    prepend_path_if_dir "/opt/homebrew/share/android-commandlinetools/emulator"
    prepend_path_if_dir "/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin"
    prepend_path_if_dir "/opt/homebrew/bin"
    export PATH
}

bootstrap_android_sdk_path

print_emulator_smoke() {
    cat <<'SMOKE'
Android Emulator Visual Smoke

PATH bootstrap:
  ./test.sh adds Homebrew Android SDK tools when present:
    /opt/homebrew/share/android-commandlinetools/platform-tools
    /opt/homebrew/share/android-commandlinetools/emulator
    /opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin

Prerequisites:
  java -version
  adb version
  avdmanager list avd
  emulator -list-avds
  cd android-client-shell && ./gradlew assembleDebug
  ls -la build/outputs/apk/debug/AwwalAndroidClient-debug.apk

Run/install:
  adb devices
  cd android-client-shell && ./gradlew installDebug
  adb shell monkey -p com.universal.messenger 1

Direct APK install fallback:
  adb install -r android-client-shell/build/outputs/apk/debug/AwwalAndroidClient-debug.apk
  adb shell monkey -p com.universal.messenger 1

Checklist:
  - Clean install shows the Home empty state and the floating dock.
  - Dock is visible on Home/Agents/Settings and hidden in Chat.
  - Home -> Chat -> toolbar Up restores Home and its dock.
  - Agents -> Chat -> system/gesture Back restores Agents without finishing the Activity.
  - Root Back exits to the launcher; session switching does not add nested Chat history.
  - Expanded windows show inbox + detail and preserve the selected agent/session on resize.
  - Setup follows Sign in -> Add VPS/Connect -> Install -> Verify -> Chat.
  - Sending "hi" streams a real connected-agent response or shows a clear failure.
  - Runtime activity, approvals, stop, retry, command discovery, and sharing remain usable.
  - Unsupported attachments fail visibly without OCR or other fabricated processing.
  - Light/dark themes, TalkBack state, 200% font scale, and keyboard insets remain usable.

Do not claim pass unless run on emulator/device. Missing SDK/adb/emulator/Gradle/JDK = blocker, not pass.
SMOKE
}

for arg in "$@"; do
    case "$arg" in
        --open)
            OPEN_BROWSER=1
            ;;
        --emulator-smoke)
            print_emulator_smoke
            exit 0
            ;;
        --help|-h)
            cat <<'USAGE'
Awwal test utility

Usage: ./test.sh [--open] [--emulator-smoke]

Checks:
  1. Gateway health at $GATEWAY_URL (default: http://localhost:3000)
  2. Bounded SSE sample from /api/chat/stream?prompt=$SSE_PROMPT
  3. Android build scaffold availability

Options:
  --open            Open browser console after checks
  --emulator-smoke  Print Android emulator visual smoke checklist and exit

Environment overrides:
  GATEWAY_URL     Gateway base URL
  SSE_PROMPT      Prompt used for sample stream (default: budget)
  SSE_TIMEOUT     Seconds before SSE sample times out (default: 8)
  SSE_MAX_FRAMES  Max SSE data frames to print (default: 6)

Exit codes:
  0 = gateway/SSE passed; warnings may exist
  1 = gateway or SSE verification failed
USAGE
            exit 0
            ;;
        *)
            echo -e "${RED}FAIL${NC} Unknown argument: $arg"
            echo "Run ./test.sh --help for usage."
            exit 1
            ;;
    esac
done

record() {
    local level="$1"
    local name="$2"
    local message="$3"

    RESULTS+=("$level|$name|$message")
    case "$level" in
        PASS)
            PASS_COUNT=$((PASS_COUNT + 1))
            echo -e "${GREEN}PASS${NC} $name — $message"
            ;;
        WARN)
            WARNINGS=$((WARNINGS + 1))
            echo -e "${YELLOW}WARN${NC} $name — $message"
            ;;
        FAIL)
            FAILURES=$((FAILURES + 1))
            echo -e "${RED}FAIL${NC} $name — $message"
            ;;
    esac
}

print_header() {
    echo -e "${CYAN}====================================================${NC}"
    echo -e "${CYAN}   Awwal - Verification Tool                       ${NC}"
    echo -e "${CYAN}====================================================${NC}"
}

check_gateway() {
    echo -e "\n${CYAN}[1/3] Gateway health${NC}"
    local status
    status=$(curl -sS -o /dev/null -w "%{http_code}" --connect-timeout 2 --max-time 4 "$GATEWAY_URL/" 2>/dev/null)
    if [ -z "$status" ]; then
        status="000"
    fi

    if [ "$status" = "200" ]; then
        record PASS "Gateway" "$GATEWAY_URL responded HTTP 200"
        return 0
    fi

    record FAIL "Gateway" "$GATEWAY_URL unavailable (HTTP $status). Start it with: cd gateway-orchestrator && npm start"
    return 1
}

print_frame() {
    local json="$1"

    if command -v jq >/dev/null 2>&1; then
        local type text activity thought connector title
        type=$(printf "%s" "$json" | jq -r '.type // empty' 2>/dev/null)
        case "$type" in
            TEXT_FRAME)
                text=$(printf "%s" "$json" | jq -r '.payload.text // empty' 2>/dev/null)
                printf "  ${GREEN}TEXT${NC} %s\n" "$text"
                ;;
            THOUGHT_FRAME)
                activity=$(printf "%s" "$json" | jq -r '.payload.activity // empty' 2>/dev/null)
                thought=$(printf "%s" "$json" | jq -r '.payload.thought // empty' 2>/dev/null)
                connector=$(printf "%s" "$json" | jq -r '.payload.connector // empty' 2>/dev/null)
                printf "  ${YELLOW}THOUGHT${NC} [%s] %s (%s)\n" "$connector" "$activity" "$thought"
                ;;
            UI_FRAME)
                title=$(printf "%s" "$json" | jq -r '.payload.schema.title // .payload.title // "Interactive SDUI Widget"' 2>/dev/null)
                printf "  ${CYAN}UI${NC} %s\n" "$title"
                ;;
            *)
                printf "  FRAME %s\n" "$json"
                ;;
        esac
    else
        printf "  FRAME %s\n" "$json"
    fi
}

check_sse() {
    echo -e "\n${CYAN}[2/3] Bounded SSE sample${NC}"
    echo "Prompt: \"$SSE_PROMPT\"; timeout: ${SSE_TIMEOUT}s; max frames: $SSE_MAX_FRAMES"

    local frames=0
    local stream_url="$GATEWAY_URL/api/chat/stream?prompt=$SSE_PROMPT"

    while IFS= read -r line; do
        if [[ "$line" == data:* ]]; then
            local json="${line#data: }"
            frames=$((frames + 1))
            print_frame "$json"
            if [ "$frames" -ge "$SSE_MAX_FRAMES" ]; then
                break
            fi
        fi
    done < <(curl -sS -N --connect-timeout 2 --max-time "$SSE_TIMEOUT" "${GATEWAY_AUTH_HEADER[@]}" "$stream_url" 2>/dev/null)

    if [ "$frames" -gt 0 ]; then
        record PASS "SSE" "received $frames frame(s) from $stream_url"
        return 0
    fi

    record FAIL "SSE" "no data frames received from $stream_url within ${SSE_TIMEOUT}s"
    return 1
}

check_small_talk() {
    echo -e "\n${CYAN}[2b] Small talk sanity${NC}"

    if ! command -v node >/dev/null 2>&1; then
        record WARN "Greeting" "node unavailable; skipped hi-response sanity check"
        return 0
    fi

    local stream_url="$GATEWAY_URL/api/chat/stream?prompt=hi"
    local parsed
    parsed=$(curl -sS -N --connect-timeout 2 --max-time "$SSE_TIMEOUT" "${GATEWAY_AUTH_HEADER[@]}" "$stream_url" 2>/dev/null | node --input-type=module -e '
import readline from "node:readline";

const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
let frames = 0;
let text = "";

for await (const line of rl) {
  if (!line.startsWith("data: ")) continue;
  frames += 1;

  try {
    const json = JSON.parse(line.slice(6));
    if (!text && json.type === "TEXT_FRAME") {
      text = json.payload?.text || "";
    }
  } catch {
    // ignore malformed frames in the smoke parser
  }
}

console.log(JSON.stringify({ frames, text }));
')

    local frames text
    frames=$(printf "%s" "$parsed" | node -e 'const fs = require("node:fs"); const data = JSON.parse(fs.readFileSync(0, "utf8") || "{}"); process.stdout.write(String(data.frames ?? 0));' 2>/dev/null || echo 0)
    text=$(printf "%s" "$parsed" | node -e 'const fs = require("node:fs"); const data = JSON.parse(fs.readFileSync(0, "utf8") || "{}"); process.stdout.write(String(data.text ?? ""));' 2>/dev/null || echo "")

    if [ "$frames" -gt 0 ] && printf "%s" "$text" | grep -Eqi '^(Hi there\.|Hi, I.m .*connected through the Awwal (agent gateway|bridge))'; then
        record PASS "Greeting" "prompt 'hi' returns a connected-agent greeting (${frames} frame(s))"
        return 0
    fi

    record FAIL "Greeting" "prompt 'hi' did not return the expected connected-agent greeting"
    return 1
}

check_android() {
    echo -e "\n${CYAN}[3/3] Android build availability${NC}"

    if command -v adb >/dev/null 2>&1; then
        local adb_devices
        adb_devices=$(adb devices 2>/dev/null | awk 'NR > 1 && NF { count++ } END { print count + 0 }')
        if [ "$adb_devices" -gt 0 ]; then
            record PASS "Android SDK" "adb found at $(command -v adb); $adb_devices device(s) visible"
        else
            record WARN "Android SDK" "adb found at $(command -v adb); no emulator/device attached"
        fi
    else
        record WARN "Android SDK" "adb unavailable; install Android SDK platform-tools or set ANDROID_HOME/ANDROID_SDK_ROOT"
    fi

    local root_gradlew="./gradlew"
    local app_gradlew="android-client-shell/gradlew"
    local root_settings=""
    local app_settings=""
    local app_build="android-client-shell/build.gradle.kts"

    [ -f "settings.gradle.kts" ] && root_settings="settings.gradle.kts"
    [ -f "settings.gradle" ] && root_settings="settings.gradle"
    [ -f "android-client-shell/settings.gradle.kts" ] && app_settings="android-client-shell/settings.gradle.kts"
    [ -f "android-client-shell/settings.gradle" ] && app_settings="android-client-shell/settings.gradle"

    if [ -x "$app_gradlew" ]; then
        if [ -n "$app_settings" ] || [ -n "$root_settings" ]; then
            record PASS "Android build" "wrapper found at $app_gradlew; run: cd android-client-shell && ./gradlew assembleDebug"
        else
            record WARN "Android build" "$app_gradlew exists, but settings.gradle(.kts) missing; restore scaffold before assembleDebug"
        fi
        return 0
    fi

    if [ -x "$root_gradlew" ]; then
        if [ -n "$root_settings" ]; then
            record PASS "Android build" "root wrapper/settings found; run: ./gradlew :android-client-shell:assembleDebug"
        else
            record WARN "Android build" "root gradlew exists, but settings.gradle(.kts) missing; restore scaffold before assembleDebug"
        fi
        return 0
    fi

    if [ -f "$app_build" ]; then
        if [ -n "$app_settings" ] || [ -n "$root_settings" ]; then
            record WARN "Android build" "settings scaffold found (${app_settings:-$root_settings}), but Gradle wrapper missing; restore android-client-shell/gradlew before claiming Android build pass"
        else
            record WARN "Android build" "$app_build exists, but Gradle wrapper/settings scaffold missing; restore gradlew + settings.gradle(.kts) before claiming Android build pass"
        fi
    else
        record WARN "Android build" "android-client-shell build file missing; restore Android scaffold before build verification"
    fi
}

maybe_open_browser() {
    if [ "$OPEN_BROWSER" -ne 1 ]; then
        echo -e "\nBrowser launch skipped. Use ${CYAN}./test.sh --open${NC} to open $GATEWAY_URL after checks."
        return 0
    fi

    if [ -n "${CI:-}" ]; then
        record WARN "Browser" "CI environment detected; not opening browser"
        return 0
    fi

    if command -v open >/dev/null 2>&1; then
        open "$GATEWAY_URL/"
        record PASS "Browser" "opened $GATEWAY_URL"
        return 0
    fi

    record WARN "Browser" "open command unavailable; visit $GATEWAY_URL manually"
}

print_summary() {
    echo -e "\n${CYAN}Summary${NC}"
    printf "  PASS: %s\n" "$PASS_COUNT"
    printf "  WARN: %s\n" "$WARNINGS"
    printf "  FAIL: %s\n" "$FAILURES"

    if [ "$FAILURES" -gt 0 ]; then
        echo -e "${RED}Verification failed.${NC} Fix FAIL items above, then rerun ./test.sh."
    elif [ "$WARNINGS" -gt 0 ]; then
        echo -e "${YELLOW}Verification passed with warnings.${NC} Warnings are honest gaps, not hidden success."
    else
        echo -e "${GREEN}Verification passed.${NC}"
    fi
}

check_agents_api() {
    echo -e "\n${CYAN}[2c] Connected agents sanity${NC}"

    local response
    response=$(curl -sS --connect-timeout 2 --max-time 4 "${GATEWAY_AUTH_HEADER[@]}" "$GATEWAY_URL/api/agents" 2>/dev/null || echo "")
    if printf "%s" "$response" | grep -q '"agents"'; then
        record PASS "Agents API" "connected agents endpoint returned a payload"
        return 0
    fi

    record FAIL "Agents API" "connected agents endpoint did not return the expected payload"
    return 1
}

check_action_route() {
    echo -e "\n${CYAN}[2d] Action routing sanity${NC}"

    local response
    response=$(curl -sS --connect-timeout 2 --max-time 4 \
        "${GATEWAY_AUTH_HEADER[@]}" \
        -H 'Content-Type: application/json' \
        -d '{"agentId":"hermes","sessionId":"default","action":"summarize_email","payload":{"sender":"Alex","subject":"Trip"}}' \
        "$GATEWAY_URL/api/chat/action" 2>/dev/null || echo "")

    if printf "%s" "$response" | grep -q '"success":true' && printf "%s" "$response" | grep -q '"text"'; then
        record PASS "Action route" "gateway action proxy returned a success payload"
        return 0
    fi

    record FAIL "Action route" "gateway action proxy did not return the expected success payload"
    return 1
}

print_header
if check_gateway; then
    check_sse
    check_small_talk
    check_agents_api
    check_action_route
else
    record FAIL "SSE" "skipped because gateway health failed"
fi
check_android
maybe_open_browser
print_summary

if [ "$FAILURES" -gt 0 ]; then
    exit 1
fi
exit 0

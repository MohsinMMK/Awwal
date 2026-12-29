#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
ANDROID_ROOT="$ROOT/android-client-shell"
APK=$(find "$ANDROID_ROOT/build/outputs/apk/release" -name '*.apk' -type f ! -name '*-unsigned.apk' | head -n 1)
MAPPING_ROOT="$ANDROID_ROOT/build/outputs/mapping/release"

[[ -n "$APK" && -s "$APK" ]] || {
  echo "Release APK is missing." >&2
  exit 1
}
for artifact in mapping.txt seeds.txt usage.txt configuration.txt; do
  [[ -s "$MAPPING_ROOT/$artifact" ]] || {
    echo "R8 release artifact is missing: $artifact" >&2
    exit 1
  }
done

apk_entries=$(unzip -Z1 "$APK")
grep -Fxq 'assets/dexopt/baseline.prof' <<<"$apk_entries" || {
  echo "Release APK is missing assets/dexopt/baseline.prof." >&2
  exit 1
}
grep -Fxq 'assets/dexopt/baseline.profm' <<<"$apk_entries" || {
  echo "Release APK is missing assets/dexopt/baseline.profm." >&2
  exit 1
}

main_preview_file=$(
  find "$ANDROID_ROOT/src/main/java/com/universal/messenger/ui/preview" -type f -print -quit 2>/dev/null || true
)
[[ -z "$main_preview_file" ]] || {
  echo "Compose preview fixtures must remain in the debug source set." >&2
  exit 1
}

banned_symbols=(
  'MockStreamSource'
  'StreamSourceMode'
  'AWWAL_ALLOW_MOCK_STREAM_FALLBACK'
  'HermesMockOcr'
  'FileOcrCard'
  'GoogleApprovalCard'
)
for symbol in "${banned_symbols[@]}"; do
  # grep exits 0 on a match, 1 on none and 2 on an error; an error must not read as "not found".
  status=0
  grep -rFq -- "$symbol" \
    "$ANDROID_ROOT/src/main" \
    "$ANDROID_ROOT/src/release/generated/baselineProfiles" \
    "$MAPPING_ROOT/mapping.txt" \
    "$MAPPING_ROOT/seeds.txt" || status=$?
  if (( status > 1 )); then
    echo "Unable to scan the release for retired symbols (grep exit $status)" >&2
    exit 1
  fi
  if (( status == 0 )); then
    echo "Release structure still references retired symbol: $symbol" >&2
    exit 1
  fi
done

echo "Android release structure verified."

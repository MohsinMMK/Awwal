# TP-016 Step 2 Plan

- Run `./test.sh` from repo root and inspect PASS/WARN/FAIL output.
- If Android section still says no settings scaffold while `android-client-shell/settings.gradle.kts` exists, update `test.sh` so it distinguishes:
  - build file missing
  - settings missing
  - wrapper missing
  - wrapper present but build failing
- Treat gateway health/SSE failures as external service availability unless caused by TP-016 Android scaffold edits; do not mask them.
- Run `cd android-client-shell && ./gradlew assembleDebug` exactly. Since wrapper is absent by documented blocker, expected result is `/bin/bash: ./gradlew: No such file or directory`; record exact output/status in STATUS.
- Re-run `./test.sh` after any script fix so Android status reflects restored settings plus wrapper blocker truthfully.

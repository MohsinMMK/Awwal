# R001 Plan Review — Step 1 Install/launch smoke path

Verdict: **Approve with required notes**

Plan fits TP-024. Step 0 found `adb`/`emulator` missing, Java present, debug APK exists. Step 1 should take blocker-doc path unless target appears.

Required adjustments:
- Update stale docs. `agents.md` currently says Java Runtime missing and Gradle blocked; Step 0 says Java exists and APK exists. Replace with current blocker: `adb`/`emulator` missing on PATH, no connected target verified, APK at `android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk`.
- Do not claim smoke pass. No `adb` means no install/launch evidence.
- Prefer docs + checklist over automation. `test.sh --emulator-smoke` already exists; modify only if adding current APK path/blocker makes it clearer. No long-running emulator start.
- Include exact future commands:
  - `adb devices`
  - `adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk` or `cd android-client-shell && ./gradlew installDebug`
  - `adb shell monkey -p com.universal.messenger 1`
- Update `taskplane-tasks/CONTEXT.md` discovery from old TP-019 state to TP-024 current state.
- Keep Step 2 verification explicit: run `./test.sh`; record gateway failures/warnings honestly if gateway not running.

No blocker to proceed.

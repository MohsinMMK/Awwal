# Review R001 — Plan Step 1: Visual smoke checklist

Verdict: APPROVED

Findings: none blocking.

Notes:
- Plan matches Step 1 scope: document emulator smoke path, MVP surface checklist, safe/non-flaky helper posture, actual blocker.
- Blocker wording must stay honest: no Android SDK/adb/emulator/sdkmanager, no `$HOME/Library/Android/sdk`, no Gradle wrapper/system Gradle/JDK. Do not claim emulator/install/build pass.
- Checklist should include exact commands for future runnable path, e.g. SDK/adb/emulator checks, `assembleDebug`, emulator boot, `adb install`, `adb shell monkey` or manual launch, plus expected APK path.
- Include observable pass/fail criteria for each MVP surface: launcher/chat shell, agent picker, mock streaming, thoughts, input/send, file/OCR, SDUI/Google cards, offline/error/no-agent if reachable.
- If editing `test.sh`, keep helper bounded and read-only. Environment reporting OK; no emulator auto-start or long-running automation.
- Ensure final task still updates `taskplane-tasks/CONTEXT.md` per documentation requirements, even if Step 1 mainly edits `agents.md`.

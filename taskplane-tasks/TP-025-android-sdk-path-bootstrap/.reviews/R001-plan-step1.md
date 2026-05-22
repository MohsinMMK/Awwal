# R001 Plan Review — Step 1: Deterministic SDK path bootstrap

Verdict: **APPROVE WITH GUARDRAILS**

Plan matches task scope: scripts/docs only, deterministic Android SDK discovery, no normal-test emulator dependency.

## Must keep

- Prefer env first: `ANDROID_HOME`, `ANDROID_SDK_ROOT`, existing `PATH`.
- Add Homebrew fallback: `/opt/homebrew/share/android-commandlinetools`.
- Resolve tools into vars/functions: `ADB`, `SDKMANAGER`, `AVDMANAGER`, `EMULATOR`.
- Use resolved `adb` for `adb devices`; do not require user interactive shell PATH.
- Keep `./test.sh` non-blocking when no device/emulator exists. Warn, not fail.
- Update docs with exact PATH export, including:
  - `platform-tools`
  - `cmdline-tools/latest/bin`
  - emulator dir only if installed/available

## Risks / gaps

1. `emulator` not present at checked Homebrew path now. Plan must not imply emulator resolved unless file exists.
2. Current `--emulator-smoke` only prints raw `adb`/`emulator` commands. Step should either:
   - print resolved command paths / PATH export, or
   - run helper checks using resolved vars before checklist.
3. Avoid hardcoding only `/opt/homebrew/share/android-commandlinetools`. Intel/Homebrew or custom installs need env/PATH fallback.
4. Normal `./test.sh` must not become flaky by running `adb devices` as hard fail. Missing SDK/device should be WARN unless explicit smoke mode.

## Suggested acceptance checks

- Run with stripped PATH and confirm script finds Homebrew `adb`:
  `env PATH="/usr/bin:/bin" ./test.sh --emulator-smoke`
- Confirm `adb devices` can run via resolved path.
- Confirm standard `./test.sh` still only fails gateway/SSE failures, not missing device.
- Confirm docs mention exact one-line export.

## Review result

Proceed. Implement small helper, env-first discovery, honest WARN behavior, docs update. No app runtime changes.

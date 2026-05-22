# R002 Plan Review — Step 2 Testing & Verification

Verdict: REQUEST_CHANGES

Plan covers required task checklist, but misses core regression target: SDK tools discoverable without interactive shell PATH.

Required additions:
- Run normal verification from PATH-stripped shell, e.g. `env -i HOME="$HOME" PATH="/usr/bin:/bin:/usr/sbin:/sbin" GATEWAY_URL=... ./test.sh` or equivalent. Confirms repo bootstrap, not user shell.
- Verify `adb` path in `./test.sh` output resolves to Homebrew fallback when platform-tools absent from input PATH.
- Verify `sdkmanager`, `avdmanager`, and `emulator` discoverable after bootstrap, not only printed in docs/checklist. Current `./test.sh --emulator-smoke` prints instructions; it does not prove commands resolve.
- Run `./test.sh --emulator-smoke` and record that it is docs/checklist mode unless device/AVD exists. Do not mark visual smoke pass without emulator/device.
- Run `cd android-client-shell && ./gradlew assembleDebug`; if failure is environment-caused, record exact error/status in `STATUS.md`, else fix caused failure.
- Include quick doc grep for exact PATH export in `agents.md` and SDK status in `taskplane-tasks/CONTEXT.md`.

Risk:
- Without stripped-PATH command check, implementation may work only because current agent shell already has Android tools. That fails mission.

Approve after plan adds above verification bullets.

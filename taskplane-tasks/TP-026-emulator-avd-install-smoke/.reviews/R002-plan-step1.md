# Plan Review: Step 1 Emulator/device install smoke

Verdict: Needs changes.

Findings:

1. `adb wait-for-device` can hang unbounded. Plan says boot is timeboxed, but command waits forever before 180s `sys.boot_completed` poll starts. Wrap wait itself in bounded loop/timeout, then capture blocker output if device never appears.

2. Emulator lifecycle cleanup missing. Plan starts emulator in background but does not say when to stop it or how to clean up PID on failure. Add `adb emu kill` or tracked PID cleanup after install/launch evidence, without deleting AVD/global SDK content.

3. Blocker evidence format still loose. Step says capture exact blocker in docs/context, but plan should name exact files to update (`STATUS.md`, `taskplane-tasks/CONTEXT.md`, `agents.md`) and include command + exit/output snippet for SDK install, AVD create, boot, install, launch.

R001 fixes present:
- Concrete command path added.
- Deterministic AVD name added.
- Non-destructive AVD guard added.
- Install/launch evidence criteria added.
- `./test.sh` default stays non-blocking.

Required plan updates:
- Replace raw `adb wait-for-device` with bounded wait, e.g. loop `adb devices` up to 180s or platform-safe timeout.
- Track emulator PID and stop emulator after smoke/blocker capture.
- State exact documentation targets and evidence fields before execution.

Proceed after bounded wait + cleanup + evidence target details added.

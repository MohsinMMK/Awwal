# Taskplane context (archived)

**Status:** Archived — last active task lane ended at TP-027 (2026-05-22).

This file previously tracked incremental MVP discoveries (Compose shell split, SDUI contract, Gradle wrapper, KSP migration, emulator smoke). That work is merged into the main codebase. Do not update this file for new features; update [`agents.md`](../agents.md) and [`docs/`](../docs/) instead.

## Artifact hygiene (still applies)

**Keep:** `taskplane-tasks/TP-*/PROMPT.md`, `STATUS.md`, `.DONE` — task history.

**Ignore in git hygiene checks:** `.taskplane/`, `.task-wrap-up`, pid/lock files, task-local `tmp/` or `runtime/` (see root `.gitignore`).

**Do not delete without approval:** `.pi/`, `.antigravitycli/`, or other user tool directories.
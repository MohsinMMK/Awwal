# Taskplane task archive

Completed scaffolding tasks from the Hermes Android MVP build (TP-001 through TP-027). These folders are **historical reference only** — they are not the source of truth for current architecture or operator workflows.

**Use instead:**

- [`agents.md`](../agents.md) — system manual, deployment, and testing
- [`docs/production-readiness-plan.md`](../docs/production-readiness-plan.md) — active production roadmap
- [`docs/android-apk-release-flow.md`](../docs/android-apk-release-flow.md) — CI APK workflow

Each task folder may contain `PROMPT.md`, `STATUS.md`, and a `.DONE` marker. Review subfolders (`.reviews/`) were removed during repo hygiene because they duplicated automated review output and referenced stale artifact names (for example `HermesAndroidClient-debug.apk`).
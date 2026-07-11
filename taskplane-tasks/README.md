# Taskplane task archive — DO NOT IMPLEMENT

**Status: historical only.** Completed scaffolding from an early Hermes-named Android MVP (TP-001 through TP-027).

## Agent rules

- **Do not** open these folders to implement features, fix failures, or “finish” tasks.
- **Do not** use APK names, package paths, or Gradle commands found here as live truth.
  Historical artifact names such as `HermesAndroidClient-debug.apk` are **obsolete**.
- **Do not** treat “Hermes” in these prompts as the product name. The product is **Awwal**.
  Hermes is only an optional connected agent behind the gateway.

## Use instead (authoritative)

| Doc | Purpose |
| --- | --- |
| [`agents.md`](../agents.md) | Product identity, version, architecture, agent operating rules |
| [`android-client-shell/README.md`](../android-client-shell/README.md) | Current Android module |
| [`docs/android-apk-release-flow.md`](../docs/android-apk-release-flow.md) | Production APK / GitHub Release flow |
| [`docs/production-readiness-plan.md`](../docs/production-readiness-plan.md) | Production roadmap |
| [`deploy/khanect/ANDROID_CONNECT.md`](../deploy/khanect/ANDROID_CONNECT.md) | Phone ↔ production gateway |

Each task folder may contain `PROMPT.md`, `STATUS.md`, and a `.DONE` marker for archaeology only.

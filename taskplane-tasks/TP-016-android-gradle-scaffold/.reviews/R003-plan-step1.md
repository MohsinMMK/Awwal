# Review R003: Plan Step 1 — Restore build scaffold

Verdict: **APPROVE**

## Findings

1. **Prior review blockers addressed.** Plan now names `settings.gradle.kts` shape, version catalog strategy, plugin versions, wrapper provenance, manifest/proguard scope limits, and exact verification commands.

2. **Plugin alignment sane.** Adding catalog for existing aliases plus `org.jetbrains.kotlin.plugin.compose` fits Kotlin `2.0.21`; removing legacy `composeOptions.kotlinCompilerExtensionVersion` avoids Kotlin 2 Compose compiler mismatch.

3. **Wrapper path honest.** No local JDK/Gradle means wrapper generation not feasible. Plan avoids fabricated `gradle-wrapper.jar` and gives actionable recovery command/version. Scaffold remains incomplete, but blocker path matches prompt allowance.

4. **Scope control good.** Plan does not add out-of-scope manifest/proguard or nonexistent `.MainActivity`. Build may still fail after scaffold due app files, but plan will log this truthfully instead of claiming success.

5. **Verification adequate.** Commands are exact: `./gradlew assembleDebug`, `java -version`, `gradle -v`, later `./test.sh`. Expected failure logging required.

## Required follow-through

- Update `STATUS.md` after implementation with exact files changed and exact command failures.
- Do not mark scaffold “restored” if wrapper absent; mark explicit blocker.
- Keep `./test.sh` result truthful; no fake pass.


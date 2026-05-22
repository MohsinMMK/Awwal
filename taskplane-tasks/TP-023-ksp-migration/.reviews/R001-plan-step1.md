# Review R001 — Plan Step 1: Migrate annotation processing to KSP

Verdict: **APPROVE WITH GUARDRAILS**

Plan matches task scope. Current module has one processor path: Room compiler via `kapt("androidx.room:room-compiler:2.7.0-alpha04")`; no Hilt plugin applied. KSP migration should be small and reversible.

Required implementation details:
- Add version alias: `ksp = "2.0.21-1.0.28"` for Kotlin `2.0.21`.
- Add plugin alias: `ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }`.
- Replace `alias(libs.plugins.kotlin.kapt)` with `alias(libs.plugins.ksp)` in `android-client-shell/build.gradle.kts`.
- Replace `kapt("androidx.room:room-compiler:2.7.0-alpha04")` with `ksp("androidx.room:room-compiler:2.7.0-alpha04")`.
- Remove unused `kotlin-kapt` plugin alias if no remaining consumers.
- Do not change UI, Room schema/entities, app behavior, or unrelated deps.

Risks to watch:
- Leaving `kotlin-kapt` applied keeps kapt fallback warning alive.
- KSP version must match Kotlin version exactly enough: `2.0.21-1.0.28` confirmed by preflight.
- Hilt aliases exist in catalog but module does not apply Hilt. Do not introduce Hilt changes.
- If Room schema/export warnings appear, document separately; do not expand scope unless build fails.

Step 1 plan sufficient. Proceed, then Step 2 must run `./test.sh` and `cd android-client-shell && ./gradlew assembleDebug`, or document local JDK/Android SDK blocker exactly.

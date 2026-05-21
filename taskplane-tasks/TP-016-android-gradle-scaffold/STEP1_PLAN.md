# TP-016 Step 1 Plan

## Standalone Gradle shape
- Treat `android-client-shell/` as standalone Gradle root for repeatable local Android builds.
- Add `settings.gradle.kts` with `pluginManagement` repositories (`google`, `mavenCentral`, `gradlePluginPortal`), `dependencyResolutionManagement` with `RepositoriesMode.FAIL_ON_PROJECT_REPOS`, root name `HermesAndroidClient`, and no included subprojects because existing `build.gradle.kts` is already app module at root.

## Version catalog and plugin alignment
- Preserve existing plugin aliases in `build.gradle.kts` by adding `gradle/libs.versions.toml`.
- Use versions compatible with existing build file choices:
  - Android Gradle Plugin `8.7.3`
  - Kotlin `2.0.21`
  - Kotlin serialization plugin `2.0.21`
  - Hilt plugin `2.51.1`
- Kotlin 2 uses Compose compiler Gradle plugin instead of `composeOptions.kotlinCompilerExtensionVersion`; update build file to add `alias(libs.plugins.kotlin.compose)` and remove legacy compiler extension setting.

## Wrapper provenance
- Installed `gradle` CLI is unavailable and `java -version` fails with missing Java runtime, so wrapper cannot be generated locally via `gradle wrapper`.
- Do not hand-roll or invent `gradle-wrapper.jar`.
- Document actionable blocker: install JDK 17 plus Gradle or copy wrapper from official Gradle distribution / generated project, then run `gradle wrapper --gradle-version 8.10.2` from `android-client-shell/`.
- Add wrapper properties only if no jar/script generated? No: wrapper is incomplete without jar/scripts; leave wrapper files absent and document exact blocker.

## Manifest/proguard risk
- `src/main/AndroidManifest.xml` and `proguard-rules.pro` are missing, both needed for `assembleDebug` / release config parsing.
- Add minimal manifest with package identity preserved via namespace/applicationId and `.MainActivity` launcher.
- Add empty `proguard-rules.pro` to satisfy release build file reference without changing package/module layout.

## Verification
- Run `cd android-client-shell && ./gradlew assembleDebug` if wrapper exists; otherwise run command and record exact missing wrapper failure plus Java runtime blocker.
- Run `./test.sh` in verification step.

# Review R001 — Plan Step 1

Verdict: **Changes requested**

## Findings

1. **Step 1 plan missing concrete bootstrap path.** STATUS says compatible Gradle/version and method selected, but records no version, command/source, URL, checksum, or fallback. Step needs explicit path before implementation.

2. **Pin target version in plan.** Current catalog uses AGP `8.7.3`; project context already names Gradle `8.10.2`. Plan should state `gradle-8.10.2-bin.zip` official distribution URL and why compatible.

3. **Wrapper artifact provenance not specified.** Adding `gradle-wrapper.jar` is binary change. Plan must say generated via `gradle wrapper` or copied from official Gradle distribution only, plus checksum/provenance note. Prefer `distributionSha256Sum` in `gradle-wrapper.properties` if known.

4. **Executable bit verification missing.** Plan should include `chmod +x android-client-shell/gradlew` and `git ls-files --stage android-client-shell/gradlew` or equivalent check for mode `100755`.

5. **No app-code-change guard detail.** Good requirement exists, but plan should state no edits to `build.gradle.kts`/`settings.gradle.kts` unless wrapper run exposes compatibility issue, then document separately.

## Required plan update

Add concise implementation plan with:
- exact Gradle version + official URL
- artifact generation/copy source + checksum/provenance
- files expected
- executable-bit check
- no app code changes for Step 1
- blocker path if Java/Gradle/network absent prevents safe wrapper creation

After that, Step 1 plan acceptable.

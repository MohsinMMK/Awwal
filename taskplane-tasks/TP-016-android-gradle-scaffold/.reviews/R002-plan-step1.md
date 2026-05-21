# Review R002: Plan Step 1 — Restore build scaffold

Verdict: **REVISE**

## Findings

1. **Manifest plan references missing `MainActivity`.** Repo has no `MainActivity` class. Adding launcher manifest for `.MainActivity` creates broken app entrypoint. Either add scoped `MainActivity.kt` with Compose host, or use minimal no-launcher manifest and log runnable-app follow-up.

2. **Manifest/proguard edits outside declared file scope.** Prompt file scope excludes `AndroidManifest.xml` and `proguard-rules.pro`. Plan should request/record scope amendment before editing them, or keep Step 1 within listed files and document build blocker.

3. **Wrapper strategy leaves scaffold incomplete.** Plan says no wrapper files added. Acceptable only if blocker logged with exact commands/failures, but Step 1 should not claim restored scaffold. Prefer: generate/copy wrapper from trusted official Gradle source if feasible; otherwise mark wrapper as explicit blocker and expect `./test.sh` warning/fail remains truthful.

4. **Verification wording weak.** “Run command and record missing wrapper failure” impossible if `./gradlew` absent unless command is expected shell error. Plan should name exact commands:
   - `cd android-client-shell && ./gradlew assembleDebug`
   - `java -version`
   - optional `gradle -v`
   and exact external dependency: JDK 17 + Gradle 8.10.2 or official wrapper files.

5. **Step/status consistency off.** `STATUS.md` still says current step Step 0 in progress while Step 1 in progress. Before implementation, update status to Step 1 and record plan decision/blocker path.

## Required plan updates

- Decide manifest path: scoped `MainActivity.kt`, no-launcher minimal manifest, or explicit out-of-scope blocker. Do not reference nonexistent `.MainActivity`.
- Add scope amendment if touching manifest/proguard or activity files.
- State wrapper outcome as incomplete scaffold blocker unless actual wrapper files will be added with provenance.
- Make verification commands exact and failure logging mandatory.
- Update `STATUS.md` current step before edits.

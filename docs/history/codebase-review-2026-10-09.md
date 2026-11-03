# Awwal code and CI review — 2026-10-09

This review fixes authentication, stream cleanup, persistence recovery, Android credential lifecycle, shared-file handling, and APK signer inspection, and updates compatible service, Android, build, container, and CI dependencies using official references. It simplifies smoke verification and adds regression coverage and JavaScript lint gates; Gateway and Cloud remain retired under the operator's explicit instruction, with no deployment, release tag, or APK publication.

## Changes and evidence

| Area | Problem addressed | Verification |
| --- | --- | --- |
| Cloud authentication | Access tokens survived logout; an incorrect refresh secret could revoke a session | Memory and PostgreSQL tests cover wrong secrets, rotation, logout, account deletion, and immediate access revocation |
| Android account setup | Transient refresh failures discarded login; concurrent refreshes competed; old account operations could update a new account | Serialized refresh, cancellation-safe credential commits, account revision guards, and cancellation of account jobs; unit regressions |
| Gateway selection | A device token could follow a changed Gateway origin | Instrumented regression verifies token and identity are cleared together |
| Recovery pairing | Invalid device IDs consumed recovery codes | Malformed UUID rejection followed by successful pairing with the same code |
| Persistence | One failed file write poisoned the remaining persistence queue | Failed write rejects its caller while the next queued write persists successfully |
| Readiness | Store readiness did not probe storage | File directory access and bounded PostgreSQL queries; unavailable-store test returns 503 |
| Streaming | Disconnects retained upstream reads and waiting handlers; terminal Hermes history grew indefinitely | Abort propagation, reader cancellation, handler completion, and bounded terminal retention tested; active recoverable runs are retained |
| OpenClaw stream parsing | CRLF and a final unterminated record lost response text | Fixture and assertions cover both records |
| Android sharing | Provider metadata failures could crash; metadata ran on the UI thread | Specific provider exception handling, background metadata reads, visible failure, and denied-provider instrumented regression |
| Android lifecycle | Retained ViewModels held Activity references and HTTP clients were never closed | Application context, lazy client creation, and ViewModel-owned client cleanup |
| Android updates | API 28–32 inspected archives with legacy flags, omitting modern signer metadata | Version-aware signature flags and real APK inspection across the supported overload branches |
| Smoke checks | Checks allowed incomplete response evidence and omitted failed device checks | One bounded completed SSE response; malformed, failed, or textless frames reject; connected tests and boot failure are fatal |
| Update promotion | Post-promotion check compared only the version name; generated timestamps could be incompatible with Android | Exact manifest payload comparison; signed round trip, tamper/wrong-key rejection, and invalid calendar/date-only rejection |
| Web console | Native key prompt failed before sending; simulated attachment responses implied unsupported capabilities | Labelled password field, pending-send guard, specific authentication errors, and removal of fake attachments; real local response observed at desktop and 390px mobile width with no browser errors |

Terminal Hermes retention is limited to 100 completed runs and 24 hours; bulky prompt/history buffers are released on completion. This is a bounded resource fix, not a measured phone performance claim. No physical-device timing improvement is claimed.

## Dependency decisions

Pinned versions and primary references are in [OFFICIAL_DOCUMENTATION.md](../OFFICIAL_DOCUMENTATION.md). Both Node services use Node 22.23.3 containers with immutable image digests; direct libraries and lockfiles were refreshed and ESLint correctness checks were added. Android's source version is **1.1.7 / 33**, unpublished; the Gradle, AGP, Kotlin, KSP, AndroidX, Ktor, and coroutine updates are verified through the build and tests below.

Workflow actions use verified immutable release commits. Cosign is explicitly pinned to 2.6.5 with installer 3.10.1, preserving the current signing contract and incorporating the official security backport.

Hermes retains the existing 0.20 container pin. The reviewed 0.21.6 protocol changes approvals into server-originated JSON-RPC requests and requires capability negotiation; adopting it needs a tested bridge migration, rather than only changing an image digest. Existing Android prerelease dependencies needed by the Expressive/adaptive surface remain prerelease pins; this review does not claim all libraries are stable releases.

## Verification commands

Service commands ran under Node 22.23.3 using `fnm exec --using 22`, with `TEST_GATEWAY_DATABASE_URL` and `TEST_DATABASE_URL` pointing to two owned disposable PostgreSQL databases on loopback ports 55379 and 55378. No production database was accessed or modified.

```bash
# In each service directory
fnm exec --using 22 npm run lint
fnm exec --using 22 npm test
fnm exec --using 22 npm audit
fnm exec --using 22 npm outdated --json

# Repository root: isolated Gateway, final source on port 18379
GATEWAY_URL=http://127.0.0.1:18379 fnm exec --using 22 ./test.sh
bash -n test.sh scripts/*.sh cloud-control-plane/public/install.sh cloud-control-plane/public/awwal-cli
node --check scripts/gateway-smoke.mjs
node --check scripts/generate-update-feed.mjs
node --check scripts/verify-update-feed.mjs
git diff --check
docker build -t awwal-gateway-review:20261009 gateway-orchestrator
docker build -t awwal-cloud-review:20261009 cloud-control-plane

# Android directory: owned API 35 emulator, disposable local Gateway
ANDROID_SERIAL=emulator-5554 ./gradlew testDebug lintDebug assembleDebug connectedDebugAndroidTest --no-daemon -Pawwal.gateway.url=http://10.0.2.2:18377
ANDROID_SERIAL=emulator-5554 ./gradlew generateBaselineProfile --no-daemon -Pawwal.gateway.url=http://10.0.2.2:18377
./gradlew assembleRelease :benchmark:assembleBenchmarkRelease --no-daemon -Pawwal.gateway.url=http://10.0.2.2:18377

# Repository root
./scripts/verify-android-release-structure.sh
```

Results: Gateway **83 passed, zero skipped**; Cloud **16 passed, zero skipped**, including PostgreSQL integration. Both JavaScript lint checks pass, both complete dependency audits report zero vulnerabilities, and neither service reports outdated direct dependencies. Both updated Docker images build, report Node 22.23.3, start locally, and pass their readiness/health endpoints. Android unit tests **167 passed** and connected API 35 tests **37 passed**, with zero failures or skips. Android lint passes with zero errors and 64 warnings (mostly dependency catalog/style suggestions; a Credential Manager context recommendation remains). The exact pushed commit and CI run are provided in the final handoff.

Baseline/startup profiles were regenerated successfully against the updated dependencies on the owned API 35 emulator: 34,347 baseline rules and 29,170 startup rules. Profile collection is build evidence, not a physical-device performance measurement. The web-console layout-animation warning was addressed by removing a width transition. On 2026-10-10, the operator confirmed Inter is intentional; `.impeccable/config.json` suppresses only `overused-font=inter` in `gateway-orchestrator/views/webConsoleHtml.js`. The subsequent detector scan reports no findings; other fonts, files, and rules remain enabled. Desktop/mobile browser verification observed a completed local mock-agent response, readable controls, and zero warning/error logs.

Final release and benchmark APK builds pass. Release structure verification confirms the R8 mapping, seeds, usage, and configuration artifacts, both packaged baseline-profile assets, debug-only preview fixtures, and absence of retired mock symbols. Local evidence and browser screenshots are retained in `/tmp/awwal-review-20261009/`; none contains production credentials.

## Environment and acceptance scope

No new production environment variables or credentials. Two optional local smoke selectors were added: `SSE_AGENT_ID` chooses a disposable agent, and `AWWAL_SMOKE_AVD` chooses the emulator when no device is connected. Existing `GATEWAY_URL`, `GATEWAY_API_KEY`, `SSE_PROMPT`, `SSE_TIMEOUT`, `ANDROID_SERIAL`, and database test variables retain their roles.

Public Gateway and Cloud intentionally return **HTTP 410**. That is the accepted retirement state, not a failed deployment to remediate. Production sign-in/pairing, live Hermes/provider streaming, stable update delivery, physical-device benchmarks, and comprehensive manual TalkBack/font-scale acceptance are outside the verified local/CI result. The published APK remains 1.1.6; this run does not publish 1.1.7 or change public infrastructure.

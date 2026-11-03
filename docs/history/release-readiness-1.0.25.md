# Awwal 1.0.25 Release Readiness

## Scope

- Live runtime capability contract for connected agents.
- Gateway-normalized Awwal SSE frames with secret-safe error handling.
- Hermes Runs API/event bridge with chat fallback.
- Native Android runtime approvals and run-stop actions.
- Capability-gated attachment upload contract and connected-mode blocking.
- Chat UI polish for streaming text, code, runtime activity, retry state, and attachment previews.

## Validation

Last local validation before version bump:

```bash
cd gateway-orchestrator && npm test
# 51 pass

cd android-client-shell && ./gradlew testDebug --no-daemon
# BUILD SUCCESSFUL

cd android-client-shell && ./gradlew lintDebug assembleDebug --no-daemon
# BUILD SUCCESSFUL

git diff --check
# clean
```

Final reviewer gate: no blocker.

## Known Limits

- Connected-mode attachments are intentionally gated. Upload metadata/storage exists, but live Hermes file streaming is disabled until Hermes advertises and accepts file input contract.
- Unsupported connected attachments fail visibly instead of fake OCR or mock cards.
- Gateway remains owner of upstream secrets and upstream probing.

## Smoke Checklist

- Install debug/release APK.
- Verify setup QR/link saves gateway URL/key.
- Verify `/api/setup/discover` shows connected Hermes/OpenClaw capability status.
- Send text message to Hermes and confirm streaming response.
- Trigger or replay approval event and confirm native approve/deny dialog.
- Attach image/PDF to connected Hermes without file support and confirm user send is marked failed with clear copy.
- Confirm mock attachment OCR/card appears only in mock fallback mode.

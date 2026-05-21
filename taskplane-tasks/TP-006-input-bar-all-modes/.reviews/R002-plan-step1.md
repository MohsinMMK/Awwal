# Plan Review: TP-006 Step 1 — Input bar components

Verdict: **Approved with minor clarifications**

## Findings

1. **R001 gaps mostly closed**
   Plan now names files, model types, main composable, send contract, attachment strip, voice mock, command chips, preview coverage, and duplicate-bar avoidance. Enough detail for Step 1 implementation.

2. **Integration path acceptable**
   Plan explicitly says keep `ChatInputAnchor` as compatibility delegate or replace `ChatShell` bottom bar so duplicate bars never render. Good. Implementation must update `ChatShell` call site cleanly.

3. **Send behavior defined**
   Trim, blank-without-attachments guard, IME/send icon, clear after accepted send, streaming disabled state all covered. Good.

4. **Remaining ambiguity: attachment state ownership**
   Plan says caller-owned attachments, but also says mock add cycles deterministic attachments and remove action. Implementation should make contract explicit: either `HermesInputBar` owns attachments for prototype, or accepts `attachments`, `onAddAttachment`, `onRemoveAttachment`. Prefer caller-owned to match plan and future ViewModel integration.

5. **Remaining ambiguity: command chip selection lifecycle**
   Plan says chips insert canned prompt and pass selected chip into next send. Implementation should define reset behavior after send or manual text clear. Selected chip should not leak into later unrelated sends.

6. **Accessibility included enough for plan**
   Add/remove/send/voice labels mentioned. Keep labels specific, especially remove: `Remove attachment <name>`.

7. **Verification blocker known**
   Context records missing Gradle wrapper/scaffold. Step 2 should document blocker if assemble cannot run, not mark build green.

## Required before coding

- Resolve attachment ownership API in code comments/signature.
- Reset selected command after accepted send.

## Verdict rationale

Plan now satisfies prompt and R001 required additions. Minor API/lifecycle details can be handled during implementation without another plan revision.

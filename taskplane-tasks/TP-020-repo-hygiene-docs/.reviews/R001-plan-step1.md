# R001 Plan Review — Step 1: Hygiene docs/gitignore

Verdict: APPROVED WITH GUARDRAILS

Plan matches task scope: `.gitignore` plus `taskplane-tasks/CONTEXT.md`, optional `agents.md`. Low risk.

Required guardrails for implementation:
- Add narrow ignore only for runtime state seen in preflight: `taskplane-tasks/**/.reviewer-state.json`.
- Do not ignore task history: `PROMPT.md`, `STATUS.md`, `.DONE`, `.reviews/*.md` already tracked across prior tasks.
- Do not add broad patterns like `taskplane-tasks/**/.*` or `taskplane-tasks/**/.reviews/`; those would hide useful history/reviews.
- Document policy in `taskplane-tasks/CONTEXT.md`: track task prompts/status/reviews/completion markers; ignore local runner/reviewer state/cache files.
- Update `agents.md` only if adding operator-facing policy; not required if CONTEXT covers it.
- No deletes of `.pi`, `.antigravitycli`, or other tool/user dirs.

Current evidence:
- `.gitignore` lacks Taskplane runtime patterns.
- `git status --short` shows only `taskplane-tasks/TP-020-repo-hygiene-docs/.reviewer-state.json` untracked.
- Prior `.reviews/*.md`, `PROMPT.md`, `STATUS.md`, `.DONE` files are tracked, so convention favors preserving them.

Next: implement narrow ignore + CONTEXT policy, then run Step 2 verification (`./test.sh`, `git status --short`).

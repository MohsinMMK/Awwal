# Agent Delegation

Use this guide only when operator requests Grok Composer, cmux/c-max, another terminal tab, or another running AI session.

## Ownership

- One lead agent owns final repository changes, verification, and report.
- Delegated sessions research or review unless operator explicitly grants edit ownership.
- Never let two writers edit same working tree concurrently.
- Keep secrets out of prompts, screen captures, and artifacts.

## Discover Session

```bash
cmux tree --all --id-format both
cmux read-screen --surface <surface-ref> --scrollback --lines 80
```

Common target may be workspace `Grok composer`, surface title `grok`, model `Composer 2.5`. Verify current tree; do not assume stale surface IDs.

## Send Work

```bash
cmux send --surface <surface-ref> "<full task prompt>"
cmux send-key --surface <surface-ref> Enter
```

If `cmux paste-buffer` reports `Surface is not a terminal`, use `cmux send` directly.

Give delegated session:

- exact task and scope
- read-only versus edit permission
- required evidence and tests
- artifact path when result is long
- explicit secret exclusions

For long results:

```text
Write full result to /tmp/<descriptive-name>.md. Do not edit repo. Print DONE and path.
```

## Monitor and Verify

```bash
cmux read-screen --surface <surface-ref> --scrollback --lines 200
```

Before consuming artifact, require all practical completion signals:

```bash
cmux read-screen --surface <surface-ref> --scrollback --lines 120
ls -l /tmp/<descriptive-name>.md
tail -40 /tmp/<descriptive-name>.md
```

Completion means:

- terminal returned to prompt or idle state
- no active waiting/thinking/tool spinner
- screen shows `DONE` or `Turn completed`
- artifact exists and is non-empty
- artifact tail contains expected ending

If any signal is missing, continue monitoring or request `DONE + path` again.

Lead session must independently verify findings before applying changes.

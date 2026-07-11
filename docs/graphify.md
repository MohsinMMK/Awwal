# Graphify (local)

Awwal keeps a local knowledge graph for agents under `graphify-out/` (gitignored).

## Commands (repo root)

```bash
graphify update .              # incremental code refresh (no API cost)
graphify query "how does ChatViewModel stream"
graphify explain "AwwalAppShell"
graphify path "ChatViewModel" "StreamProcessor"
```

## Rules

- Code and `agents.md` beat the graph when they disagree.
- Ignore `taskplane-tasks/` communities and historical Hermes-app naming in the graph.
- Prefer product hubs: ChatViewModel, AwwalAppShell, gateway bridges.
- Full semantic rebuilds need the graphify skill pipeline; hooks only rebuild code on commit/checkout.

See product identity and version rules in [`agents.md`](../agents.md).

# R007 Code Review — Step 1 Integration pass

Verdict: REVISE

## Findings

### 1. Legacy SDUI card list still uses non-unique LazyColumn keys
Severity: Medium

`ChatTimeline` keys `timelineCards` by `schema.hashCode()`. Repeated cards with same schema collide, causing Compose duplicate-key crash. This keeps one duplicate-key path open after integrated timeline fixed SDUI item ids. Any caller using `flightPayload`/`cardPayloads` with repeated payloads can still crash previews/demo shell.

Location:
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatTimeline.kt:107-114`

Fix: include index or caller-provided id in key, e.g. `itemsIndexed(timelineCards, key = { index, schema -> "sdui-card-$index-${schema.hashCode()}" })`.

## Verification

- `./test.sh` run: PASS 2, WARN 1. Android build still warns: missing Gradle wrapper/settings scaffold.

# Contract requests

Shared contracts (`core.model`, `core.contracts`, `AppContainer`, `PFrameNavHost`, the
manifest and the build files) are owned by F00 and frozen. A feature agent that needs a
change does not make it: it adds an entry here and says so in its PR (index rule 3). The
orchestrator resolves open entries as F00's owner between waves.

## Format

Add new entries at the end, one `###` heading each:

```markdown
### <date> · <Fnn> · <short title>

- **What:** the exact change (type, member, signature, manifest entry, dependency).
- **Why:** what the feature cannot do without it.
- **Who is affected:** every feature that uses or implements the changed contract.
- **Requesting feature:** Fnn, branch, PR link if open.
- **Status:** open | accepted (commit) | rejected (reason)
```

## Entries

None yet.

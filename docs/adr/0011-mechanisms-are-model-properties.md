# 0011. Mechanisms are properties of the model

**Status:** accepted · 2026-12-29

## Context

The resilience studio lets a person switch circuit breakers, replicas or failover on and off. The analyser, capacity plan and simulator already read some of these from component and connection properties.

## Alternatives

- **A table of policies.** Easy to query. Two places would say whether a retry exists, and versions and export would need to know both.
- **Policies inside the simulation scenario.** Nothing to migrate. A protection would exist in one scenario and not in the architecture.

## Decision

The property is the only source. A *policy* is a projection: reading looks at the properties, and applying writes them. Comparisons apply policies to a copy in memory.

The new rules of the simulator run only when a scenario asks for them (`explicitPatterns`), so results of old scenarios do not change.

## Consequences

Good:

- Versions, comparison, import, export and rules see mechanisms without extra code
- Trying a mechanism virtually is the same code as applying it

Bad:

- A mechanism has no history of its own; it is in the history of versions
- The simulator keeps two behaviours

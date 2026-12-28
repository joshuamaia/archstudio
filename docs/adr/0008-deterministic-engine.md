# 0008. Deterministic engine

**Status:** accepted · 2026-12-28

## Context

People will make decisions based on findings, scores and simulations.

## Alternatives

- **Language model as the analyser.** Flexible and quick to build. Different answers to the same diagram and no way to test them.
- **External linters.** Mature for code, not for architecture diagrams.

## Decision

Rules, graph algorithms and formulas in Java. The language model only explains results that already exist. Randomness exists only in the traffic of a simulation, with a visible seed.

## Consequences

Good:

- The same input gives the same output
- Every point of the score can be traced to a rule
- Fast: 25 ms for a diagram with 20 components

Bad:

- Only finds problems somebody has described
- Assumptions of the simulator must be documented

# 0013. Simulations are evidence, not proof

**Status:** accepted · 2026-12-29

## Context

Many decisions promise behaviour: "payments work without notifications". The simulator can say whether the model agrees.

## Alternatives

- **Attach simulations by hand.** Simple. Nobody does it after the first month.
- **Run simulations on every save.** Always current. It would invent failures and traffic that nobody chose.

## Decision

A trigger names what must keep working, what fails and the worst accepted level. Every finished simulation with that failure is judged and stored as confirmed, violated or inconclusive. Missing information gives *inconclusive*, never *confirmed*.

## Consequences

Good:

- A promise is checked each time somebody plays with failures
- The evidence keeps the simulation, the version and the levels

Bad:

- Without a simulation there is no evidence, and evidence ages when the diagram changes
- It is evidence about a simplified model. A test with the real system is still needed

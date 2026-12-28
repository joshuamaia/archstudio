# 0002. Hexagonal architecture

**Status:** accepted · 2026-12-28

## Context

Rules and formulas are the value of the product. They must be tested in milliseconds and survive changes of framework.

## Alternatives

- **Layers with JPA entities as the model.** Less code. The rules would depend on the database and on lazy loading.
- **Hexagonal in every module, even without rules.** Uniform, with empty classes in modules that only read data.

## Decision

Domain without frameworks, ports between layers and adapters at the edge. The dashboard is an exception: it only reads, so it goes from the interface to SQL.

## Consequences

Good:

- Domain tests start no container
- Ollama is behind one adapter, and the tests replace it with an HTTP server

Bad:

- Mapping between domain, database and API
- More files for each feature

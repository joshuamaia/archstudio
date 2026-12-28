# 0003. PostgreSQL

**Status:** accepted · 2026-12-28

## Context

The diagram is relational. Properties vary by component type. History needs large documents.

## Alternatives

- **SQLite or H2.** No server to run. Weaker support for JSON, types and concurrent writes.
- **MongoDB.** Natural for documents. References between components would lose their foreign keys, and the licence is not open source.

## Decision

PostgreSQL 18, with tables for structure and `jsonb` for properties, snapshots and results.

## Consequences

Good:

- The database refuses a connection to a component that does not exist
- One technology for structure and documents

Bad:

- One more container, about 135 MB
- Tests need Docker

# 0001. Modular monolith

**Status:** accepted · 2026-12-28

## Context

The application has thirteen business capabilities and one user. It must run on an ordinary computer and be started with one command.

## Alternatives

- **Microservices.** Independent scaling and deployment, which nobody needs here. Several processes, network failures and hundreds of megabytes for each JVM.
- **Monolith without modules.** Fastest start. Rules, simulation and diagram would end up depending on each other.

## Decision

One process, with one package per capability. Modules talk through interfaces in `application/port/in`, and ArchUnit fails the build when they form a cycle.

## Consequences

Good:

- One database transaction covers a whole operation
- About 300 MB of memory when idle
- A module can become a service later, because its boundary already exists

Bad:

- A serious failure stops everything
- Boundaries inside one process need tests to survive

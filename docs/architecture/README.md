# Architecture

ArchStudio is a modular monolith with a single-page application in front of it. One backend process, one database, one web server. Diagrams of what follows are in [docs/diagrams](../diagrams/README.md), and the reasons behind it in the [decision records](../adr/README.md).

## Backend

Java 25 and Spring Boot 4.2. Each business capability is a package of `br.com.archstudio`:

| Module | Responsibility |
|---|---|
| `project` | Projects, tags, favourites, archiving, duplication |
| `designer` | The diagram being edited: components, connections, groups, validation, optimistic locking |
| `catalog` | Component types, their properties, templates and flawed examples |
| `analysis` | Rules, graph metrics, findings, rule configuration |
| `scoring` | Scores per quality dimension and their weights |
| `capacity` | Queueing formulas, traffic propagation, storage and network growth |
| `simulation` | Discrete-event simulation, scenarios, history, comparison |
| `resilience` | Dependency analysis, mechanisms, blast radius, comparison of designs |
| `cost` | Monthly cost, projection, comparison of estimates |
| `versioning` | Immutable snapshots, comparison, restoration |
| `decision` | Architecture decision records and their history |
| `governance` | Review triggers, alerts, evidence, drift, traceability, indicators |
| `advisor` | Optional local language model: context, conversations, drafts |
| `exchange` | Import and export: JSON, Mermaid, PlantUML, Markdown, SVG |
| `dashboard` | Read-only indicators, straight from SQL |
| `demo` | Example projects and demonstrations, created through the use cases above |
| `shared` | Architecture model, graph algorithms, errors, web filters, streaming |

Inside a module:

```
domain/          rules, calculations and records. No Spring, no database, no HTTP.
application/
  port/in        what the module offers
  port/out       what the module needs
  usecase/       transactions and orchestration
infrastructure/  controllers, JPA adapters, HTTP clients, configuration
```

[ArchUnit tests](../../backend/src/test/java/br/com/archstudio/ModularArchitectureTest.java) fail the build when the domain depends on a framework or on an outer layer, when a use case knows an adapter, when anything outside its adapter uses Spring AI, or when modules form a cycle.

### One model for every engine

`ArchitectureModel` is an immutable record with components, connections and groups. The designer produces it, and analysis, scoring, capacity, simulation, costs, versions and export all consume it. An engine never reads the database and never asks another engine to change something.

### Properties are optional and typed

Each component type lists the properties it accepts, with kind, unit and range, in [components.yaml](../../backend/src/main/resources/library/components.yaml). A property that is not filled in is *unknown*, which is different from *no*. The analyser reports unknown values as missing information and the score shows how much of the model could be checked.

### Mechanisms and decisions follow the model

Circuit breakers, replicas or failover are properties, not a second configuration, so versions and export include them. Decisions are evaluated after the commit, in the background, with quick saves grouped: a problem in governance never prevents saving a diagram. See ADR [0011](../adr/0011-mechanisms-are-model-properties.md), [0012](../adr/0012-alerts-never-change-decisions.md) and [0013](../adr/0013-simulations-are-evidence.md).

### Concurrency

- The diagram, projects, decisions, rule configurations and saved scenarios have a revision. A save with an old revision gets HTTP 409 and the page offers to reload.
- Long tasks run on a bounded pool (2 running, 4 waiting). Beyond that the answer is HTTP 429.
- Streams send a comment every 2 seconds. That is how the server finds out that the browser left while a model is still loading, and cancels the work.

## Frontend

Angular 21, standalone components, signals and no zone.js. Every page is loaded on demand.

| Folder | Content |
|---|---|
| `core` | API client, streaming over `fetch`, error handling, dictionaries, theme |
| `shared` | Charts, read-only diagram, dialogs, status and empty states |
| `layout` | Menu and project tabs |
| `features/*` | One folder per page |

The designer keeps its state in `EditorStore`: an immutable model, a history of up to 100 steps and a queue that saves the latest state. Operations such as align, distribute, group and paste are pure functions in `graph-ops.ts`, tested without a browser.

Texts are in two typed dictionaries, `en-US` and `pt-BR`; a key missing in one of them does not compile. Rule texts and template texts come translated from the backend.

## Data

27 tables, created by five Flyway migrations. The fifth adds resilience and governance and keeps existing data; a test upgrades a filled database to prove it. Two choices are worth knowing:

- **The diagram is relational** (`architecture_component`, `architecture_connection`), so that it can be queried and protected by foreign keys. Properties, which vary by type, are `jsonb`.
- **Results point to a snapshot.** An analysis, score or simulation stores the identifier of an immutable copy of the model. Editing the diagram later never changes the meaning of an old result. Identical models share the same snapshot.

History is limited to 50 results of each kind per project (`ARCHSTUDIO_MAX_HISTORY`).

## Observability

- `/actuator/health` includes the database and the AI. An AI that is off or unreachable does not make the application unhealthy.
- `/actuator/metrics` has the JVM, HTTP and `archstudio.*` metrics (duration of analyses, simulations and inferences, tokens, errors).
- Each request has an `X-Correlation-Id`, repeated in the logs and in every error. In Docker, logs are JSON in the ECS format. Diagram content, questions and answers are not logged.

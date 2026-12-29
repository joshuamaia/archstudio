# ArchStudio

**Draw a software architecture, find its problems, break it without risk, and know when an old decision stops being true. On your computer, for free.**

[Português](README.pt-BR.md) · [Documentation](#documentation) · [MIT licence](LICENSE)

![Diagram editor with an e-commerce architecture](docs/screenshots/designer.png)

## The problem

Architecture diagrams are usually drawings. They do not know that a queue has no consumer, that a database is shared by four services, or that one slow provider can stop the checkout. Teams find out in production. The decisions behind the diagram age in silence too: the record still says "one instance" long after somebody added two more.

ArchStudio treats the diagram as a model. The same boxes and arrows feed an analyser, a score, a failure simulator, a capacity plan, a cost estimate and the review of past decisions. Results are calculated by rules and formulas you can read, and the same diagram always gives the same answer.

## What it does

| | |
|---|---|
| **Diagram** | 67 component types, drag and drop, groups, alignment, automatic layout, undo, shortcuts, autosave, dependencies and critical path. A list view does the same with the keyboard |
| **Analysis** | 40 rules about structure, resilience, security, data, messaging, observability and performance, with the evidence and a recommendation |
| **Score** | Eight dimensions, adjustable weights, and how much of the model could be checked |
| **Simulation** | 18 kinds of event, such as failures, spikes, network partitions and lost zones, played on the diagram second by second |
| **Resilience Studio** | Dependencies and single points of failure, 13 ready failures, blast radius, 15 mechanisms to switch on and off, and the same failure on two designs side by side |
| **Capacity** | Queueing formulas, first bottleneck, sustainable limit, network and storage growth |
| **Costs** | Monthly cost and projection from the prices you type |
| **Versions** | Immutable versions, comparison of structure, score, risk and cost, and restoration |
| **Decisions** | Architecture decision records linked to components, technologies and flows, with history and Markdown |
| **Decision Intelligence** | Conditions that ask for a review, alerts with evidence, simulations as evidence, drift, traceability matrix |
| **Advisor** | Optional questions, decision drafts and trigger suggestions from a language model that runs on your computer |
| **Code** | Import and export JSON; export Mermaid, PlantUML, Markdown, SVG and PNG |

There are 12 templates to start from, 3 examples that are wrong on purpose, and 6 demonstrations with decisions and simulations. The interface is in English and Portuguese, with light and dark themes.

## Tour

**A database stops for 20 seconds.** The failure climbs from the database to the checkout and the gateway. The catalogue keeps working, and the model estimates 98.26% of availability for that minute.

![Simulation of a database failure](docs/screenshots/simulation.png)

**How far does a failure go?** One shared database stops and takes the store with it. The studio shows the path, who is affected and what would have contained it.

![A shared database stops and the failure spreads](docs/screenshots/resilience-failure.png)

**Would the mechanisms help?** The same failure, traffic and seed, without and with them: 59% and 91.8% of the requests answered in the simulation.

![Comparison of a design without and with mechanisms](docs/screenshots/resilience-comparison.png)

**Is the decision still true?** The record says one instance. The diagram says three. The alert shows the rule, the value found and the version it was decided for. A person decides what to do.

![Review alert with its evidence](docs/screenshots/governance-alerts.png)

**What is wrong and why.** Each finding says what was found, where, and which rule found it.

![Analysis with findings](docs/screenshots/analysis.png)

**Did the change help?** Two versions side by side.

![Comparison of two versions](docs/screenshots/versions.png)

<details>
<summary><strong>More screens</strong></summary>

| | |
|---|---|
| ![Dependencies](docs/screenshots/resilience-dependencies.png) Dependencies and indicators | ![Blast radius](docs/screenshots/resilience-impact.png) Blast radius and recommendations |
| ![Mechanisms](docs/screenshots/resilience-mechanisms.png) Mechanisms | ![Governance](docs/screenshots/governance.png) Decision Intelligence |
| ![Traceability](docs/screenshots/governance-trace.png) From a decision to the diagram | ![Matrix](docs/screenshots/governance-matrix.png) Traceability matrix |
| ![Drift](docs/screenshots/governance-drift.png) Drift | ![Demonstrations](docs/screenshots/demonstrations.png) Demonstrations |
| ![Overview](docs/screenshots/dashboard.png) Overview | ![Overview in Portuguese, dark theme](docs/screenshots/dashboard-pt-dark.png) Portuguese, dark theme |
| ![Score](docs/screenshots/score.png) Score | ![Capacity](docs/screenshots/capacity.png) Capacity |
| ![Costs](docs/screenshots/costs.png) Costs | ![Decisions](docs/screenshots/decisions.png) Decisions |
| ![Advisor](docs/screenshots/advisor.png) Advisor, answered by qwen3:8b on a laptop | ![Code](docs/screenshots/code.png) Architecture as code |
| ![Templates](docs/screenshots/templates.png) Templates | ![Components](docs/screenshots/catalog.png) Components |
| ![Dark theme](docs/screenshots/designer-dark.png) Dark theme | ![Phone](docs/screenshots/mobile.png) Phone |

</details>

## Run it

You need Docker with Compose. On Windows there is a [free option for any company](docs/development.md#docker-on-windows-for-free).

```bash
docker compose up --build
```

Open **http://localhost:8090**. Three example projects are already there. The first build downloads the dependencies and takes a few minutes.

| To | Do |
|---|---|
| Stop | `docker compose down` |
| Stop and delete the data | `docker compose down -v` |
| Change the port, password or examples | Copy `.env.example` to `.env` and edit it |
| Back up | `docker compose exec -T postgres pg_dump -U archstudio archstudio > backup.sql` |

If the build fails with certificate errors, an antivirus or proxy is inspecting your connections: [how to solve it](docs/development.md#antivirus-or-company-proxy-that-inspects-tls).

> [!IMPORTANT]
> ArchStudio is for one person and has no login. It answers only on your computer. Read [security](docs/security.md) before changing that.

### Requirements

| | Without AI | With `qwen3:8b` |
|---|---|---|
| Memory for ArchStudio | 470 MB idle, 1.2 GB after heavy use | the same |
| Memory for the model | | about 6 GB, in the GPU or in RAM |
| Images on disk | about 1 GB | plus 5.2 GB for the model |

Measured, except the RAM for a model without a GPU, which is an estimate. A computer with 8 GB should be enough without AI, but that was not tested.

### Optional AI

Install [Ollama](https://ollama.com), then:

```bash
ollama pull qwen3:8b
```

Put `ARCHSTUDIO_AI_ENABLED=true` in `.env` and run `docker compose up -d`. For a computer without a GPU, choose `qwen3:4b`. Ollama in Docker, all settings and limits are in [local AI](docs/ai/README.md).

## Try it

1. Open **Legacy Orders**, an architecture with deliberate problems. In **Analysis**, open a finding and follow its recommendation.
2. In **Versions**, compare "As found" with "First improvements". The score goes from 51.2 to 84.
3. Open **Aurora Store**, go to **Simulation**, stop "Orders DB" and press **Run simulation**.
4. In **Capacity**, raise the requests per second until something turns red. The page names what saturates first.
5. In **Templates**, create **Demo 2**. In **Resilience Studio → Failure simulator**, press "Database down", run it, apply the recommendations virtually and compare.
6. Create **Demo 1**, set the instances of "Core application" to 2 and save. **Decision Intelligence → Reviews** asks about the decision to keep a single one.
7. Create **Demo 6**. The decision promises that payments survive without notifications, and the simulation disagrees. Add a fallback, run it again, and the alert clears.
8. In **Code**, copy the Mermaid text into a README like this one.

## How it is built

```mermaid
flowchart LR
  person([Person]) --> nginx["nginx<br/>Angular 21"]
  nginx -->|"REST, server-sent events"| api
  subgraph api ["Spring Boot 4 · Java 25"]
    designer[Diagram] --> model((Model))
    model --> analysis[Analysis] --> score[Score]
    model --> simulation[Simulation] --> resilience[Resilience]
    model --> governance[Governance]
    decisions[Decisions] --> governance
    simulation -->|evidence| governance
    model --> capacity[Capacity]
    model --> cost[Costs]
  end
  api --> db[(PostgreSQL 18)]
  api -.->|optional| ollama[Ollama]
```

A modular monolith: one package per capability, a domain without frameworks, and tests that fail when a module breaks the boundaries. More in [architecture](docs/architecture/README.md) and [diagrams](docs/diagrams/README.md).

| | |
|---|---|
| **Frontend** | Angular 21 with signals and without zone.js, TypeScript, RxJS, PrimeNG, Foblex Flow, ECharts, SCSS |
| **Backend** | Java 25, Spring Boot 4.2, Spring Data JPA, Flyway, MapStruct, Spring AI, springdoc |
| **Data and AI** | PostgreSQL 18, Ollama with Qwen3 |
| **Quality** | JUnit, ArchUnit, Testcontainers, Vitest, Playwright, axe-core, ESLint, Prettier, Trivy |

```
backend/          Java application, one package per module
frontend/         Angular application and browser tests
infrastructure/   nginx and certificates for image builds
scripts/          tests, measurements, screenshots and reference pages
docs/             everything below
```

## Tests

Results of 2026-12-29 on Windows 11 with Docker Desktop:

| | Passed | Failed |
|---|---|---|
| Backend, unit and architecture | 221 | 0 |
| Backend, integration with PostgreSQL | 42 | 0 |
| Backend, with a real `qwen3:8b` | 3 | 0 |
| Frontend, unit | 64 | 0 |
| Browser, main flows | 28 | 0 |
| Accessibility: 26 pages, 2 themes, 2 widths | 26 | 0 |

- **Coverage:** domain rules and use cases, 96.0% of lines. Whole backend, 94.7%. Frontend unit tests, 67.8% of lines in the files they load; the pages are covered by the browser tests, which are not in this number.
- **Accessibility:** axe-core found no violation of the WCAG 2.2 A and AA rules it can check. Automatic tools find only part of the problems, and nobody has tested it with a screen reader yet.
- **Continuous integration:** the workflow is written, but it has not run on GitHub yet. Its commands passed locally, except CodeQL, which only runs there.

How to run them: [development](docs/development.md#tests).

## Performance

Median, through nginx, on a laptop with a Core i9:

| | 20 components | 300 components |
|---|---|---|
| Analysis and score | 28 ms | 223 ms |
| Simulation of 60 seconds | 54 ms | 332 ms |
| Same failure on two designs | 35 ms | 307 ms |
| Evaluation of 20 decisions | 22 ms | 49 ms |
| Backend startup | 8 s | |

Method, memory and AI speed: [measurements](docs/measurements.md).

## Documentation

| | |
|---|---|
| [Architecture](docs/architecture/README.md) · [diagrams](docs/diagrams/README.md) · [decisions](docs/adr/README.md) | How it is built and why |
| [Analysis engine and scores](docs/analysis-rules/README.md) · [the 40 rules](docs/analysis-rules/rules.md) | Algorithms, formulas, criteria |
| [Resilience Studio](docs/resilience/README.md) | Dependency algorithms, indicators, blast radius, mechanisms |
| [Decision Intelligence](docs/governance/README.md) | Triggers and how to configure them, drift, evidence, examples |
| [Simulation](docs/simulation/README.md) · [capacity](docs/capacity.md) · [costs](docs/costs.md) | Formulas and assumptions |
| [Components and templates](docs/catalog.md) · [HTTP API](docs/api.md) | Reference. Swagger UI: http://localhost:8090/swagger-ui/index.html |
| [Local AI](docs/ai/README.md) · [security](docs/security.md) · [measurements](docs/measurements.md) | Operation |
| [Development](docs/development.md) · [licences](docs/licenses.md) | Contribute and distribute |

## Limitations

- One person, without login and without real-time collaboration.
- Up to 300 components and 1000 connections in a diagram.
- Scores and indicators are heuristics. They are not availability, SLA, MTTR or MTBF. Capacity and simulation are estimates from simplified models. Neither replaces a review or a load test.
- Decisions are compared with the diagram, not with the running system, and nobody is notified outside the page.
- Cloud prices are not included. You type them.
- PDF export is not included. Use the print option of the browser with the Markdown or the SVG.
- Editing diagrams on a phone works through the list view. The canvas needs a wider screen to be comfortable.
- The advisor makes mistakes, like any small model.

## Next steps

Import from Docker Compose and Kubernetes files, custom rules written by the person, percentiles in the simulation, a comparison of the diagram with the running system, and a test with screen readers.

## Licence

[MIT](LICENSE). Before distributing images, or updating PrimeNG, read the [licences of the dependencies](docs/licenses.md).

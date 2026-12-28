# ArchStudio

**Draw a software architecture, find its problems, and see what happens when something fails. On your computer, for free.**

[Português](README.pt-BR.md) · [Documentation](#documentation) · [MIT licence](LICENSE)

![Diagram editor with an e-commerce architecture](docs/screenshots/designer.png)

## The problem

Architecture diagrams are usually drawings. They do not know that a queue has no consumer, that a database is shared by four services, or that one slow provider can stop the checkout. Teams find out in production.

ArchStudio treats the diagram as a model. The same boxes and arrows feed an analyser, a score, a simulator, a capacity plan and a cost estimate. Results are calculated by rules and formulas you can read, and the same diagram always gives the same answer.

## What it does

| | |
|---|---|
| **Diagram** | 67 component types, drag and drop, groups, alignment, automatic layout, undo, shortcuts, autosave, dependencies and critical path. A list view does the same with the keyboard |
| **Analysis** | 40 rules about structure, resilience, security, data, messaging, observability and performance, with the evidence and a recommendation |
| **Score** | Eight dimensions, adjustable weights, and how much of the model could be checked |
| **Simulation** | 13 kinds of event, such as failures, spikes and lost instances, played on the diagram second by second |
| **Capacity** | Queueing formulas, first bottleneck, sustainable limit, network and storage growth |
| **Costs** | Monthly cost and projection from the prices you type |
| **Versions** | Immutable versions, comparison of structure, score, risk and cost, and restoration |
| **Decisions** | Architecture decision records linked to components, with history and Markdown |
| **Advisor** | Optional questions to a language model that runs on your computer |
| **Code** | Import and export JSON; export Mermaid, PlantUML, Markdown, SVG and PNG |

There are 12 templates to start from, and 3 examples that are wrong on purpose. The interface is in English and Portuguese, with light and dark themes.

## Tour

**A database stops for 20 seconds.** The failure climbs from the database to the checkout and the gateway. The catalogue keeps working, and the model estimates 98.26% of availability for that minute.

![Simulation of a database failure](docs/screenshots/simulation.png)

**What is wrong and why.** Each finding says what was found, where, and which rule found it.

![Analysis with findings](docs/screenshots/analysis.png)

**Did the change help?** Two versions side by side.

![Comparison of two versions](docs/screenshots/versions.png)

<details>
<summary><strong>More screens</strong></summary>

| | |
|---|---|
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
| Memory for ArchStudio | 435 MB idle, 1.15 GB after heavy use | the same |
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
5. In **Code**, copy the Mermaid text into a README like this one.

## How it is built

```mermaid
flowchart LR
  person([Person]) --> nginx["nginx<br/>Angular 21"]
  nginx -->|"REST, server-sent events"| api
  subgraph api ["Spring Boot 4 · Java 25"]
    designer[Diagram] --> model((Model))
    model --> analysis[Analysis] --> score[Score]
    model --> simulation[Simulation]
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

Results of 2026-12-28 on Windows 11 with Docker Desktop:

| | Passed | Failed |
|---|---|---|
| Backend, unit and architecture | 143 | 0 |
| Backend, integration with PostgreSQL | 26 | 0 |
| Backend, with a real `qwen3:8b` | 2 | 0 |
| Frontend, unit | 48 | 0 |
| Browser, main flows | 21 | 0 |
| Accessibility: 15 pages, 2 themes, 2 widths | 15 | 0 |

- **Coverage:** domain rules and use cases, 95.6% of lines. Whole backend, 93.9%. Frontend unit tests, 79.2% of lines in the files they load; the pages are covered by the browser tests, which are not in this number.
- **Accessibility:** axe-core found no violation of the WCAG 2.2 A and AA rules it can check. Automatic tools find only part of the problems, and nobody has tested it with a screen reader yet.
- **Continuous integration:** the workflow is written, but it has not run on GitHub yet. Its commands passed locally, except CodeQL, which only runs there.

How to run them: [development](docs/development.md#tests).

## Performance

Median, through nginx, on a laptop with a Core i9:

| | 20 components | 300 components |
|---|---|---|
| Analysis and score | 25 ms | 147 ms |
| Simulation of 60 seconds | 38 ms | 208 ms |
| Backend startup | 5 s | |

Method, memory and AI speed: [measurements](docs/measurements.md).

## Documentation

| | |
|---|---|
| [Architecture](docs/architecture/README.md) · [diagrams](docs/diagrams/README.md) · [decisions](docs/adr/README.md) | How it is built and why |
| [Analysis engine and scores](docs/analysis-rules/README.md) · [the 40 rules](docs/analysis-rules/rules.md) | Algorithms, formulas, criteria |
| [Simulation](docs/simulation/README.md) · [capacity](docs/capacity.md) · [costs](docs/costs.md) | Formulas and assumptions |
| [Components and templates](docs/catalog.md) · [HTTP API](docs/api.md) | Reference. Swagger UI: http://localhost:8090/swagger-ui/index.html |
| [Local AI](docs/ai/README.md) · [security](docs/security.md) · [measurements](docs/measurements.md) | Operation |
| [Development](docs/development.md) · [licences](docs/licenses.md) | Contribute and distribute |

## Limitations

- One person, without login and without real-time collaboration.
- Up to 300 components and 1000 connections in a diagram.
- Scores are a heuristic. Capacity and simulation are estimates from simplified models. Neither replaces a review or a load test.
- Cloud prices are not included. You type them.
- PDF export is not included. Use the print option of the browser with the Markdown or the SVG.
- Editing diagrams on a phone works through the list view. The canvas needs a wider screen to be comfortable.
- The advisor makes mistakes, like any small model.

## Next steps

Import from Docker Compose and Kubernetes files, custom rules written by the person, percentiles in the simulation, and a test with screen readers.

## Licence

[MIT](LICENSE). Before distributing images, or updating PrimeNG, read the [licences of the dependencies](docs/licenses.md).

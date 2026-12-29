# Diagrams

## Containers

```mermaid
flowchart LR
  person([Person]) -->|"http://localhost:8090"| nginx
  subgraph docker [Docker Compose]
    nginx["frontend<br/>nginx + Angular"] -->|"/api, SSE"| api["backend<br/>Spring Boot"]
    api -->|JDBC| db[("postgres")]
  end
  api -.->|"optional, HTTP"| ollama["Ollama<br/>qwen3"]
```

Only nginx is published, and only on 127.0.0.1. PostgreSQL is on a network without a route to the outside.

## Modules

```mermaid
flowchart TD
  advisor --> project & analysis & scoring & capacity & simulation & decision & resilience & governance
  governance --> project & designer & analysis & simulation & decision & versioning & resilience
  resilience --> designer & simulation
  exchange --> designer & project & analysis & scoring & decision
  versioning --> designer & project & analysis & scoring & capacity & cost
  designer --> project & catalog
  decision --> project & analysis
  scoring --> analysis
  project & catalog & analysis & capacity & simulation & cost --> shared["shared<br/>model + graph"]
```

Arrows show who imports whom. Everybody also uses `shared`, `dashboard` only reads SQL, and `demo` calls the others to create examples. Calls between modules go through the `application/port/in` package of the other module.

## Inside a module

```mermaid
flowchart LR
  http[Controller] --> in{{"port/in"}} --> usecase[Use case] --> domain[Domain]
  usecase --> out{{"port/out"}}
  jpa[JPA adapter] -.implements.-> out
  jpa --> db[(PostgreSQL)]
```

## From a diagram to a score

```mermaid
sequenceDiagram
  participant P as Page
  participant A as Analysis
  participant R as 40 rules
  participant S as Scoring
  participant D as Database
  P->>A: POST /projects/{id}/analysis
  A->>D: read the model, store a snapshot
  A->>A: build graph, compute metrics
  A->>R: evaluate enabled rules
  R-->>A: findings, checked and unknown elements
  A->>S: report
  S-->>A: score per dimension + coverage
  A->>D: execution, findings, score
  A-->>P: report
```

## Simulation

```mermaid
sequenceDiagram
  participant P as Page
  participant B as Backend
  participant E as Engine
  P->>B: POST /simulations (scenario)
  B-->>P: event: started
  loop every simulated second
    E->>B: state of each component
    B-->>P: event: frame
  end
  alt the person cancels
    P--xB: closes the connection
    B->>E: stop
  else the end is reached
    B-->>P: event: completed (summary)
  end
```

## From a change to a review

```mermaid
sequenceDiagram
  participant P as Person
  participant D as Diagram
  participant G as Governance
  participant A as Decision
  P->>D: save or publish
  D-->>P: saved
  D-)G: after the commit, saves grouped
  G->>G: compare with the reference version,<br/>evaluate triggers
  alt a condition happened
    G->>A: alert with evidence, review state
  else it stopped being true
    G->>A: clear the alert
  end
  P->>A: review: confirm, update, replace, accept the risk
  A-->>G: new reference version
```

## A simulation as evidence

```mermaid
flowchart LR
  failure[Injected failure] --> engine[Simulation]
  engine --> blast["Blast radius<br/>level of each component"]
  blast --> judge{"Did the promise<br/>of the decision hold?"}
  judge -->|yes| ok["Evidence: confirmed<br/>alert cleared"]
  judge -->|no| bad["Evidence: violated<br/>alert opened"]
  judge -->|information missing| unknown["Evidence: inconclusive"]
```

## Advisor

```mermaid
flowchart LR
  q[Question] --> ctx
  subgraph facts [Deterministic facts]
    model[Diagram] & findings[Findings] & score[Score] & cap[Capacity] & sim[Simulations] & adr[Decisions]
  end
  facts --> ctx["Context builder<br/>bounded, sanitised"]
  ctx --> llm["Local model<br/>no tools"]
  llm --> ref["Reference check<br/>does this component exist?"]
  ref --> answer[Answer for a person to judge]
```

## Main tables

```mermaid
erDiagram
  architecture_project ||--|| architecture_workspace : edits
  architecture_workspace ||--o{ architecture_component : has
  architecture_component ||--o{ architecture_connection : connects
  architecture_project ||--o{ architecture_snapshot : keeps
  architecture_snapshot ||--o{ architecture_version : "published as"
  architecture_snapshot ||--o{ analysis_execution : analysed
  analysis_execution ||--o{ analysis_finding : reports
  analysis_execution ||--|| architecture_score : produces
  architecture_snapshot ||--o{ simulation_execution : simulated
  simulation_execution ||--o{ simulation_event : records
  architecture_project ||--o{ simulation_scenario : saves
  architecture_project ||--o{ capacity_plan : saves
  architecture_project ||--o{ cost_estimate : saves
  architecture_project ||--o{ architecture_decision_record : decides
  architecture_decision_record ||--o{ architecture_decision_revision : "history"
  architecture_decision_record ||--o{ decision_review_alert : "asks for review"
  architecture_decision_record ||--o{ decision_evidence : "supported by"
  simulation_execution ||--o{ decision_evidence : produces
  architecture_project ||--o{ governance_event : audits
  architecture_project ||--o{ governance_assessment : "scored over time"
  architecture_project ||--o{ impact_comparison : compares
  architecture_project ||--o{ advisor_conversation : asks
  advisor_conversation ||--o{ advisor_message : contains
```

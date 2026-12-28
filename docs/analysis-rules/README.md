# Analysis engine and scores

The analyser is deterministic: the same diagram and the same configuration always give the same report. It does not use the language model, random numbers or the network.

## How a report is built

1. The model becomes a directed graph. A second graph keeps only synchronous connections between runtime components, because those are the paths a request can wait on.
2. The [graph metrics](#graph-algorithms) are computed once.
3. Each enabled rule runs. It says how many elements it *checked*, how many had *unknown* information, and which ones have a problem.
4. Findings are sorted by severity, rule and component, and stored with the snapshot of the model.

A rule that finds nothing to check is *not applicable*, which is not the same as *passed*.

| Status of a finding | Meaning | Certainty in the score |
|---|---|---|
| Confirmed | The model shows the problem | 1.0 |
| Potential risk | Depends on something the model does not say | 0.6 |
| Recommendation | Would improve the design | 0.3 |
| Insufficient information | A property is missing | 0 (reduces coverage instead) |

The 40 rules are in [rules.md](rules.md).

## Graph algorithms

V is the number of components and E the number of connections. All traversals are iterative, so deep diagrams do not overflow the stack.

| Question | Algorithm | Cost |
|---|---|---|
| Is there a dependency cycle? | Strongly connected components (Tarjan) | O(V + E) |
| Which component splits the system if it fails? | Articulation points (Tarjan low-link) | O(V + E) |
| In what order does traffic flow? | Topological order (Kahn), after removing back edges | O(V + E) |
| What is the slowest path? | Longest path in topological order, weighted by latency | O(V + E) |
| What depends on this? | Breadth-first search, forwards and backwards | O(V + E) |
| Are there separate parts? | Weakly connected components | O(V + E) |

The longest path is only well defined without cycles. When there is one, the connections that close it are ignored and the report says so. When a component on the path has no latency, the total is marked as incomplete.

## Scores

A score answers "how much of what the rules can see is in order". It is a heuristic for comparing versions of your own design. It is not a certification and does not compare companies or systems.

For each of the eight dimensions, each violated rule has a penalty:

```
penalty = severity × certainty × (0.6 + 0.4 × prevalence)

severity    info 0 · low 4 · medium 10 · high 20 · critical 35
prevalence  elements with the problem ÷ elements checked
```

Penalties compound, so more problems always cost points and the result never becomes negative:

```
dimension score = 100 × Π (1 − penalty ÷ 100)
overall score   = Σ (dimension score × weight) ÷ Σ weight
coverage        = checks with enough information ÷ all checks
```

Default weights are 1.5 for resilience and security, 1.25 for availability and 1 for the others. They can be changed in **Settings**, from 0 to 10.

**Example.** One rule of high severity, confirmed in 1 of 4 services: `20 × 1 × (0.6 + 0.4 × 0.25) = 14`. A second rule of medium severity as a potential risk in every service: `10 × 0.6 × 1 = 6`. The dimension scores `100 × 0.86 × 0.94 = 80.8`.

A dimension that no rule could decide has no score and does not enter the average. Always read the score together with its coverage: 95 with 40% coverage says very little.

## Limitations

- The rules see the diagram, not the running system. A property typed wrongly gives a wrong answer.
- Severities, certainties and weights are choices of this project, not an industry standard.
- Rules look for known problems. A diagram with no findings can still be the wrong design for the problem.

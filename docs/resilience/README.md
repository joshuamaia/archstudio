# Resilience studio

The studio answers four questions about a diagram: what depends on what, what stops when something fails, which mechanism would contain it, and how much a change helps. Everything is calculated by code. No traffic is sent and nothing real is broken.

| View | What it shows |
|---|---|
| Dependencies | Indicators, dependency graph, cycles, longest chains, concerns per component |
| Failure simulator | 13 ready failures, propagation second by second, blast radius, recommendations |
| Mechanisms | The protections of each component and connection, which can be switched on or off |
| Comparison | The same failure on two architectures, side by side |

![Failure of a shared database](../screenshots/resilience-failure.png)

## Dependency analysis

Observability, DNS, certificates, secrets, service mesh and the Kubernetes cluster are left out: they are drawn, but requests do not pass through them.

| Result | Algorithm |
|---|---|
| All dependencies and dependents | Breadth-first search over the connections |
| Stops together with it | The same search, only over *hard* connections: synchronous, without fallback, and not a cache with a database behind it |
| Cycles | Strongly connected components |
| Longest chains | Dynamic programming over a topological order, synchronous calls only |

| Concern | Criterion |
|---|---|
| Single point of failure | One instance, not managed or external, and somebody stops together with it |
| No redundancy | One instance, not managed or external |
| Excessive coupling | 7 or more connections |
| Concentration | At least half of the diagram depends on it, in diagrams with 5 or more components |
| In a cycle | Member of a dependency cycle |
| Missing recovery | No health check, no recovery strategy or, for data stores, no backup |

A component is **critical** when its criticality is high or critical, or when at least half of the diagram stops with it.

## Indicators

They go from 0 to 100 and are **heuristics about the diagram. They are not availability, SLA, MTTR or MTBF**, and they only make sense for comparing designs.

| Indicator | Formula | Better |
|---|---|---|
| Fault tolerance | Average protection of the calls. Synchronous: timeout 30, fallback 30, circuit breaker 20, retry 10, bulkhead 10. Asynchronous: 60, plus 20 for retry and 20 for a dead letter queue where there is a consumer | Higher |
| Redundancy | Share of own components with more than one instance, or managed | Higher |
| Recovery readiness | Average of the own components. Health check 35 and recovery strategy 65; in data stores, health check 35, strategy 30 and backup 35 | Higher |
| Dependency risk | 0.4 × single points of failure + 0.25 × components in cycles + 0.2 × chain length + 0.15 × excessively coupled components | Lower |
| Cascading failure risk | Average share of the diagram that stops with each component; × 0.3 when it is redundant | Lower |
| Blast radius | The largest share of the diagram that stops with one component | Lower |
| **Resilience** | 0.25 × fault tolerance + 0.2 × redundancy + 0.15 × recovery + 0.15 × (100 − dependency risk) + 0.15 × (100 − cascading) + 0.1 × (100 − blast radius) | Higher |

Chain length is 0 up to 2 hops and 100 from 7 hops on, in a straight line between them. Below the indicators, the page says which share of the properties used was filled in. With 20%, read them as "little is known", not as "it is bad".

The weights are constants in `ResilienceScorer`. They express an opinion: first contain the failure, then have a spare, then recover.

## Impact levels

| Level | When |
|---|---|
| Operational | None of the conditions below |
| Undetermined | Information is missing, for example the capacity of a component that receives a traffic spike |
| Degraded | Slower, partial answers or fallback in use |
| High risk | Errors ≥ 25%, utilisation ≥ 95%, overloaded, or running without a spare instance |
| Unavailable | Stopped, or almost every request fails |

## Blast radius

It is read from the result of a simulation:

- **Cause:** the components and connections of the injected failure. A zone or region is resolved to the components placed there.
- **Directly affected:** callers of the cause, and consumers when the cause publishes messages.
- **Indirectly affected:** all others whose worst level was not operational.
- **Paths:** shortest route from the cause to each affected component.
- **Business flows:** from the "business flow" property. When nobody filled it in, each entry point stands for a flow.
- **Protections:** the mechanisms near the failure, and which ones acted, according to the recorded events.
- **Residual risks:** critical components down, compromised flows, no spare instance, lost messages, duplicated operations, errors until the end, missing information.
- **Recommendations:** at most 12, produced by rules. They can be applied virtually, simulated again, and only then taken to the diagram.

The report can be downloaded in Markdown and JSON.

## Mechanisms

Mechanisms are properties of the model ([ADR 0011](../adr/0011-mechanisms-are-model-properties.md)), so versions, export and analysis see them too. Having a mechanism guarantees nothing. It only helps under its conditions:

| Mechanism | On | Default | Helps when | Costs or does not help |
|---|---|---|---|---|
| Timeout | Connection | 1000 ms | The target is slow. Without it a call waits 30 s | The request still fails |
| Retry | Connection | 2 attempts, 200 ms, jitter | Errors are transient | Multiplies the load of a saturated target; may duplicate operations that are not idempotent |
| Circuit breaker | Connection | | The target keeps failing: calls stop for 10 s | The requests are still refused without a fallback |
| Bulkhead | Connection | 25% of the threads | A slow target would take all threads of the caller | Limits the traffic of that call |
| Fallback | Connection | | There is an acceptable partial answer | The caller stays degraded |
| Dead letter queue | Connection | | A consumer cannot process some messages | Somebody has to handle them |
| Rate limiting | Component | 100 req/s | More arrives than can be handled | The excess is refused |
| Load balancing | Component | | There is more than one instance | Without it, only the capacity of one counts |
| Replication | Component | 2 | An instance stops | Does not help when all share the zone that failed |
| Failover | Component | Failover | The main one stops: 5 s, or 3 s with several zones | 20 s without a health check |
| Cache | Component | 50% hits | A dependency is slow or down, for reads found in the cache | The rest still fails |
| Idempotency | Component | | A call is repeated | Does not reduce errors |
| Health check | Component | | An instance stops: detected in 3 s | Without it, recovery takes 10 s more |
| Autoscaling | Component | 4 at most | Use above 70% for 3 s | Takes 15 s, too late for short spikes |
| Backpressure | Component | | Too much work arrives | Work is deferred, not done faster |

Formulas are in [simulation](../simulation/README.md).

## Comparison

Both sides receive the same failure, traffic and seed. A side is the current diagram or a version, optionally with every mechanism off or with virtual mechanisms. The result has the measures of each side, the difference, and whether the difference is an improvement. Comparisons are saved with the project.

The seed makes both runs comparable. It does not make the numbers exact: read "A loses 40% and B loses 8%", not "B will have 92% of availability".

## Limitations

- The quality of the answer depends on the properties filled in.
- A mechanism is assumed to be implemented correctly.
- Zones and regions are names typed in the components. A component with several zones keeps its share of instances.
- Data consistency, split brain and elections after a partition are not simulated.
- Business flows are sets of components, not ordered steps.
- Everything in the [simulation limitations](../simulation/README.md#limitations) applies.

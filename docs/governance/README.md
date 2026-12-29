# Decision intelligence

A decision record is usually right on the day it is written. This module links decisions to the diagram, watches the conditions that would invalidate them, and asks a person to look again when one happens.

**It never changes a decision.** An alert says "this deserves another look" and shows the evidence. People decide ([ADR 0012](../adr/0012-alerts-never-change-decisions.md)).

![Governance panel](../screenshots/governance.png)

## Decisions

| Status | Can go to |
|---|---|
| Draft | Proposed |
| Proposed | Draft, accepted, rejected |
| Accepted | Deprecated, superseded |
| Rejected | Draft, proposed |
| Deprecated | Superseded |
| Superseded | |

Accepting requires the text of the decision. Accepted, deprecated and superseded decisions cannot be deleted, because they are history. **Replace** points an accepted decision to another accepted one that takes its place, and links both. Every change is stored as a revision, with its reason.

Besides components, a decision can be linked to a connection, a version, a bounded context, an environment, a technology, a pattern or a business flow. Links by name follow the diagram: a decision about "PostgreSQL" covers the PostgreSQL that somebody adds next month.

The **review state** is separate from the status:

| State | Meaning |
|---|---|
| Up to date | No open alert |
| Review required | A condition happened and has to be evaluated |
| Potential conflict | A strict condition was broken |
| Under review | Somebody started the review |

## Triggers

A trigger is a condition to review the decision. Add it in **Decisions**, in the form of the decision. Only accepted decisions are watched.

| Kind | Triggers | Compared with |
|---|---|---|
| Change | Technology, database, protocol, provider, scaling strategy or communication style changed; component removed; dependency or service added; requirements changed; new single point of failure | The reference version of the decision |
| Metric | Number of instances, number of connections, a property, an indicator | A value: `>`, `≥`, `<`, `≤`, `=`, `≠` |
| Date | Assumption expired, review date | Today |
| Behaviour | When X fails, Y must stay at least at a level | The result of each simulation |

| Field | Meaning |
|---|---|
| Where | A component or connection. Empty means everything the decision is linked to |
| Severity | Info to critical |
| Strict | On: breaking it contradicts the decision (*potential conflict*). Off: it only needs evaluation |
| Note | Why this matters. It appears with the alert |

The *reference version* is the one chosen in the decision or, when none was chosen, the version that was current when the decision was written. Completing a review moves it to the latest version. Without a published version, changes cannot be compared, but metrics, dates and simulations work.

Two checks need no trigger: a linked component that no longer exists, and a linked technology that nobody uses any more.

A value that was not filled in raises nothing. Absence of information is not evidence.

### Example: one instance on purpose

> **ADR-0001 Single instance with sessions in memory.** One instance keeps the sessions in memory. *Assumption:* one instance handles the traffic.

| Trigger | Where | Condition | Strict | Severity |
|---|---|---|---|---|
| Number of instances | ERP | greater than 1 | yes | Critical |
| Scaling strategy changed | ERP | | no | Medium |

Somebody sets 3 instances and saves. The alert shows the rule (`greater than 1`), what was found (`3`), where (`ERP`) and the reference (`v1`).

### Example: a promise about behaviour

> **ADR-0001 Payments work without notifications.** When Notifications is down, Payment stays at least partially operational.

| Trigger | Must keep working | When this fails | Accepted level | Strict |
|---|---|---|---|---|
| Simulation | Payment | Notifications | Degraded | yes |

Each simulation in which Notifications fails is stored as **evidence**: confirmed, violated or inconclusive. A violation opens an alert. A later simulation that confirms the promise clears it.

Both examples are ready in **Templates → Demonstrations** (5 and 6).

## When it is evaluated

- After a save or publication, in the background, once the data is committed. Saves within 400 ms are evaluated together.
- Every 6 hours, for dates.
- At the end of each simulation, for behaviour.
- With the **Evaluate now** button.

The same condition never opens a second alert while the first is open. When the condition stops being true, the alert is *cleared* and stays in the history.

## Answering an alert

Acknowledge it, or close it with an outcome and a justification: decision confirmed, updated or replaced, architecture fixed, risk accepted, or false positive. **Complete review** closes all open alerts of the decision.

## Contradictions

Two accepted decisions contradict each other when their **strict metric** triggers leave no value that satisfies both for the same component, for example "at most 1 instance" and "at least 2 instances". Contradictions written only in text are not detected.

## Scores

Heuristics from 0 to 100, with weights in `GovernanceScorer`.

**Drift** (lower is better) = 0.5 × structure + 0.5 × doubt

- Structure: (added + removed + 0.5 × modified) ÷ all elements, since the oldest reference version in use.
- Doubt: average of the accepted decisions, where an open strict alert counts 1 and another open alert 0.5.

**Governance** (higher is better) = 0.35 × critical components with an accepted decision + 0.2 × decisions without a pending review + 0.2 × completeness + 0.1 × decisions with triggers + 0.15 × (100 − drift)

- Completeness is the share of eight parts filled in: context, decision, justification, alternatives, consequences on both sides, assumptions, owners, links.
- A project without accepted decisions and without critical components has no score.

A high score means decisions are written, linked and watched. It does not mean that they are good.

## Views

| View | Use |
|---|---|
| Overview | Scores, open alerts, critical components without a decision, evolution |
| Reviews | Alerts with evidence, and the review |
| Traceability | From a component to its decisions and back, on the diagram |
| Matrix | Decisions × components, requirements, risks, triggers and gaps, with filters and CSV |
| Drift | What changed since a version, seen from the decisions |
| History | Who changed what and what was found |

The panel of a component in the diagram editor also lists its decisions.

## Local AI

With the [local AI](../ai/README.md) on, the form of a decision can suggest triggers. They go through the same validation as typed ones, invalid ones are discarded, and nothing is stored until a person saves.

## Limitations

- Triggers see the diagram, not the running system. A change made only in production is not noticed.
- There are no users, so owners are free text and nobody is notified outside the page.
- Text is not interpreted: without triggers and links, only the author knows what would invalidate a decision.
- Links by name need the same spelling, ignoring case.

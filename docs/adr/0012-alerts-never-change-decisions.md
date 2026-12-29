# 0012. Alerts never change decisions

**Status:** accepted · 2026-12-29

## Context

When the diagram contradicts a decision, one of them is outdated. Code cannot know which.

## Alternatives

- **Change the status automatically.** Always consistent. A wrong rule would rewrite the history of the team.
- **Block the change in the diagram.** Strong control. It would punish exploring, which is what a diagram editor is for.
- **Evaluate during the save.** Immediate. Each autosave would wait for it, and a failure in governance would lose a drawing.

## Decision

Evaluation runs after the commit, in the background, and groups quick saves. It opens and clears alerts with evidence and updates a separate review state. Only people change the status. Triggers and links are `jsonb` in the decision; alerts, evidence and events have tables, because they are searched and have their own life.

## Consequences

Good:

- Saving never fails or waits because of governance
- Each alert explains itself, and closing it requires an outcome

Bad:

- An alert appears a moment after the save
- If the process stops in between, the evaluation waits for the next change, the button or the periodic check

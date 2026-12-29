package br.com.archstudio.governance.domain.model;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Numbers of the governance panel.
 *
 * @param pendingReview         accepted decisions waiting for a review
 * @param potentialConflicts    accepted decisions contradicted by a strict rule
 * @param documentationCoverage percentage of the components linked to an accepted decision
 * @param criticalCoverage      same, only for the critical components; null when there is none
 * @param driftScore            0 to 100, higher means further from the reference version
 * @param governanceScore       0 to 100, higher is better; null when there is nothing to govern
 */
public record GovernanceMetrics(int decisions, Map<DecisionStatus, Long> byStatus, int pendingReview, int potentialConflicts,
                                double documentationCoverage, Double criticalCoverage, List<UUID> criticalWithoutDecision,
                                Map<Severity, Long> alertsBySeverity, double driftScore, Double governanceScore,
                                ResilienceIndicators resilience) {
}

package br.com.archstudio.governance.domain.model;

import java.time.Instant;
import java.util.UUID;

/** What a simulation showed about a decision, whether it confirmed or contradicted it. */
public record DecisionEvidence(UUID id, UUID projectId, UUID decisionId, UUID triggerId, UUID simulationId, Outcome outcome,
                               Evidence evidence, Instant createdAt) {

    public enum Outcome { CONFIRMED, VIOLATED, INCONCLUSIVE }
}

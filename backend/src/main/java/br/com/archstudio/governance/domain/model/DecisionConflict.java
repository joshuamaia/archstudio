package br.com.archstudio.governance.domain.model;

import br.com.archstudio.decision.domain.model.ReviewTrigger;

import java.util.UUID;

/** Two accepted decisions whose strict rules cannot be true at the same time for the same component. */
public record DecisionConflict(UUID firstId, UUID secondId, UUID componentId, ReviewTrigger.Type type, String subject,
                               String firstRule, String secondRule) {
}

package br.com.archstudio.governance.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Point of the historical evolution: at most one per day and published version. */
public record GovernanceAssessment(UUID id, UUID projectId, int versionNumber, ReviewAlert.Source source,
                                   GovernanceMetrics metrics, Instant createdAt) {
}

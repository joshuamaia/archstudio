package br.com.archstudio.governance.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Audit trail of the reviews. Rows are only ever added. */
public record GovernanceEvent(UUID id, UUID projectId, UUID decisionId, UUID alertId, Type type, String note, Instant createdAt) {

    public enum Type {
        ALERT_RAISED, ALERT_ACKNOWLEDGED, ALERT_CLOSED, ALERT_CLEARED, REVIEW_STARTED, REVIEW_COMPLETED,
        SIMULATION_CONFIRMED, SIMULATION_VIOLATED
    }

    public static GovernanceEvent of(UUID projectId, UUID decisionId, UUID alertId, Type type, String note, Instant now) {
        return new GovernanceEvent(UUID.randomUUID(), projectId, decisionId, alertId, type, note == null ? "" : note, now);
    }
}

package br.com.archstudio.governance.domain.model;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.Instant;
import java.util.UUID;

/**
 * Somebody should look at a decision again. The decision itself is never changed by an alert.
 *
 * @param triggerId   null for the checks that apply to every decision, such as a linked component that no longer exists
 * @param fingerprint identifies the condition, so that it never has two open alerts
 */
public record ReviewAlert(UUID id, UUID projectId, UUID decisionId, UUID triggerId, ReviewTrigger.Type triggerType,
                          Source source, Severity severity, Classification classification, Status status,
                          String fingerprint, Evidence evidence, Instant firstSeenAt, Instant lastSeenAt, Instant closedAt,
                          Resolution resolution, String note, long revision) {

    /** What made the evaluation run. */
    public enum Source { SAVE, PUBLISH, MANUAL, SCHEDULE, SIMULATION }

    public enum Classification {
        /** The architecture contradicts a rule that the authors marked as strict. */
        INCOMPATIBLE,
        /** Something relevant changed; only a person can say whether the decision still holds. */
        NEEDS_EVALUATION
    }

    public enum Status {
        OPEN, ACKNOWLEDGED,
        /** Closed by a person after acting on it. */
        RESOLVED,
        /** Closed by a person as irrelevant. */
        DISMISSED,
        /** The condition stopped being true. */
        CLEARED;

        public boolean isOpen() {
            return this == OPEN || this == ACKNOWLEDGED;
        }
    }

    public enum Resolution { DECISION_CONFIRMED, DECISION_UPDATED, DECISION_REPLACED, ARCHITECTURE_FIXED, RISK_ACCEPTED, FALSE_POSITIVE }

    public static ReviewAlert raise(UUID projectId, UUID decisionId, Hit hit, Source source, Instant now) {
        return new ReviewAlert(UUID.randomUUID(), projectId, decisionId, hit.triggerId(), hit.type(), source, hit.severity(),
                hit.classification(), Status.OPEN, hit.fingerprint(), hit.evidence(), now, now, null, null, "", 0);
    }

    public ReviewAlert seenAgain(Hit hit, Instant now) {
        return new ReviewAlert(id, projectId, decisionId, triggerId, triggerType, source, hit.severity(), hit.classification(),
                status, fingerprint, hit.evidence(), firstSeenAt, now, null, null, note, revision);
    }

    public ReviewAlert acknowledged(Instant now) {
        requireOpen();
        return new ReviewAlert(id, projectId, decisionId, triggerId, triggerType, source, severity, classification,
                Status.ACKNOWLEDGED, fingerprint, evidence, firstSeenAt, now, null, null, note, revision);
    }

    public ReviewAlert closed(Resolution how, String why, Instant now) {
        requireOpen();
        if (how == Resolution.RISK_ACCEPTED && why.isBlank()) {
            throw DomainException.invalid("justification-required", "Explain why the risk is acceptable");
        }
        return end(how == Resolution.FALSE_POSITIVE ? Status.DISMISSED : Status.RESOLVED, how, why, now);
    }

    public ReviewAlert cleared(Instant now) {
        return end(Status.CLEARED, null, note, now);
    }

    private ReviewAlert end(Status newStatus, Resolution how, String why, Instant now) {
        return new ReviewAlert(id, projectId, decisionId, triggerId, triggerType, source, severity, classification,
                newStatus, fingerprint, evidence, firstSeenAt, now, now, how, why, revision);
    }

    private void requireOpen() {
        if (!status.isOpen()) {
            throw DomainException.conflict("alert-closed", "The alert is already closed");
        }
    }

    /** A person already answered this exact observation, so it is not raised again. */
    public boolean answers(Hit hit) {
        return (status == Status.RESOLVED || status == Status.DISMISSED) && fingerprint.equals(hit.fingerprint())
                && evidence.sameObservation(hit.evidence());
    }
}

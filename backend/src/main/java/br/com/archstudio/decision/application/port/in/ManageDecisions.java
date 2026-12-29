package br.com.archstudio.decision.application.port.in;

import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ManageDecisions {

    DecisionRecord create(UUID projectId, SaveDecision command, boolean aiSuggested);

    DecisionRecord update(UUID projectId, UUID id, SaveDecision command);

    /** Replaces an accepted or deprecated decision by another one. Both keep their history and point at each other. */
    DecisionRecord supersede(UUID projectId, UUID id, UUID replacementId, String reason);

    /**
     * Records that somebody confirmed the decision against a version of the architecture.
     *
     * @param versionId new reference version; null keeps the current one
     */
    DecisionRecord confirmReview(UUID projectId, UUID id, UUID versionId, String reason);

    /** Not an edit: it creates no revision and does not conflict with somebody who is editing the decision. */
    void changeReviewState(UUID projectId, UUID id, ReviewState state);

    DecisionRecord get(UUID projectId, UUID id);

    List<DecisionRecord> search(UUID projectId, String text, DecisionStatus status);

    List<Revision> history(UUID projectId, UUID id);

    void delete(UUID projectId, UUID id);

    String markdown(UUID projectId, UUID id);

    /** @param reason why the decision changed; kept in the history */
    record SaveDecision(Edition edition, String reason, long revision) {
    }

    record Revision(int revision, String title, DecisionStatus status, Content content, Instant createdAt,
                    DecisionGovernance governance, String changeReason) {
    }

    /** Published after a decision is created, edited, reviewed or replaced (Observer). */
    record DecisionChanged(UUID projectId, UUID decisionId) {
    }
}

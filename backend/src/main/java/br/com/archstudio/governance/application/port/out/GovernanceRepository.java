package br.com.archstudio.governance.application.port.out;

import br.com.archstudio.governance.domain.model.DecisionEvidence;
import br.com.archstudio.governance.domain.model.GovernanceAssessment;
import br.com.archstudio.governance.domain.model.GovernanceEvent;
import br.com.archstudio.governance.domain.model.ReviewAlert;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GovernanceRepository {

    /** Serialises the evaluations of a project until the end of the transaction. */
    void lock(UUID projectId);

    /** Most serious and most recent first. */
    List<ReviewAlert> alerts(UUID projectId);

    Optional<ReviewAlert> alert(UUID projectId, UUID id);

    ReviewAlert save(ReviewAlert alert);

    void add(DecisionEvidence evidence);

    List<DecisionEvidence> evidence(UUID projectId, UUID decisionId);

    void add(GovernanceEvent event);

    List<GovernanceEvent> events(UUID projectId, UUID decisionId, int limit);

    /** Replaces the assessment of the same day and version, or adds a new one. */
    void record(GovernanceAssessment assessment);

    /** Oldest first. */
    List<GovernanceAssessment> assessments(UUID projectId, int limit);

    /** Projects that have at least one accepted decision with a date to check. */
    List<UUID> projectsWithDates(LocalDate today);
}

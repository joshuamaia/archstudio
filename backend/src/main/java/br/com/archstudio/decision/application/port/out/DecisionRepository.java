package br.com.archstudio.decision.application.port.out;

import br.com.archstudio.decision.application.port.in.ManageDecisions.Revision;
import br.com.archstudio.decision.domain.model.DecisionRecord;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DecisionRepository {

    int nextNumber(UUID projectId);

    /** Stores the decision and appends a revision with the same content. */
    DecisionRecord insert(DecisionRecord decision);

    DecisionRecord update(DecisionRecord decision);

    Optional<DecisionRecord> find(UUID projectId, UUID id);

    List<DecisionRecord> findByProject(UUID projectId);

    List<Revision> revisions(UUID id);

    void delete(UUID id);
}

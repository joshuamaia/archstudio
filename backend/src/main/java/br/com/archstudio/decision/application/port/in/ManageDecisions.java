package br.com.archstudio.decision.application.port.in;

import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ManageDecisions {

    DecisionRecord create(UUID projectId, SaveDecision command, boolean aiSuggested);

    DecisionRecord update(UUID projectId, UUID id, SaveDecision command);

    DecisionRecord get(UUID projectId, UUID id);

    List<DecisionRecord> search(UUID projectId, String text, DecisionStatus status);

    List<Revision> history(UUID projectId, UUID id);

    void delete(UUID projectId, UUID id);

    String markdown(UUID projectId, UUID id);

    record SaveDecision(String title, DecisionStatus status, Content content, List<UUID> componentIds,
                        List<UUID> relatedIds, UUID versionId, long revision) {
    }

    record Revision(int revision, String title, DecisionStatus status, Content content, Instant createdAt) {
    }
}

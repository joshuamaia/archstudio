package br.com.archstudio.decision.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Architecture Decision Record. */
public record DecisionRecord(UUID id, UUID projectId, int number, String title, DecisionStatus status, Content content,
                             List<UUID> componentIds, List<UUID> relatedIds, UUID versionId, boolean aiSuggested,
                             Instant createdAt, Instant updatedAt, long revision) {

    public record Content(String context, String problem, String requirements, List<Alternative> alternatives,
                          String decision, String justification, List<String> positiveConsequences,
                          List<String> negativeConsequences, String tradeOffs) {
        public Content {
            context = text(context);
            problem = text(problem);
            requirements = text(requirements);
            decision = text(decision);
            justification = text(justification);
            tradeOffs = text(tradeOffs);
            alternatives = alternatives == null ? List.of() : List.copyOf(alternatives);
            positiveConsequences = positiveConsequences == null ? List.of() : List.copyOf(positiveConsequences);
            negativeConsequences = negativeConsequences == null ? List.of() : List.copyOf(negativeConsequences);
        }

        private static String text(String value) {
            return value == null ? "" : value;
        }
    }

    public record Alternative(String name, String description) {
    }

    public DecisionRecord {
        componentIds = componentIds == null ? List.of() : List.copyOf(componentIds);
        relatedIds = relatedIds == null ? List.of() : List.copyOf(relatedIds);
        if (relatedIds.contains(id)) {
            throw DomainException.invalid("self-relation", "A decision cannot be related to itself");
        }
    }

    /** New decisions always start as proposals, including the ones suggested by the assistant. */
    public static DecisionRecord propose(UUID projectId, int number, String title, Content content, List<UUID> componentIds,
                                         List<UUID> relatedIds, UUID versionId, boolean aiSuggested, Instant now) {
        return new DecisionRecord(UUID.randomUUID(), projectId, number, title.strip(), DecisionStatus.PROPOSED, content,
                componentIds, relatedIds, versionId, aiSuggested, now, now, 0);
    }

    public DecisionRecord edit(String newTitle, DecisionStatus newStatus, Content newContent, List<UUID> components,
                               List<UUID> related, UUID version, long expectedRevision, Instant now) {
        if (!status.next().contains(newStatus)) {
            throw DomainException.conflict("invalid-status-transition",
                    "A decision cannot go from %s to %s".formatted(status, newStatus));
        }
        if (newStatus == DecisionStatus.ACCEPTED && newContent.decision().isBlank()) {
            throw DomainException.invalid("decision-required", "Describe the decision before accepting it");
        }
        return new DecisionRecord(id, projectId, number, newTitle.strip(), newStatus, newContent, components, related,
                version, aiSuggested, createdAt, now, expectedRevision);
    }
}

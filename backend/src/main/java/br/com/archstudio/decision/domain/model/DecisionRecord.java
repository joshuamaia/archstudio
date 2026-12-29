package br.com.archstudio.decision.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Architecture Decision Record.
 *
 * @param versionId version of the architecture taken as reference when the decision was made or last reviewed
 */
public record DecisionRecord(UUID id, UUID projectId, int number, String title, DecisionStatus status, Content content,
                             List<UUID> componentIds, List<UUID> relatedIds, UUID versionId, boolean aiSuggested,
                             Instant createdAt, Instant updatedAt, long revision, DecisionGovernance governance,
                             ReviewState reviewState) {

    public record Content(String context, String problem, String requirements, List<Alternative> alternatives,
                          String decision, String justification, List<String> positiveConsequences,
                          List<String> negativeConsequences, String tradeOffs, List<String> assumptions,
                          List<String> constraints, List<String> evidence, List<String> validationCriteria) {
        public Content {
            context = text(context);
            problem = text(problem);
            requirements = text(requirements);
            decision = text(decision);
            justification = text(justification);
            tradeOffs = text(tradeOffs);
            alternatives = list(alternatives);
            positiveConsequences = list(positiveConsequences);
            negativeConsequences = list(negativeConsequences);
            assumptions = list(assumptions);
            constraints = list(constraints);
            evidence = list(evidence);
            validationCriteria = list(validationCriteria);
        }

        /** The fields every decision has had since the first version. */
        public Content(String context, String problem, String requirements, List<Alternative> alternatives, String decision,
                       String justification, List<String> positiveConsequences, List<String> negativeConsequences,
                       String tradeOffs) {
            this(context, problem, requirements, alternatives, decision, justification, positiveConsequences,
                    negativeConsequences, tradeOffs, null, null, null, null);
        }

        private static String text(String value) {
            return value == null ? "" : value;
        }

        private static <T> List<T> list(List<T> value) {
            return value == null ? List.of() : List.copyOf(value);
        }
    }

    public record Alternative(String name, String description) {
    }

    /** Everything a person can change. */
    public record Edition(String title, DecisionStatus status, Content content, List<UUID> componentIds,
                          List<UUID> relatedIds, UUID versionId, DecisionGovernance governance) {
        public Edition {
            governance = governance == null ? DecisionGovernance.EMPTY : governance;
        }
    }

    public DecisionRecord {
        componentIds = componentIds == null ? List.of() : List.copyOf(componentIds);
        relatedIds = relatedIds == null ? List.of() : List.copyOf(relatedIds);
        governance = governance == null ? DecisionGovernance.EMPTY : governance;
        reviewState = reviewState == null ? ReviewState.UP_TO_DATE : reviewState;
        if (relatedIds.contains(id)) {
            throw DomainException.invalid("self-relation", "A decision cannot be related to itself");
        }
    }

    /** New decisions always start as drafts or proposals, including the ones suggested by the assistant. */
    public static DecisionRecord propose(UUID projectId, int number, Edition e, boolean aiSuggested, Instant now) {
        return new DecisionRecord(UUID.randomUUID(), projectId, number, e.title().strip(),
                e.status() == DecisionStatus.DRAFT ? DecisionStatus.DRAFT : DecisionStatus.PROPOSED, e.content(),
                e.componentIds(), e.relatedIds(), e.versionId(), aiSuggested, now, now, 0,
                e.governance().keepingSystemFields(DecisionGovernance.EMPTY), ReviewState.UP_TO_DATE);
    }

    public DecisionRecord edit(Edition e, long expectedRevision, Instant now) {
        if (!status.next().contains(e.status())) {
            throw DomainException.conflict("invalid-status-transition",
                    "A decision cannot go from %s to %s".formatted(status, e.status()));
        }
        if (e.status() == DecisionStatus.ACCEPTED && e.content().decision().isBlank()) {
            throw DomainException.invalid("decision-required", "Describe the decision before accepting it");
        }
        return new DecisionRecord(id, projectId, number, e.title().strip(), e.status(), e.content(), e.componentIds(),
                e.relatedIds(), e.versionId(), aiSuggested, createdAt, now, expectedRevision,
                e.governance().keepingSystemFields(governance), reviewState);
    }

    public DecisionRecord with(DecisionStatus newStatus, DecisionGovernance newGovernance, UUID reference,
                               List<UUID> related, Instant now) {
        return new DecisionRecord(id, projectId, number, title, newStatus, content, componentIds, related, reference,
                aiSuggested, createdAt, now, revision, newGovernance, reviewState);
    }

    public Edition edition() {
        return new Edition(title, status, content, componentIds, relatedIds, versionId, governance);
    }
}

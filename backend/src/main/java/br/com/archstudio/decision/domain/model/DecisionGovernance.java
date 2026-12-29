package br.com.archstudio.decision.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * What keeps a decision alive after it was written. Decisions created before this existed have it empty.
 *
 * @param requirementsHash fingerprint of the project requirements when the decision was accepted or last reviewed
 */
public record DecisionGovernance(List<String> owners, LocalDate decidedOn, LocalDate lastReviewedOn,
                                 List<DecisionLink> links, List<ReviewTrigger> triggers, UUID supersededById,
                                 String requirementsHash) {

    private static final int MAX_ITEMS = 50;
    public static final DecisionGovernance EMPTY = new DecisionGovernance(null, null, null, null, null, null, null);

    public DecisionGovernance {
        owners = owners == null ? List.of() : owners.stream().map(String::strip).filter(o -> !o.isEmpty()).distinct().toList();
        links = links == null ? List.of() : links.stream().filter(Objects::nonNull).distinct().toList();
        triggers = triggers == null ? List.of() : List.copyOf(triggers);
        if (owners.size() > MAX_ITEMS || links.size() > MAX_ITEMS || triggers.size() > MAX_ITEMS) {
            throw DomainException.invalid("too-many-items", "A decision accepts at most %d items per list".formatted(MAX_ITEMS));
        }
        if (triggers.stream().map(ReviewTrigger::id).distinct().count() != triggers.size()) {
            throw DomainException.invalid("invalid-trigger", "Trigger identifiers must be unique");
        }
    }

    public DecisionGovernance accepted(LocalDate today, String requirements) {
        return new DecisionGovernance(owners, decidedOn == null ? today : decidedOn, lastReviewedOn, links, triggers,
                supersededById, requirements);
    }

    public DecisionGovernance reviewed(LocalDate day, String requirements) {
        return new DecisionGovernance(owners, decidedOn, day, links, triggers, supersededById, requirements);
    }

    public DecisionGovernance supersededBy(UUID replacement) {
        return new DecisionGovernance(owners, decidedOn, lastReviewedOn, links, triggers, replacement, requirementsHash);
    }

    /** Fields controlled by the system cannot be changed by editing the decision. */
    public DecisionGovernance keepingSystemFields(DecisionGovernance current) {
        return new DecisionGovernance(owners, decidedOn, lastReviewedOn, links, triggers, current.supersededById,
                current.requirementsHash);
    }
}

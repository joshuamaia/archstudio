package br.com.archstudio.decision.domain.model;

import java.util.Set;

public enum DecisionStatus {
    DRAFT, PROPOSED, ACCEPTED, REJECTED, DEPRECATED, SUPERSEDED;

    /** Transitions that keep the history meaningful: an accepted decision is never "un-decided". */
    public Set<DecisionStatus> next() {
        return switch (this) {
            case DRAFT -> Set.of(DRAFT, PROPOSED);
            case PROPOSED -> Set.of(PROPOSED, DRAFT, ACCEPTED, REJECTED);
            case ACCEPTED -> Set.of(ACCEPTED, DEPRECATED, SUPERSEDED);
            case REJECTED -> Set.of(REJECTED, DRAFT, PROPOSED);
            case DEPRECATED -> Set.of(DEPRECATED, SUPERSEDED);
            case SUPERSEDED -> Set.of(SUPERSEDED);
        };
    }

    /** Whether it was never in force, so that it can be removed without losing history. */
    public boolean isDisposable() {
        return this == DRAFT || this == PROPOSED || this == REJECTED;
    }
}

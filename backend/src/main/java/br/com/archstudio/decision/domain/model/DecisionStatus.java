package br.com.archstudio.decision.domain.model;

import java.util.Set;

public enum DecisionStatus {
    PROPOSED, ACCEPTED, REJECTED, DEPRECATED, SUPERSEDED;

    /** Transitions that keep the history meaningful: an accepted decision is never "un-decided". */
    public Set<DecisionStatus> next() {
        return switch (this) {
            case PROPOSED -> Set.of(PROPOSED, ACCEPTED, REJECTED);
            case ACCEPTED -> Set.of(ACCEPTED, DEPRECATED, SUPERSEDED);
            case REJECTED -> Set.of(REJECTED, PROPOSED);
            case DEPRECATED -> Set.of(DEPRECATED, SUPERSEDED);
            case SUPERSEDED -> Set.of(SUPERSEDED);
        };
    }
}

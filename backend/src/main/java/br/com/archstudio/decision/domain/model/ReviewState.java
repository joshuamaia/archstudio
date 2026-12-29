package br.com.archstudio.decision.domain.model;

/** Independent of {@link DecisionStatus}: an accepted decision stays accepted while somebody looks at it again. */
public enum ReviewState {
    UP_TO_DATE, REVIEW_REQUIRED, UNDER_REVIEW, POTENTIAL_CONFLICT;

    public boolean isPending() {
        return this != UP_TO_DATE;
    }
}

package br.com.archstudio.analysis.domain.model;

/** How strongly the model supports a finding. */
public enum FindingStatus {
    /** The problem is explicit in the model. */
    CONFIRMED,
    /** The structure suggests a problem that depends on facts outside the model. */
    POTENTIAL_RISK,
    /** A property needed to decide was not informed. */
    INSUFFICIENT_INFORMATION,
    /** Improvement whose value depends on the context. */
    RECOMMENDATION
}

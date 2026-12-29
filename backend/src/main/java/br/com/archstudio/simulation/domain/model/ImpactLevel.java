package br.com.archstudio.simulation.domain.model;

/** Visual reading of a component during a failure, from the least to the most serious. */
public enum ImpactLevel {
    OPERATIONAL,
    /** The model lacks the information needed to decide, for example the zone of the component. */
    UNDETERMINED,
    DEGRADED,
    /** Still answers, but overloaded, failing often or without any spare instance. */
    HIGH_RISK,
    UNAVAILABLE;

    public boolean isImpacted() {
        return ordinal() >= DEGRADED.ordinal();
    }

    public boolean worseThan(ImpactLevel other) {
        return compareTo(other) > 0;
    }
}

package br.com.archstudio.resilience.domain.model;

import br.com.archstudio.simulation.domain.model.ImpactLevel;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reach of a simulated failure.
 *
 * @param originIds         components where the failure started; empty when it came from traffic
 * @param originConnections connections where the failure started
 * @param directIds         impacted components connected to an origin
 * @param indirectIds       impacted components reached through others
 * @param impactedShare     percentage of the runtime components that were impacted, origins included
 * @param levels            worst level of each component during the run
 * @param firstImpact       simulated second in which each component left the operational state
 * @param names             names at the time of the run, so that old results stay readable
 */
public record BlastRadius(List<UUID> originIds, List<UUID> originConnections, List<UUID> directIds, List<UUID> indirectIds,
                          double impactedShare, Map<UUID, ImpactLevel> levels, Map<UUID, Double> firstImpact,
                          List<Flow> flows, List<List<UUID>> paths, List<Protection> protections, List<Risk> risks,
                          List<Recommendation> recommendations, Map<UUID, String> names) {

    /**
     * @param derived true when the model declares no business flow and the entry point was used instead
     */
    public record Flow(String name, boolean derived, ImpactLevel level, List<UUID> componentIds, List<UUID> causes) {
        public boolean compromised() {
            return level.worseThan(ImpactLevel.DEGRADED);
        }
    }

    /** @param acted true when the run recorded the mechanism working, false when it was only present */
    public record Protection(ResiliencePattern pattern, UUID targetId, boolean acted) {
    }

    public enum RiskType {
        CRITICAL_COMPONENT_DOWN, FLOW_COMPROMISED, NO_SPARE_INSTANCE, MESSAGES_LOST, DUPLICATED_OPERATIONS, NOT_RECOVERED,
        MISSING_INFORMATION
    }

    /** @param value count or percentage, depending on the type; null when it has none */
    public record Risk(RiskType type, List<UUID> componentIds, Double value) {
    }

    public enum Reason {
        CALLER_WAITS_WITHOUT_LIMIT, CALLER_KEEPS_CALLING, CALLER_HAS_NO_ALTERNATIVE, CALLER_THREADS_EXHAUSTED,
        ORIGIN_HAS_ONE_INSTANCE, ORIGIN_DOES_NOT_SWITCH, FAILURE_DETECTED_LATE, OVERLOADED, MESSAGES_BLOCKED, QUEUE_OVERFLOW,
        PUBLISHER_GIVES_UP, REPEATED_OPERATIONS
    }

    /** A mechanism that would change this result, ready to be tried in a new simulation. */
    public record Recommendation(ResiliencePolicy policy, Reason reason, int priority) {
    }
}

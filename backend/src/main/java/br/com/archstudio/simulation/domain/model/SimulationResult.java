package br.com.archstudio.simulation.domain.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SimulationResult(List<Frame> frames, List<Event> events, Summary summary) {

    /** State of the whole system at one instant. */
    public record Frame(int second, double requestRps, double successRps, double errorRate, double latencyMs,
                        double backlog, Map<UUID, NodeFrame> nodes, List<UUID> affectedConnections,
                        List<UUID> openBreakers) {
    }

    /**
     * @param utilization null when the capacity of the component is unknown
     * @param level       null in runs stored before the levels existed
     */
    public record NodeFrame(ComponentState state, double rps, Double utilization, double errorRate, double latencyMs,
                            double backlog, int replicas, ImpactLevel level) {
    }

    public enum EventType {
        FAULT_STARTED, FAULT_ENDED, STATE_CHANGED, BREAKER_OPENED, BREAKER_HALF_OPEN, BREAKER_CLOSED,
        FALLBACK_ACTIVE, RECOVERY_STARTED, RECOVERY_COMPLETED, QUEUE_FULL, FAILOVER_COMPLETED, SCALED_OUT,
        REPLICAS_ISOLATED
    }

    /** @param detail fault type or the cause of a state change, as a language-neutral code */
    public record Event(int sequence, double second, EventType type, UUID componentId, UUID connectionId,
                        ComponentState from, ComponentState to, String detail) {
    }

    /**
     * @param availability       percentage of simulated requests answered successfully
     * @param recoverySeconds    seconds from the first failure until the error rate returned to normal; null if it never did
     * @param truncatedEvents    events not recorded because of the limit
     * @param deadLettered       messages moved to a dead letter queue instead of blocking the consumers
     * @param duplicates         operations that may have run twice because the target does not declare idempotency
     * @param rejectedRequests   requests refused by rate limits
     */
    public record Summary(double totalRequests, double failedRequests, double availability, double peakErrorRate,
                          double averageLatencyMs, double peakLatencyMs, double maxBacklog, double lostMessages,
                          Integer firstFailureSecond, Integer recoverySeconds, int affectedComponents,
                          UUID mostLoadedComponentId, Double peakUtilization, Map<UUID, ComponentState> worstStates,
                          int processedEvents, int truncatedEvents, Map<UUID, ImpactLevel> worstLevels,
                          Double deadLettered, Double duplicates, Double rejectedRequests) {
    }
}

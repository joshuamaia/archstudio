package br.com.archstudio.simulation.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.List;
import java.util.UUID;

/**
 * Everything that determines a run. Two executions with the same model and configuration produce identical results.
 *
 * @param jitterPercent      random variation of the entry traffic, drawn from {@code seed}
 * @param defaultCapacityRps capacity per instance for components that do not inform it; null means unlimited
 */
public record SimulationConfig(int durationSeconds, double baseRps, long seed, double jitterPercent,
                               Double defaultCapacityRps, boolean retriesEnabled, boolean circuitBreakersEnabled,
                               boolean fallbacksEnabled, List<Fault> faults) {

    public static final int MAX_DURATION = 1800;
    public static final int MAX_FAULTS = 50;

    public record Fault(FaultType type, UUID componentId, int atSecond, int durationSeconds, double magnitude) {
    }

    public SimulationConfig {
        faults = faults == null ? List.of() : List.copyOf(faults);
        check(durationSeconds >= 5 && durationSeconds <= MAX_DURATION, "duration must be between 5 and 1800 seconds");
        check(baseRps >= 0 && baseRps <= 1e7, "base traffic is out of range");
        check(jitterPercent >= 0 && jitterPercent <= 50, "jitter must be between 0 and 50 percent");
        check(defaultCapacityRps == null || defaultCapacityRps > 0 && defaultCapacityRps <= 1e8, "default capacity is out of range");
        check(faults.size() <= MAX_FAULTS, "too many events");
        for (Fault f : faults) {
            check(f.type() != null, "event type is required");
            check(f.atSecond() >= 0 && f.atSecond() <= durationSeconds, "event start is outside the simulation");
            check(f.durationSeconds() >= 0 && f.durationSeconds() <= MAX_DURATION, "event duration is out of range");
            check(!f.type().needsComponent() || f.componentId() != null, f.type() + " needs a component");
            check(f.magnitude() >= 0 && f.magnitude() <= switch (f.type()) {
                case CPU_SATURATION, MEMORY_SATURATION -> 1;
                case TRAFFIC_INCREASE, TRAFFIC_SPIKE, LATENCY_INCREASE, REPLICA_LOSS, SCALE_OUT -> 1000;
                case MESSAGE_ACCUMULATION -> 1e9;
                default -> Double.MAX_VALUE;
            }, "magnitude of " + f.type() + " is out of range");
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) {
            throw DomainException.invalid("invalid-simulation", "Invalid simulation: " + message);
        }
    }
}

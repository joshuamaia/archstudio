package br.com.archstudio.simulation.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.List;
import java.util.UUID;

/**
 * Everything that determines a run. Two executions with the same model and configuration produce identical results.
 *
 * @param jitterPercent      random variation of the entry traffic, drawn from {@code seed}
 * @param defaultCapacityRps capacity per instance for components that do not inform it; null means unlimited
 * @param explicitPatterns   when true, resilience mechanisms only help if the model declares them, and slow
 *                           dependencies hold the threads of their callers. Absent in runs stored before it existed.
 */
public record SimulationConfig(int durationSeconds, double baseRps, long seed, double jitterPercent,
                               Double defaultCapacityRps, boolean retriesEnabled, boolean circuitBreakersEnabled,
                               boolean fallbacksEnabled, List<Fault> faults, Boolean explicitPatterns) {

    public static final int MAX_DURATION = 1800;
    public static final int MAX_FAULTS = 50;

    /**
     * @param connectionId target of the faults that affect a connection
     * @param location     zone or region name, as written in the properties of the components
     */
    public record Fault(FaultType type, UUID componentId, int atSecond, int durationSeconds, double magnitude,
                        UUID connectionId, String location) {

        public Fault {
            location = location == null || location.isBlank() ? null : location.strip();
        }

        public Fault(FaultType type, UUID componentId, int atSecond, int durationSeconds, double magnitude) {
            this(type, componentId, atSecond, durationSeconds, magnitude, null, null);
        }

        boolean hasTarget() {
            return switch (type.target()) {
                case NONE -> true;
                case COMPONENT -> componentId != null;
                case CONNECTION -> connectionId != null;
                case LOCATION -> location != null;
                case ANY -> componentId != null || connectionId != null || location != null;
            };
        }
    }

    public SimulationConfig(int durationSeconds, double baseRps, long seed, double jitterPercent,
                            Double defaultCapacityRps, boolean retriesEnabled, boolean circuitBreakersEnabled,
                            boolean fallbacksEnabled, List<Fault> faults) {
        this(durationSeconds, baseRps, seed, jitterPercent, defaultCapacityRps, retriesEnabled, circuitBreakersEnabled,
                fallbacksEnabled, faults, false);
    }

    public SimulationConfig {
        explicitPatterns = explicitPatterns != null && explicitPatterns;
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
            check(f.hasTarget(), f.type() + " needs a " + f.type().target().name().toLowerCase(java.util.Locale.ROOT));
            check(f.location() == null || f.location().length() <= 120, "location is too long");
            check(f.magnitude() >= 0 && f.magnitude() <= switch (f.type()) {
                case CPU_SATURATION, MEMORY_SATURATION, PROCESSING_FAILURE -> 1;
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

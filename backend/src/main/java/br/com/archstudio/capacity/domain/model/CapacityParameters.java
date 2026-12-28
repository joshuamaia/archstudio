package br.com.archstudio.capacity.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.Map;
import java.util.UUID;

/**
 * Workload assumptions. When {@code requestsPerSecond} is absent it is derived from the interactive response time law,
 * {@code X = N / (R + Z)}.
 *
 * @param overrides what-if values per component, applied on top of the model
 */
public record CapacityParameters(Double requestsPerSecond, double concurrentUsers, double thinkTimeSeconds,
                                 double processingTimeMs, Double capacityPerInstance, Double cacheHitRatio,
                                 double requestSizeKb, double responseSizeKb, double messageSizeKb, double dailyDataGb,
                                 double monthlyGrowthPercent, double consumerRate, double storageCapacityGb,
                                 double targetUtilization, double errorRate, int horizonMonths,
                                 Map<UUID, Override> overrides) {

    public record Override(Integer replicas, Double capacityRps) {
    }

    public CapacityParameters {
        overrides = overrides == null ? Map.of() : overrides;
        check(requestsPerSecond == null || in(requestsPerSecond, 0, 1e8), "requestsPerSecond");
        check(in(concurrentUsers, 0, 1e9), "concurrentUsers");
        check(in(thinkTimeSeconds, 0, 86400), "thinkTimeSeconds");
        check(in(processingTimeMs, 0.01, 3.6e6), "processingTimeMs");
        check(capacityPerInstance == null || in(capacityPerInstance, 0.001, 1e8), "capacityPerInstance");
        check(cacheHitRatio == null || in(cacheHitRatio, 0, 1), "cacheHitRatio");
        check(in(requestSizeKb, 0, 1e7) && in(responseSizeKb, 0, 1e7) && in(messageSizeKb, 0, 1e7), "sizes");
        check(in(dailyDataGb, 0, 1e9) && in(storageCapacityGb, 0, 1e12), "storage");
        check(in(monthlyGrowthPercent, 0, 1000), "monthlyGrowthPercent");
        check(in(consumerRate, 0.001, 1e8), "consumerRate");
        check(in(targetUtilization, 0.05, 0.99), "targetUtilization");
        check(in(errorRate, 0, 0.9), "errorRate");
        check(horizonMonths >= 1 && horizonMonths <= 60, "horizonMonths");
        overrides.values().forEach(o -> check((o.replicas() == null || o.replicas() >= 1 && o.replicas() <= 100_000)
                && (o.capacityRps() == null || in(o.capacityRps(), 0.001, 1e8)), "overrides"));
    }

    private static boolean in(double value, double min, double max) {
        return value >= min && value <= max;
    }

    private static void check(boolean valid, String field) {
        if (!valid) {
            throw DomainException.invalid("invalid-capacity-parameter", "Parameter out of range: " + field);
        }
    }

    public double entryRps() {
        if (requestsPerSecond != null) {
            return requestsPerSecond;
        }
        return concurrentUsers / (processingTimeMs / 1000 + thinkTimeSeconds);
    }
}

package br.com.archstudio.capacity.domain.model;

import java.util.List;
import java.util.UUID;

/** Mathematical estimates, never production measurements. {@code null} means "the model does not allow this value". */
public record CapacityResult(double entryRps, double offeredRps, Double maxSustainableRps, UUID bottleneckId,
                             List<ComponentCapacity> components, List<QueueGrowth> queues, Network network,
                             Storage storage, List<ScalingPoint> scaling) {

    public enum CapacitySource { MODEL, OVERRIDE, PARAMETER, DERIVED }

    /** Why the M/M/c waiting time is, or is not, presented. */
    public enum QueueModel { APPLICABLE, UNSTABLE }

    /**
     * @param meanInstancesBusy  offered load in Erlangs, λ/μ
     * @param waitMs             M/M/c mean waiting time; only when utilisation is below 1
     * @param concurrentRequests Little's law, L = λ x W; only when utilisation is below 1
     */
    public record ComponentCapacity(UUID id, String name, double arrivalRps, int replicas, double capacityPerInstance,
                                    CapacitySource source, double totalCapacity, double utilization,
                                    int recommendedReplicas, double throughputRps, double meanInstancesBusy,
                                    QueueModel queueModel, Double waitMs, Double responseMs, Double concurrentRequests) {
    }

    /** Backlog of one consumer group. */
    public record QueueGrowth(UUID queueId, UUID consumerId, String queue, String consumer, double arrivalRate,
                              double serviceRate, double growthPerSecond, double backlogPerHour,
                              Double secondsUntilFull, int recommendedConsumers) {
    }

    public record Network(double ingressMbps, double egressMbps, double messagingMbps, double monthlyTransferGb) {
    }

    public record Storage(double monthlyGb, List<StoragePoint> projection, Integer monthsUntilFull) {
    }

    public record StoragePoint(int month, double totalGb) {
    }

    /** Effect of adding replicas to the bottleneck. */
    public record ScalingPoint(int replicas, double utilization, Double responseMs) {
    }
}

package br.com.archstudio.capacity.domain.service;

import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
import br.com.archstudio.capacity.domain.model.CapacityResult.CapacitySource;
import br.com.archstudio.capacity.domain.model.CapacityResult.ComponentCapacity;
import br.com.archstudio.capacity.domain.model.CapacityResult.Network;
import br.com.archstudio.capacity.domain.model.CapacityResult.QueueGrowth;
import br.com.archstudio.capacity.domain.model.CapacityResult.QueueModel;
import br.com.archstudio.capacity.domain.model.CapacityResult.ScalingPoint;
import br.com.archstudio.capacity.domain.model.CapacityResult.Storage;
import br.com.archstudio.capacity.domain.model.CapacityResult.StoragePoint;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.graph.TrafficModel;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;

/** Applies the traffic model and the queueing formulas to every component that receives load. */
public final class CapacityCalculator {

    private static final double SECONDS_PER_MONTH = 30 * 86400d;

    private CapacityCalculator() {
    }

    public static CapacityResult calculate(ArchitectureModel model, CapacityParameters p) {
        TrafficModel traffic = new TrafficModel(ArchitectureGraph.of(model));
        double offered = QueueingMath.withRetries(p.entryRps(), p.errorRate());
        Map<UUID, Double> rates = traffic.propagate(offered, p.cacheHitRatio());

        List<ComponentCapacity> components = traffic.graph().nodes().stream()
                .filter(c -> !Traits.isClient(c) && !Traits.isDeadLetter(c) && rates.getOrDefault(c.id(), 0d) > 0)
                .map(c -> component(c, rates.get(c.id()), p)).toList();

        ComponentCapacity bottleneck = components.stream()
                .max(Comparator.comparingDouble(ComponentCapacity::utilization)).orElse(null);
        // Rates are proportional to the entry rate, so the limit of the system is a simple ratio.
        Double sustainable = bottleneck == null ? null
                : round(p.entryRps() * p.targetUtilization() / bottleneck.utilization());

        return new CapacityResult(round(p.entryRps()), round(offered), sustainable,
                bottleneck == null ? null : bottleneck.id(), components, queues(traffic, rates, p),
                network(traffic, rates, offered, p), storage(p), scaling(bottleneck));
    }

    private static ComponentCapacity component(ComponentNode c, double arrival, CapacityParameters p) {
        CapacityParameters.Override override = p.overrides().get(c.id());
        int replicas = override != null && override.replicas() != null ? override.replicas() : c.replicas();
        double perInstance;
        CapacitySource source;
        OptionalDouble informed = positive(c.number("capacityRps"));
        if (override != null && override.capacityRps() != null) {
            perInstance = override.capacityRps();
            source = CapacitySource.OVERRIDE;
        } else if (informed.isPresent()) {
            perInstance = informed.getAsDouble();
            source = CapacitySource.MODEL;
        } else if (p.capacityPerInstance() != null) {
            perInstance = p.capacityPerInstance();
            source = CapacitySource.PARAMETER;
        } else {
            // One request at a time per instance: μ = 1 / S.
            perInstance = 1000 / p.processingTimeMs();
            source = CapacitySource.DERIVED;
        }
        double utilization = QueueingMath.utilization(arrival, replicas, perInstance);
        OptionalDouble wait = QueueingMath.erlangCWait(arrival, replicas, perInstance);
        double serviceSeconds = positive(c.number("latencyMs")).orElse(p.processingTimeMs()) / 1000;
        Double response = wait.isPresent() ? wait.getAsDouble() + serviceSeconds : null;
        return new ComponentCapacity(c.id(), c.name(), round(arrival), replicas, round(perInstance), source,
                round(perInstance * replicas), round4(utilization),
                QueueingMath.serversFor(arrival, perInstance, p.targetUtilization()),
                round(Math.min(arrival, perInstance * replicas)), round(arrival / perInstance),
                wait.isPresent() ? QueueModel.APPLICABLE : QueueModel.UNSTABLE,
                wait.isPresent() ? round(wait.getAsDouble() * 1000) : null,
                response == null ? null : round(response * 1000),
                response == null ? null : round(QueueingMath.littleL(arrival, response)));
    }

    private static List<QueueGrowth> queues(TrafficModel traffic, Map<UUID, Double> rates, CapacityParameters p) {
        List<QueueGrowth> result = new ArrayList<>();
        ArchitectureGraph graph = traffic.graph();
        for (ComponentNode queue : graph.nodes()) {
            if (!Traits.isBroker(queue)) {
                continue;
            }
            for (ConnectionEdge e : graph.out(queue.id())) {
                ComponentNode consumer = graph.node(e.targetId());
                if (!Traits.isService(consumer)) {
                    continue;
                }
                double arrival = rates.getOrDefault(queue.id(), 0d) * e.callsPerRequest();
                CapacityParameters.Override override = p.overrides().get(consumer.id());
                int replicas = override != null && override.replicas() != null ? override.replicas() : consumer.replicas();
                double perConsumer = positive(consumer.number("consumerRate")).orElse(p.consumerRate());
                double growth = Math.max(0, arrival - perConsumer * replicas);
                OptionalDouble depth = positive(queue.number("maxQueueDepth"));
                result.add(new QueueGrowth(queue.id(), consumer.id(), queue.name(), consumer.name(), round(arrival),
                        round(perConsumer * replicas), round(growth), round(growth * 3600),
                        growth > 0 && depth.isPresent() ? round(depth.getAsDouble() / growth) : null,
                        QueueingMath.serversFor(arrival, perConsumer, p.targetUtilization())));
            }
        }
        return result;
    }

    private static Network network(TrafficModel traffic, Map<UUID, Double> rates, double offered, CapacityParameters p) {
        double messages = traffic.graph().nodes().stream().filter(Traits::isBroker)
                .mapToDouble(c -> rates.getOrDefault(c.id(), 0d)).sum();
        double kilobytesPerSecond = offered * (p.requestSizeKb() + p.responseSizeKb());
        return new Network(round(megabits(offered * p.requestSizeKb())), round(megabits(offered * p.responseSizeKb())),
                round(megabits(messages * p.messageSizeKb())), round(kilobytesPerSecond * SECONDS_PER_MONTH / 1e6));
    }

    private static double megabits(double kilobytesPerSecond) {
        return kilobytesPerSecond * 8 / 1000;
    }

    /** Monthly volume grows geometrically: V(m) = V0 x (1 + g)^(m-1); storage is the running sum. */
    private static Storage storage(CapacityParameters p) {
        double monthly = p.dailyDataGb() * 30;
        double total = 0;
        Integer full = null;
        List<StoragePoint> points = new ArrayList<>();
        for (int month = 1; month <= p.horizonMonths(); month++) {
            total += monthly * Math.pow(1 + p.monthlyGrowthPercent() / 100, month - 1);
            points.add(new StoragePoint(month, round(total)));
            if (full == null && p.storageCapacityGb() > 0 && total > p.storageCapacityGb()) {
                full = month;
            }
        }
        return new Storage(round(monthly), points, full);
    }

    private static List<ScalingPoint> scaling(ComponentCapacity b) {
        if (b == null) {
            return List.of();
        }
        int max = Math.clamp(2L * Math.max(b.replicas(), b.recommendedReplicas()), 4, 400);
        int step = Math.max(1, max / 20);
        List<ScalingPoint> points = new ArrayList<>();
        for (int c = 1; c <= max; c += step) {
            OptionalDouble wait = QueueingMath.erlangCWait(b.arrivalRps(), c, b.capacityPerInstance());
            points.add(new ScalingPoint(c, round4(QueueingMath.utilization(b.arrivalRps(), c, b.capacityPerInstance())),
                    wait.isPresent() ? round((wait.getAsDouble() + 1 / b.capacityPerInstance()) * 1000) : null));
        }
        return points;
    }

    private static OptionalDouble positive(OptionalDouble value) {
        return value.isPresent() && value.getAsDouble() > 0 ? value : OptionalDouble.empty();
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    private static double round4(double value) {
        return Math.round(value * 10_000) / 10_000.0;
    }
}

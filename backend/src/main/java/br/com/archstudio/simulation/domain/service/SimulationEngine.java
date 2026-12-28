package br.com.archstudio.simulation.domain.service;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.graph.TrafficModel;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;
import br.com.archstudio.simulation.domain.model.ComponentState;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationConfig.Fault;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.EventType;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.model.SimulationResult.NodeFrame;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.CancellationException;

/**
 * Discrete-event simulation of an architecture under load and faults.
 *
 * <p>A priority queue orders events by time: fault boundaries, recoveries, circuit breaker timers and a periodic
 * evaluation (one per simulated second). Each evaluation propagates load downstream along the acyclic traffic graph and
 * propagates errors and latency upstream using the values of the previous evaluation, so a failure climbs one hop per
 * second and cyclic dependencies need no special treatment.
 *
 * <p>Errors have two parts. Transient ones come from overload and hit requests at random, so a retry may succeed.
 * Persistent ones come from something that is down, too slow or cut off, and fail again on every retry.
 *
 * <p>The engine touches nothing outside the model: no network, clock or global randomness.
 */
public final class SimulationEngine {

    static final int MAX_EVENTS = 2000;
    private static final int MAX_NODE_SAMPLES = 30_000;
    private static final double DEGRADED_UTILIZATION = 0.8;
    private static final double BREAKER_THRESHOLD = 0.5;
    private static final int BREAKER_SAMPLES = 3;
    private static final int BREAKER_OPEN_SECONDS = 10;
    private static final double MAX_QUEUEING_FACTOR = 20;

    /** Receives each frame as soon as it is computed. */
    public interface Observer {
        void frame(Frame frame, List<Event> newEvents);

        boolean cancelled();
    }

    private enum Kind { FAULT_END, FAULT_START, RECOVERED, BREAKER_PROBE, EVALUATE }

    private record Scheduled(double time, Kind kind, int sequence, Fault fault, UUID target) {
    }

    private enum Breaker { CLOSED, OPEN, HALF_OPEN }

    private static final class Node {
        final ComponentNode component;
        final double baseLatency;
        final double capacityPerInstance;
        ComponentState state = ComponentState.HEALTHY;
        ComponentState worst = ComponentState.HEALTHY;
        int downCount;
        int replicaDelta;
        double latencyFactor = 1;
        double capacityFactor = 1;
        boolean recovering;
        boolean consumersStopped;
        int forcedOpen;
        double rps;
        double errorRate;
        /** Part of {@code errorRate} that no retry can solve. */
        double persistentError;
        double latency;
        double previousError;
        double previousPersistent;
        double previousLatency;
        boolean usingFallback;

        Node(ComponentNode component, Double defaultCapacity) {
            this.component = component;
            this.baseLatency = component.number("latencyMs").orElse(Traits.isClient(component) ? 0 : 10);
            double informed = component.number("capacityRps").orElse(0);
            boolean unlimited = Traits.isClient(component) || Traits.isDeadLetter(component);
            this.capacityPerInstance = unlimited ? 0 : informed > 0 ? informed : defaultCapacity == null ? 0 : defaultCapacity;
            this.latency = baseLatency;
            this.previousLatency = baseLatency;
        }

        int replicas() {
            return Math.max(0, component.replicas() + replicaDelta);
        }

        boolean down() {
            return downCount > 0 || replicas() == 0;
        }

        /** Infinite when the capacity was not informed. */
        double capacity() {
            if (down()) {
                return 0;
            }
            double factor = Math.max(0.01, capacityFactor) * (recovering ? 0.5 : 1);
            return capacityPerInstance <= 0 ? Double.POSITIVE_INFINITY : capacityPerInstance * replicas() * factor;
        }

        Double utilization() {
            double capacity = capacity();
            return Double.isInfinite(capacity) ? null : capacity == 0 ? (Double) (rps > 0 ? 1d : 0d) : (Double) (rps / capacity);
        }
    }

    private static final class Link {
        final ConnectionEdge edge;
        Breaker breaker = Breaker.CLOSED;
        int failures;
        double backlog;
        double backlogBefore;

        Link(ConnectionEdge edge) {
            this.edge = edge;
        }
    }

    private final SimulationConfig config;
    private final TrafficModel traffic;
    private final ArchitectureGraph graph;
    private final Map<UUID, Node> nodes = new LinkedHashMap<>();
    private final Map<UUID, Link> links = new LinkedHashMap<>();
    private final PriorityQueue<Scheduled> agenda = new PriorityQueue<>((a, b) -> {
        int byTime = Double.compare(a.time(), b.time());
        int byKind = byTime != 0 ? byTime : a.kind().compareTo(b.kind());
        return byKind != 0 ? byKind : Integer.compare(a.sequence(), b.sequence());
    });
    private final List<Fault> activeTraffic = new ArrayList<>();
    private final Map<Fault, Boolean> active = new java.util.IdentityHashMap<>();
    private final SplittableRandom random;
    private final List<Event> events = new ArrayList<>();
    private final List<Event> pending = new ArrayList<>();
    private final List<Frame> frames = new ArrayList<>();
    private final Observer observer;
    private final int sampling;
    private int sequence;
    private int processed;
    private int truncated;

    private double totalRequests;
    private double failedRequests;
    private double latencySum;
    private double peakError;
    private double peakLatency;
    private double maxBacklog;
    private double lostMessages;
    private Integer firstFailure;
    private Integer lastFailure;
    private double peakUtilization = -1;
    private UUID mostLoaded;

    private SimulationEngine(ArchitectureModel model, SimulationConfig config, Observer observer) {
        this.config = config;
        this.observer = observer;
        this.random = new SplittableRandom(config.seed());
        this.traffic = new TrafficModel(ArchitectureGraph.of(model));
        this.graph = traffic.graph();
        graph.nodes().stream().filter(Traits::isRuntime)
                .forEach(c -> nodes.put(c.id(), new Node(c, config.defaultCapacityRps())));
        graph.edges().forEach(e -> links.put(e.id(), new Link(e)));
        this.sampling = Math.max(1, (int) Math.ceil((double) nodes.size() * (config.durationSeconds() + 1) / MAX_NODE_SAMPLES));
    }

    public static SimulationResult run(ArchitectureModel model, SimulationConfig config, Observer observer) {
        return new SimulationEngine(model, config, observer).execute();
    }

    private SimulationResult execute() {
        if (nodes.isEmpty()) {
            throw DomainException.invalid("empty-architecture", "Add components before running a simulation");
        }
        for (Fault f : config.faults()) {
            if (f.type().needsComponent() && !nodes.containsKey(f.componentId())) {
                throw DomainException.invalid("invalid-simulation", "An event references a component that cannot be simulated");
            }
            schedule(f.atSecond(), Kind.FAULT_START, f, f.componentId());
        }
        for (int t = 0; t <= config.durationSeconds(); t++) {
            schedule(t, Kind.EVALUATE, null, null);
        }
        while (!agenda.isEmpty()) {
            if (observer.cancelled()) {
                throw new CancellationException();
            }
            Scheduled next = agenda.poll();
            if (next.time() > config.durationSeconds()) {
                break;
            }
            processed++;
            switch (next.kind()) {
                case FAULT_START -> start(next.fault(), next.time());
                case FAULT_END -> end(next.fault(), next.time());
                case RECOVERED -> recovered(nodes.get(next.target()), next.time());
                case BREAKER_PROBE -> probe(links.get(next.target()), next.time());
                case EVALUATE -> evaluate((int) next.time());
            }
        }
        return new SimulationResult(frames, events, summary());
    }

    private void schedule(double time, Kind kind, Fault fault, UUID target) {
        agenda.add(new Scheduled(time, kind, sequence++, fault, target));
    }

    // ---------------------------------------------------------------- faults

    private void start(Fault f, double time) {
        record(time, EventType.FAULT_STARTED, f.componentId(), null, null, null, f.type().name());
        if (f.type() == FaultType.RECOVER) {
            List.copyOf(active.keySet()).stream().filter(a -> f.componentId().equals(a.componentId())).forEach(a -> end(a, time));
            return;
        }
        apply(f, 1);
        if (f.type() == FaultType.SCALE_OUT || f.type() == FaultType.MESSAGE_ACCUMULATION) {
            return; // One-off changes: there is nothing to end later.
        }
        active.put(f, true);
        if (f.type() != FaultType.TRAFFIC_INCREASE && f.durationSeconds() > 0) {
            schedule(time + f.durationSeconds(), Kind.FAULT_END, f, f.componentId());
        }
    }

    private void end(Fault f, double time) {
        if (active.remove(f) == null) {
            return;
        }
        apply(f, -1);
        record(time, EventType.FAULT_ENDED, f.componentId(), null, null, null, f.type().name());
        boolean restarts = f.type() == FaultType.COMPONENT_DOWN || f.type() == FaultType.CACHE_DOWN
                || f.type() == FaultType.MEMORY_SATURATION && f.magnitude() >= 0.9
                || f.type() == FaultType.REPLICA_LOSS && f.magnitude() >= nodes.get(f.componentId()).component.replicas();
        if (restarts) {
            Node n = nodes.get(f.componentId());
            n.recovering = true;
            record(time, EventType.RECOVERY_STARTED, f.componentId(), null, null, null, strategy(n));
            schedule(time + recoverySeconds(n), Kind.RECOVERED, null, f.componentId());
        }
    }

    private void apply(Fault f, int direction) {
        Node n = f.componentId() == null ? null : nodes.get(f.componentId());
        switch (f.type()) {
            case TRAFFIC_INCREASE, TRAFFIC_SPIKE -> {
                if (direction > 0) {
                    activeTraffic.add(f);
                } else {
                    activeTraffic.remove(f);
                }
            }
            case COMPONENT_DOWN, CACHE_DOWN -> n.downCount += direction;
            case LATENCY_INCREASE -> n.latencyFactor *= direction > 0 ? Math.max(1, f.magnitude()) : 1 / Math.max(1, f.magnitude());
            case CPU_SATURATION -> {
                double factor = Math.max(0.01, 1 - f.magnitude());
                n.capacityFactor *= direction > 0 ? factor : 1 / factor;
            }
            case MEMORY_SATURATION -> {
                if (direction < 0) {
                    n.capacityFactor = 1;
                }
            }
            case MESSAGE_ACCUMULATION -> {
                List<Link> groups = consumerLinks(n);
                groups.forEach(l -> l.backlog += f.magnitude());
            }
            case CONSUMER_LOSS -> {
                if (Traits.isBroker(n.component)) {
                    consumerLinks(n).forEach(l -> nodes.get(l.edge.targetId()).consumersStopped = direction > 0);
                } else {
                    n.consumersStopped = direction > 0;
                }
            }
            case REPLICA_LOSS -> n.replicaDelta -= direction * (int) f.magnitude();
            case SCALE_OUT -> n.replicaDelta += (int) f.magnitude();
            case CIRCUIT_OPEN -> n.forcedOpen += direction;
            case RECOVER -> { }
        }
    }

    private List<Link> consumerLinks(Node broker) {
        return graph.out(broker.component.id()).stream().filter(e -> isConsumerEdge(e)).map(e -> links.get(e.id())).toList();
    }

    private boolean isConsumerEdge(ConnectionEdge e) {
        return Traits.isBroker(graph.node(e.sourceId())) && !Traits.isDeadLetter(graph.node(e.targetId()))
                && !Traits.isBroker(graph.node(e.targetId()));
    }

    private static String strategy(Node n) {
        return n.component.text("recoveryStrategy").orElse("NONE");
    }

    /** Assumed time to restart with half of the capacity, by recovery strategy. Documented in docs/simulation. */
    private static int recoverySeconds(Node n) {
        return switch (strategy(n)) {
            case "MULTI_ZONE" -> 3;
            case "FAILOVER" -> 5;
            case "RESTART" -> 15;
            case "BACKUP_RESTORE" -> 120;
            default -> 30;
        };
    }

    private void recovered(Node n, double time) {
        if (!n.recovering || n.down()) {
            return;
        }
        n.recovering = false;
        record(time, EventType.RECOVERY_COMPLETED, n.component.id(), null, null, null, strategy(n));
    }

    private void probe(Link link, double time) {
        if (link.breaker == Breaker.OPEN) {
            link.breaker = Breaker.HALF_OPEN;
            record(time, EventType.BREAKER_HALF_OPEN, link.edge.targetId(), link.edge.id(), null, null, "");
        }
    }

    // ------------------------------------------------------------ evaluation

    private double entryRate(int second) {
        double factor = 1;
        for (Fault f : activeTraffic) {
            if (f.type() == FaultType.TRAFFIC_SPIKE) {
                factor *= f.magnitude();
            } else {
                double progress = f.durationSeconds() == 0 ? 1
                        : Math.min(1, (double) (second - f.atSecond()) / f.durationSeconds());
                factor *= 1 + (f.magnitude() - 1) * progress;
            }
        }
        double jitter = config.jitterPercent() == 0 ? 0 : (random.nextDouble() * 2 - 1) * config.jitterPercent() / 100;
        return Math.max(0, config.baseRps() * factor * (1 + jitter));
    }

    private void evaluate(int second) {
        progressMemoryFaults(second);
        double entry = entryRate(second);
        links.values().forEach(l -> l.backlogBefore = l.backlog);
        Map<UUID, Double> rates = traffic.propagate(entry, this::edgeRate);
        nodes.forEach((id, n) -> n.rps = rates.getOrDefault(id, 0d));
        trimQueues(second);
        for (Node n : nodes.values()) {
            computeHealth(n);
        }
        for (Node n : nodes.values()) {
            updateState(n, second);
            Double u = n.utilization();
            if (u != null && !n.down() && u > peakUtilization) {
                peakUtilization = u;
                mostLoaded = n.component.id();
            }
        }
        links.values().forEach(l -> updateBreaker(l, second));
        aggregate(second, entry);
        nodes.values().forEach(n -> {
            n.previousError = n.errorRate;
            n.previousPersistent = n.persistentError;
            n.previousLatency = n.latency;
        });
    }

    /** Capacity shrinks linearly while memory fills; a severe leak ends in a crash. */
    private void progressMemoryFaults(int second) {
        active.keySet().stream().filter(f -> f.type() == FaultType.MEMORY_SATURATION).forEach(f -> {
            double progress = f.durationSeconds() == 0 ? 1
                    : Math.min(1, (double) (second - f.atSecond()) / f.durationSeconds());
            double used = f.magnitude() * progress;
            nodes.get(f.componentId()).capacityFactor = used >= 0.9 ? 0.01 : 1 - used * 0.8;
        });
    }

    /** Requests per second sent through a connection, given the rate that arrived at its source. */
    private double edgeRate(ConnectionEdge e, double arrival) {
        Node source = nodes.get(e.sourceId());
        Node target = nodes.get(e.targetId());
        double served = Math.min(arrival, source.capacity());
        Link link = links.get(e.id());
        if (isConsumerEdge(e)) {
            double arriving = served * e.callsPerRequest();
            double rate = target.component.number("consumerRate").orElse(0);
            double consumers = rate > 0 ? rate * target.replicas() * target.capacityFactor * (target.recovering ? 0.5 : 1)
                    : target.capacity();
            double possible = target.consumersStopped || target.down() || source.down() ? 0 : consumers;
            double drained = Math.min(link.backlog + arriving, possible);
            link.backlog = Math.max(0, link.backlog + arriving - drained);
            return drained;
        }
        double calls = served * e.callsPerRequest() * traffic.cacheFactor(e, cacheRatio(e));
        if (e.async()) {
            return calls;
        }
        if (isOpen(link)) {
            return 0;
        }
        if (link.breaker == Breaker.HALF_OPEN) {
            return calls * 0.1;
        }
        double amplification = 1;
        for (int retry = 1; retry <= attempts(e); retry++) {
            amplification += failureAfter(retry, target.previousError, target.previousPersistent);
        }
        return calls * amplification;
    }

    /** Probability that all of the first {@code tries} attempts fail: P + (1 - P) x T^tries. */
    private static double failureAfter(int tries, double error, double persistent) {
        if (persistent >= 1) {
            return 1;
        }
        double transientError = Math.max(0, 1 - (1 - error) / (1 - persistent));
        return persistent + (1 - persistent) * Math.pow(transientError, tries);
    }

    /** Hit ratio of the cache used by the caller, or zero while that cache is unavailable. */
    private Double cacheRatio(ConnectionEdge e) {
        return graph.out(e.sourceId()).stream().map(x -> nodes.get(x.targetId())).filter(n -> Traits.isCache(n.component))
                .findFirst().map(n -> n.down() ? 0d : null).orElse(null);
    }

    private int attempts(ConnectionEdge e) {
        return config.retriesEnabled() ? (int) Math.min(10, e.number("retryAttempts").orElse(0)) : 0;
    }

    private boolean hasBreaker(ConnectionEdge e) {
        return config.circuitBreakersEnabled()
                && e.flag("circuitBreaker").or(() -> nodes.get(e.sourceId()).component.flag("circuitBreaker")).orElse(false);
    }

    private boolean isOpen(Link link) {
        return link.breaker == Breaker.OPEN || nodes.get(link.edge.targetId()).forcedOpen > 0;
    }

    private boolean hasFallback(ConnectionEdge e) {
        // Losing a cache slows the data store down but does not break the caller.
        boolean cacheAside = Traits.isCache(graph.node(e.targetId()))
                && graph.out(e.sourceId()).stream().anyMatch(x -> Traits.isDataStore(graph.node(x.targetId())));
        return cacheAside || config.fallbacksEnabled() && e.flag("fallback").orElse(false);
    }

    private void trimQueues(int second) {
        for (Link link : links.values()) {
            if (!isConsumerEdge(link.edge)) {
                continue;
            }
            double limit = graph.node(link.edge.sourceId()).number("maxQueueDepth").orElse(0);
            if (limit > 0 && link.backlog > limit) {
                lostMessages += link.backlog - limit;
                link.backlog = limit;
                if (link.backlogBefore < limit) {
                    record(second, EventType.QUEUE_FULL, link.edge.sourceId(), link.edge.id(), null, null, "");
                }
            }
        }
    }

    private void computeHealth(Node n) {
        n.usingFallback = false;
        if (n.down()) {
            n.errorRate = 1;
            n.persistentError = 1;
            n.latency = 0;
            return;
        }
        Double utilization = n.utilization();
        double own = utilization != null && utilization > 1 ? 1 - 1 / utilization : 0;
        double queueing = utilization == null ? 1 : Math.min(MAX_QUEUEING_FACTOR, 1 / (1 - Math.min(utilization, 0.95)));
        double latency = n.baseLatency * n.latencyFactor * queueing;
        double success = 1;
        double persistentSuccess = 1;
        for (ConnectionEdge e : graph.out(n.component.id())) {
            if (e.async()) {
                continue;
            }
            Node target = nodes.get(e.targetId());
            double weight = Math.min(1, e.callsPerRequest());
            double timeout = e.number("timeoutMs").orElse(0);
            double targetLatency = target.previousLatency + e.number("latencyMs").orElse(0);
            boolean timedOut = timeout > 0 && targetLatency > timeout;
            double failure;
            double persistent;
            if (isOpen(links.get(e.id()))) {
                failure = 1;
                persistent = 1;
            } else {
                double single = timedOut ? 1 : target.previousError;
                persistent = timedOut ? 1 : target.previousPersistent;
                failure = failureAfter(1 + attempts(e), single, persistent);
                double perCall = timeout > 0 ? Math.min(targetLatency, timeout) : targetLatency;
                latency += weight * perCall * (1 + single * attempts(e));
            }
            if (failure > 0.01 && hasFallback(e)) {
                n.usingFallback = true;
            } else {
                success *= 1 - failure * weight;
                persistentSuccess *= 1 - persistent * weight;
            }
        }
        n.latency = Math.min(latency, 600_000);
        n.errorRate = Math.min(1, 1 - (1 - own) * success);
        n.persistentError = Math.min(n.errorRate, 1 - persistentSuccess);
    }

    private void updateState(Node n, int second) {
        Double utilization = n.utilization();
        double backlogLimit = n.component.number("maxQueueDepth").orElse(0);
        double backlog = backlogOf(n);
        boolean queueing = backlog > 0 && consumerLinks(n).stream().anyMatch(l -> l.backlog > l.backlogBefore);
        ComponentState next;
        String cause;
        if (n.down()) {
            next = ComponentState.UNAVAILABLE;
            cause = "FAULT";
        } else if (n.recovering) {
            next = ComponentState.RECOVERING;
            cause = "RECOVERY";
        } else if (n.errorRate >= 0.9) {
            next = ComponentState.UNAVAILABLE;
            cause = "DEPENDENCY";
        } else if (utilization != null && utilization > 1 || backlogLimit > 0 && backlog >= backlogLimit * 0.9) {
            next = ComponentState.OVERLOADED;
            cause = backlog > 0 ? "BACKLOG" : "LOAD";
        } else if (n.errorRate >= 0.01) {
            next = ComponentState.DEGRADED;
            cause = "ERRORS";
        } else if (n.usingFallback) {
            next = ComponentState.DEGRADED;
            cause = "FALLBACK";
        } else if (utilization != null && utilization >= DEGRADED_UTILIZATION || n.consumersStopped || queueing) {
            next = ComponentState.DEGRADED;
            cause = queueing || n.consumersStopped ? "BACKLOG" : "LOAD";
        } else if (n.latencyFactor > 1.5) {
            next = ComponentState.DEGRADED;
            cause = "LATENCY";
        } else {
            next = ComponentState.HEALTHY;
            cause = "NORMAL";
        }
        if (next != n.state) {
            record(second, EventType.STATE_CHANGED, n.component.id(), null, n.state, next, cause);
            if (cause.equals("FALLBACK")) {
                record(second, EventType.FALLBACK_ACTIVE, n.component.id(), null, null, null, "");
            }
            n.state = next;
        }
        if (severity(next) > severity(n.worst)) {
            n.worst = next;
        }
    }

    private static int severity(ComponentState s) {
        return switch (s) {
            case HEALTHY -> 0;
            case RECOVERING -> 1;
            case DEGRADED -> 2;
            case OVERLOADED -> 3;
            case UNAVAILABLE -> 4;
        };
    }

    private void updateBreaker(Link link, int second) {
        if (link.edge.async() || !hasBreaker(link.edge)) {
            return;
        }
        Node target = nodes.get(link.edge.targetId());
        double timeout = link.edge.number("timeoutMs").orElse(0);
        boolean failing = target.errorRate >= BREAKER_THRESHOLD
                || timeout > 0 && target.latency + link.edge.number("latencyMs").orElse(0) > timeout;
        switch (link.breaker) {
            case CLOSED -> {
                link.failures = failing ? link.failures + 1 : 0;
                if (link.failures >= BREAKER_SAMPLES) {
                    open(link, second);
                }
            }
            case HALF_OPEN -> {
                if (failing) {
                    open(link, second);
                } else {
                    link.breaker = Breaker.CLOSED;
                    link.failures = 0;
                    record(second, EventType.BREAKER_CLOSED, link.edge.targetId(), link.edge.id(), null, null, "");
                }
            }
            case OPEN -> { }
        }
    }

    private void open(Link link, int second) {
        link.breaker = Breaker.OPEN;
        record(second, EventType.BREAKER_OPENED, link.edge.targetId(), link.edge.id(), null, null, "");
        schedule(second + BREAKER_OPEN_SECONDS, Kind.BREAKER_PROBE, null, link.edge.id());
    }

    private double backlogOf(Node n) {
        return Traits.isBroker(n.component) ? consumerLinks(n).stream().mapToDouble(l -> l.backlog).sum() : 0;
    }

    // ------------------------------------------------------------ results

    private void aggregate(int second, double entry) {
        double error = 0;
        double latency = 0;
        List<ComponentNode> entries = traffic.entries().stream().filter(c -> nodes.containsKey(c.id())).toList();
        for (ComponentNode c : entries) {
            error += nodes.get(c.id()).errorRate / entries.size();
            latency += nodes.get(c.id()).latency / entries.size();
        }
        double backlog = links.values().stream().mapToDouble(l -> l.backlog).sum();
        totalRequests += entry;
        failedRequests += entry * error;
        latencySum += latency;
        peakError = Math.max(peakError, error);
        peakLatency = Math.max(peakLatency, latency);
        maxBacklog = Math.max(maxBacklog, backlog);
        if (error > 0.01) {
            firstFailure = firstFailure == null ? second : firstFailure;
            lastFailure = second;
        }
        List<Event> fresh = List.copyOf(pending);
        if (second % sampling == 0 || second == config.durationSeconds()) {
            Map<UUID, NodeFrame> states = new LinkedHashMap<>();
            nodes.forEach((id, n) -> states.put(id, new NodeFrame(n.state, round(n.rps),
                    n.utilization() == null ? null : round4(n.utilization()), round4(n.errorRate), round(n.latency),
                    round(backlogOf(n)), n.replicas())));
            List<UUID> affected = links.values().stream()
                    .filter(l -> !l.edge.async() && (nodes.get(l.edge.targetId()).errorRate >= 0.01 || isOpen(l))
                            || l.backlog > l.backlogBefore).map(l -> l.edge.id()).toList();
            List<UUID> open = links.values().stream().filter(this::isOpen).map(l -> l.edge.id()).toList();
            Frame frame = new Frame(second, round(entry), round(entry * (1 - error)), round4(error), round(latency),
                    round(backlog), states, affected, open);
            frames.add(frame);
            pending.clear();
            observer.frame(frame, fresh);
        }
    }

    private Summary summary() {
        Map<UUID, ComponentState> worst = new LinkedHashMap<>();
        nodes.forEach((id, n) -> worst.put(id, n.worst));
        int affected = (int) nodes.values().stream().filter(n -> n.worst != ComponentState.HEALTHY).count();
        boolean stillFailing = lastFailure != null && lastFailure >= config.durationSeconds();
        return new Summary(round(totalRequests), round(failedRequests),
                totalRequests == 0 ? 100 : round4(100 * (1 - failedRequests / totalRequests)), round4(peakError),
                round(latencySum / (config.durationSeconds() + 1)), round(peakLatency), round(maxBacklog),
                round(lostMessages), firstFailure,
                firstFailure == null || stillFailing ? null : lastFailure - firstFailure + 1, affected, mostLoaded,
                peakUtilization < 0 ? null : round4(peakUtilization), worst, processed, truncated);
    }

    private void record(double second, EventType type, UUID component, UUID connection, ComponentState from,
                        ComponentState to, String detail) {
        if (events.size() >= MAX_EVENTS) {
            truncated++;
            return;
        }
        Event event = new Event(events.size(), second, type, component, connection, from, to, detail);
        events.add(event);
        pending.add(event);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    private static double round4(double value) {
        return Math.round(value * 10_000) / 10_000.0;
    }
}

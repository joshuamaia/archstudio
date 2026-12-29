package br.com.archstudio.resilience.domain.service;

import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.BlastRadius.Flow;
import br.com.archstudio.resilience.domain.model.BlastRadius.Protection;
import br.com.archstudio.resilience.domain.model.BlastRadius.Reason;
import br.com.archstudio.resilience.domain.model.BlastRadius.Recommendation;
import br.com.archstudio.resilience.domain.model.BlastRadius.Risk;
import br.com.archstudio.resilience.domain.model.BlastRadius.RiskType;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Placement;
import br.com.archstudio.shared.domain.model.Traits;
import br.com.archstudio.simulation.domain.model.ComponentState;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.ImpactLevel;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationConfig.Fault;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.EventType;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads the result of a simulation and explains how far the failure went and what would contain it. */
public final class BlastRadiusCalculator {

    private static final int MAX_PATHS = 15;
    private static final int MAX_RECOMMENDATIONS = 12;
    /** They change the experiment, but they are not failures. */
    private static final Set<FaultType> NOT_FAILURES = EnumSet.of(FaultType.SCALE_OUT, FaultType.RECOVER);
    private static final Set<FaultType> SLOW = EnumSet.of(FaultType.LATENCY_INCREASE, FaultType.NETWORK_PARTITION,
            FaultType.CONNECTION_TIMEOUT);

    private final ArchitectureModel model;
    private final ArchitectureGraph graph;
    private final List<Fault> faults;
    private final Summary summary;
    private final List<Event> events;
    private final Map<UUID, ImpactLevel> levels;
    private final Set<UUID> origins = new LinkedHashSet<>();
    private final Set<UUID> originConnections = new LinkedHashSet<>();
    private final Set<UUID> impacted = new LinkedHashSet<>();

    private BlastRadiusCalculator(ArchitectureModel model, SimulationConfig config, Summary summary, List<Event> events) {
        this.model = model;
        this.graph = DependencyAnalyzer.runtime(model);
        this.faults = config.faults().stream().filter(f -> !NOT_FAILURES.contains(f.type())).toList();
        this.summary = summary;
        this.events = events;
        this.levels = levels(summary);
        faults.forEach(this::locateOrigin);
        levels.forEach((id, level) -> {
            if (level.isImpacted()) {
                impacted.add(id);
            }
        });
        impacted.addAll(origins);
    }

    public static BlastRadius calculate(ArchitectureModel model, SimulationConfig config, Summary summary, List<Event> events) {
        return new BlastRadiusCalculator(model, config, summary, events).result();
    }

    /** Runs stored before the levels existed only have states. */
    private static Map<UUID, ImpactLevel> levels(Summary summary) {
        if (summary.worstLevels() != null) {
            return summary.worstLevels();
        }
        Map<UUID, ImpactLevel> levels = new LinkedHashMap<>();
        summary.worstStates().forEach((id, state) -> levels.put(id, switch (state) {
            case HEALTHY -> ImpactLevel.OPERATIONAL;
            case DEGRADED, RECOVERING -> ImpactLevel.DEGRADED;
            case OVERLOADED -> ImpactLevel.HIGH_RISK;
            case UNAVAILABLE -> ImpactLevel.UNAVAILABLE;
        }));
        return levels;
    }

    private void locateOrigin(Fault f) {
        if (f.type().target() == FaultType.Target.NONE) {
            return;
        }
        if (f.componentId() != null) {
            origins.add(f.componentId());
        } else if (f.connectionId() != null) {
            originConnections.add(f.connectionId());
        } else {
            String place = Placement.key(f.location());
            graph.nodes().stream().filter(c -> f.type() != FaultType.REGION_DOWN && Placement.keys(c, "zone").contains(place)
                    || f.type() != FaultType.ZONE_DOWN && Placement.keys(c, "region").contains(place))
                    .forEach(c -> origins.add(c.id()));
        }
    }

    private BlastRadius result() {
        Set<UUID> direct = new LinkedHashSet<>();
        for (ConnectionEdge e : graph.edges()) {
            if (origins.contains(e.targetId()) || originConnections.contains(e.id())) {
                direct.add(e.sourceId());
            }
            if (origins.contains(e.sourceId()) && (e.async() || Traits.isBroker(graph.node(e.sourceId())))) {
                direct.add(e.targetId());
            }
        }
        if (origins.isEmpty() && originConnections.isEmpty()) {
            summary.worstStates().forEach((id, state) -> {
                if (state == ComponentState.OVERLOADED) {
                    direct.add(id);
                }
            });
        }
        direct.retainAll(impacted);
        direct.removeAll(origins);
        List<UUID> indirect = impacted.stream().filter(id -> !origins.contains(id) && !direct.contains(id)).toList();
        Map<UUID, String> names = new LinkedHashMap<>();
        model.components().forEach(c -> names.put(c.id(), c.name()));
        List<Flow> flows = flows();
        return new BlastRadius(List.copyOf(origins), List.copyOf(originConnections), List.copyOf(direct), indirect,
                Math.round(1000.0 * impacted.size() / Math.max(1, graph.nodes().size())) / 10.0, levels, firstImpact(), flows,
                paths(), protections(), risks(flows), recommendations(), names);
    }

    private Map<UUID, Double> firstImpact() {
        Map<UUID, Double> first = new LinkedHashMap<>();
        for (Event e : events) {
            if (e.type() == EventType.STATE_CHANGED && e.to() != ComponentState.HEALTHY) {
                first.putIfAbsent(e.componentId(), e.second());
            }
        }
        return first;
    }

    /** Declared flows; when there is none, each entry point stands for the journey that starts on it. */
    private List<Flow> flows() {
        Map<String, List<UUID>> declared = new LinkedHashMap<>();
        for (ComponentNode c : graph.nodes()) {
            Placement.names(c, "businessFlow").forEach(name -> declared.computeIfAbsent(name, n -> new ArrayList<>()).add(c.id()));
        }
        if (declared.isEmpty()) {
            return graph.entryPoints().stream().map(c -> {
                List<UUID> members = new ArrayList<>(List.of(c.id()));
                members.addAll(graph.transitiveDependencies(c.id()));
                return new Flow(c.name(), true, level(c.id()), members,
                        members.stream().filter(id -> level(c.id()).isImpacted() && origins.contains(id)).toList());
            }).toList();
        }
        return declared.entrySet().stream().map(f -> {
            ImpactLevel worst = f.getValue().stream().map(this::level).max(Comparator.naturalOrder()).orElseThrow();
            return new Flow(f.getKey(), false, worst, f.getValue(),
                    f.getValue().stream().filter(id -> worst.isImpacted() && level(id) == worst).toList());
        }).toList();
    }

    private ImpactLevel level(UUID id) {
        return levels.getOrDefault(id, ImpactLevel.UNDETERMINED);
    }

    /** Shortest route of the failure to each impacted component, keeping only the routes that are not part of another. */
    private List<List<UUID>> paths() {
        Map<UUID, UUID> previous = new HashMap<>();
        Set<UUID> seen = new LinkedHashSet<>(origins);
        originConnections.stream().map(this::edge).filter(java.util.Objects::nonNull).forEach(e -> seen.add(e.sourceId()));
        Deque<UUID> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            UUID current = queue.poll();
            List<UUID> next = new ArrayList<>(graph.in(current).stream().map(ConnectionEdge::sourceId).toList());
            graph.out(current).stream().filter(ConnectionEdge::async).forEach(e -> next.add(e.targetId()));
            for (UUID id : next) {
                if (impacted.contains(id) && seen.add(id)) {
                    previous.put(id, current);
                    queue.add(id);
                }
            }
        }
        Set<UUID> inner = new HashSet<>(previous.values());
        return previous.keySet().stream().filter(id -> !inner.contains(id)).map(id -> DependencyAnalyzer.path(id, previous))
                .sorted(Comparator.comparingInt((List<UUID> p) -> p.size()).reversed()
                        .thenComparing(p -> p.toString())).limit(MAX_PATHS).toList();
    }

    private ConnectionEdge edge(UUID id) {
        return graph.edges().stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
    }

    // ------------------------------------------------------------ protections

    private List<Protection> protections() {
        return PolicyApplier.policies(model).stream().filter(this::isNearTheFailure)
                .map(p -> new Protection(p.pattern(), p.targetId(), acted(p)))
                .sorted(Comparator.comparing(Protection::acted).reversed()).toList();
    }

    private boolean isNearTheFailure(ResiliencePolicy p) {
        ConnectionEdge e = edge(p.targetId());
        return e == null ? impacted.contains(p.targetId())
                : originConnections.contains(e.id()) || impacted.contains(e.targetId())
                || e.async() && impacted.contains(e.sourceId());
    }

    private boolean acted(ResiliencePolicy p) {
        ConnectionEdge e = edge(p.targetId());
        return switch (p.pattern()) {
            case CIRCUIT_BREAKER -> events.stream().anyMatch(x -> x.type() == EventType.BREAKER_OPENED && p.targetId().equals(x.connectionId()));
            case FALLBACK -> happened(EventType.FALLBACK_ACTIVE, e.sourceId())
                    && (impacted.contains(e.targetId()) || originConnections.contains(e.id()));
            case FAILOVER -> happened(EventType.FAILOVER_COMPLETED, p.targetId());
            case AUTOSCALING -> happened(EventType.SCALED_OUT, p.targetId());
            case HEALTH_CHECK -> happened(EventType.REPLICAS_ISOLATED, p.targetId()) || happened(EventType.FAILOVER_COMPLETED, p.targetId());
            case RATE_LIMITING -> changedBecause(p.targetId(), "THROTTLED");
            case TIMEOUT -> isSlow(e);
            case DEAD_LETTER_QUEUE -> summary.deadLettered() != null && summary.deadLettered() > 0 && isFailingConsumer(e.targetId());
            case BACKPRESSURE -> happened(EventType.QUEUE_FULL, p.targetId());
            default -> false;
        };
    }

    private boolean happened(EventType type, UUID component) {
        return events.stream().anyMatch(e -> e.type() == type && component.equals(e.componentId()));
    }

    private boolean changedBecause(UUID component, String cause) {
        return events.stream().anyMatch(e -> e.type() == EventType.STATE_CHANGED && component.equals(e.componentId())
                && cause.equals(e.detail()));
    }

    private boolean hit(UUID component, Set<FaultType> types) {
        return faults.stream().anyMatch(f -> types.contains(f.type()) && component.equals(f.componentId()));
    }

    private boolean isSlow(ConnectionEdge e) {
        return originConnections.contains(e.id()) || hit(e.targetId(), SLOW);
    }

    private boolean isFailingConsumer(UUID component) {
        return hit(component, EnumSet.of(FaultType.PROCESSING_FAILURE));
    }

    // ------------------------------------------------------------ risks and recommendations

    private List<Risk> risks(List<Flow> flows) {
        List<Risk> risks = new ArrayList<>();
        risk(risks, RiskType.CRITICAL_COMPONENT_DOWN, levels.entrySet().stream()
                .filter(e -> e.getValue() == ImpactLevel.UNAVAILABLE && graph.node(e.getKey()) != null
                        && graph.node(e.getKey()).criticality().isElevated()).map(Map.Entry::getKey).toList());
        risk(risks, RiskType.FLOW_COMPROMISED, flows.stream().filter(Flow::compromised)
                .flatMap(f -> f.causes().stream()).distinct().toList());
        risk(risks, RiskType.NO_SPARE_INSTANCE, origins.stream().filter(id -> graph.node(id) != null)
                .filter(id -> !DependencyAnalyzer.redundant(graph.node(id))).toList());
        value(risks, RiskType.MESSAGES_LOST, summary.lostMessages());
        value(risks, RiskType.DUPLICATED_OPERATIONS, summary.duplicates());
        if (summary.firstFailureSecond() != null && summary.recoverySeconds() == null) {
            risks.add(new Risk(RiskType.NOT_RECOVERED, List.of(), null));
        }
        risk(risks, RiskType.MISSING_INFORMATION, levels.entrySet().stream()
                .filter(e -> e.getValue() == ImpactLevel.UNDETERMINED).map(Map.Entry::getKey).toList());
        return risks;
    }

    private static void risk(List<Risk> risks, RiskType type, List<UUID> components) {
        if (!components.isEmpty()) {
            risks.add(new Risk(type, components, (double) components.size()));
        }
    }

    private static void value(List<Risk> risks, RiskType type, Double value) {
        if (value != null && value >= 1) {
            risks.add(new Risk(type, List.of(), value));
        }
    }

    private List<Recommendation> recommendations() {
        Map<String, Recommendation> found = new LinkedHashMap<>();
        for (ConnectionEdge e : graph.edges()) {
            boolean reached = originConnections.contains(e.id()) || impacted.contains(e.targetId());
            if (e.sync() && reached && !Traits.isClient(graph.node(e.sourceId()))) {
                protectCaller(found, e);
            } else if (e.async()) {
                protectMessages(found, e);
            }
        }
        origins.stream().map(graph::node).filter(java.util.Objects::nonNull).forEach(c -> protectOrigin(found, c));
        impacted.stream().map(graph::node).filter(java.util.Objects::nonNull).forEach(c -> protectCapacity(found, c));
        return found.values().stream().sorted(Comparator.comparingInt(Recommendation::priority)).limit(MAX_RECOMMENDATIONS).toList();
    }

    private void protectCaller(Map<String, Recommendation> found, ConnectionEdge e) {
        boolean slow = isSlow(e);
        suggest(found, ResiliencePattern.TIMEOUT, e.id(), Reason.CALLER_WAITS_WITHOUT_LIMIT, slow ? 1 : 3);
        if (DependencyAnalyzer.hardGraph(graph).out(e.sourceId()).contains(e)) {
            suggest(found, ResiliencePattern.FALLBACK, e.id(), Reason.CALLER_HAS_NO_ALTERNATIVE, 1);
        }
        suggest(found, ResiliencePattern.CIRCUIT_BREAKER, e.id(), Reason.CALLER_KEEPS_CALLING, 2);
        if (slow && level(e.sourceId()).worseThan(ImpactLevel.DEGRADED)) {
            suggest(found, ResiliencePattern.BULKHEAD, e.id(), Reason.CALLER_THREADS_EXHAUSTED, 2);
        }
        if (summary.duplicates() != null && summary.duplicates() >= 1 && slow && ResiliencePattern.RETRY.isActive(e.properties())) {
            suggest(found, ResiliencePattern.IDEMPOTENCY, e.targetId(), Reason.REPEATED_OPERATIONS, 2);
        }
    }

    private void protectMessages(Map<String, Recommendation> found, ConnectionEdge e) {
        if (isFailingConsumer(e.targetId()) && Traits.isBroker(graph.node(e.sourceId()))) {
            boolean modelled = graph.out(e.sourceId()).stream().anyMatch(x -> Traits.isDeadLetter(graph.node(x.targetId())));
            if (!modelled) {
                suggest(found, ResiliencePattern.DEAD_LETTER_QUEUE, e.id(), Reason.MESSAGES_BLOCKED, 1);
            }
            suggest(found, ResiliencePattern.IDEMPOTENCY, e.targetId(), Reason.REPEATED_OPERATIONS, 2);
        }
        if (summary.lostMessages() >= 1 && Traits.isBroker(graph.node(e.targetId()))) {
            if (happened(EventType.QUEUE_FULL, e.targetId())) {
                suggest(found, ResiliencePattern.BACKPRESSURE, e.targetId(), Reason.QUEUE_OVERFLOW, 1);
            } else if (origins.contains(e.targetId()) || originConnections.contains(e.id())) {
                suggest(found, ResiliencePattern.RETRY, e.id(), Reason.PUBLISHER_GIVES_UP, 1);
            }
        }
    }

    private void protectOrigin(Map<String, Recommendation> found, ComponentNode c) {
        boolean stopped = hit(c.id(), EnumSet.of(FaultType.COMPONENT_DOWN, FaultType.CACHE_DOWN, FaultType.REPLICA_LOSS))
                || faults.stream().anyMatch(f -> f.type() == FaultType.ZONE_DOWN || f.type() == FaultType.REGION_DOWN);
        if (!stopped || Traits.isManaged(c)) {
            return;
        }
        if (c.replicas() < 2) {
            suggest(found, ResiliencePattern.REPLICATION, c.id(), Reason.ORIGIN_HAS_ONE_INSTANCE, 1);
        }
        suggest(found, ResiliencePattern.FAILOVER, c.id(), Reason.ORIGIN_DOES_NOT_SWITCH, 1);
        suggest(found, ResiliencePattern.HEALTH_CHECK, c.id(), Reason.FAILURE_DETECTED_LATE, 2);
    }

    private void protectCapacity(Map<String, Recommendation> found, ComponentNode c) {
        double capacity = c.number("capacityRps").orElse(0) * c.replicas();
        if (capacity <= 0 || summary.worstStates().get(c.id()) != ComponentState.OVERLOADED && !changedBecause(c.id(), "LOAD")) {
            return;
        }
        if (!ResiliencePattern.AUTOSCALING.isActive(c.properties())) {
            add(found, new ResiliencePolicy(ResiliencePattern.AUTOSCALING, c.id(), true,
                    Map.of("autoscaling", true, "maxReplicas", Math.max(4, c.replicas() * 2))), Reason.OVERLOADED, 1);
        }
        if (c.number("rateLimitRps").isEmpty()) {
            add(found, new ResiliencePolicy(ResiliencePattern.RATE_LIMITING, c.id(), true,
                    Map.of("rateLimiting", true, "rateLimitRps", Math.floor(capacity * 0.9))), Reason.OVERLOADED, 3);
        }
    }

    private void suggest(Map<String, Recommendation> found, ResiliencePattern pattern, UUID target, Reason reason, int priority) {
        ConnectionEdge e = edge(target);
        boolean present = e != null ? PolicyApplier.isActive(pattern, e, model) : pattern.isActive(graph.node(target).properties());
        boolean applicable = e != null ? pattern.appliesTo(e, model) : pattern.appliesTo(graph.node(target));
        if (!present && applicable) {
            add(found, ResiliencePolicy.enable(pattern, target), reason, priority);
        }
    }

    private static void add(Map<String, Recommendation> found, ResiliencePolicy policy, Reason reason, int priority) {
        found.merge(policy.pattern() + ":" + policy.targetId(), new Recommendation(policy, reason, priority),
                (a, b) -> a.priority() <= b.priority() ? a : b);
    }
}

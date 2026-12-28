package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What a rule can see and report. One instance per rule evaluation. */
public final class RuleContext {

    private final ArchitectureRule rule;
    private final RuleConfiguration configuration;
    private final ArchitectureGraph graph;
    private final ArchitectureGraph syncGraph;
    private final List<Finding> findings = new ArrayList<>();
    private int checked;
    private int unknown;

    public RuleContext(ArchitectureRule rule, RuleConfiguration configuration, ArchitectureGraph graph,
                       ArchitectureGraph syncGraph) {
        this.rule = rule;
        this.configuration = configuration;
        this.graph = graph;
        this.syncGraph = syncGraph;
    }

    ArchitectureGraph graph() {
        return graph;
    }

    /** Only synchronous connections between runtime components: the paths a request can wait on. */
    ArchitectureGraph syncGraph() {
        return syncGraph;
    }

    double parameter(String name) {
        return configuration.parameters().getOrDefault(name, rule.parameters().get(name));
    }

    Stream<ComponentNode> components(Predicate<ComponentNode> filter) {
        return graph.nodes().stream().filter(filter);
    }

    Stream<ConnectionEdge> connections(Predicate<ConnectionEdge> filter) {
        return graph.edges().stream().filter(filter);
    }

    ComponentNode source(ConnectionEdge e) {
        return graph.node(e.sourceId());
    }

    ComponentNode target(ConnectionEdge e) {
        return graph.node(e.targetId());
    }

    /** Marks one more element as covered by the rule. A rule that never checks anything is "not applicable". */
    void check() {
        checked++;
    }

    void confirmed(Severity severity, Collection<ComponentNode> components, Collection<ConnectionEdge> connections,
                   Map<String, Object> evidence) {
        report(FindingStatus.CONFIRMED, severity, components, connections, evidence);
    }

    void risk(Severity severity, Collection<ComponentNode> components, Collection<ConnectionEdge> connections,
              Map<String, Object> evidence) {
        report(FindingStatus.POTENTIAL_RISK, severity, components, connections, evidence);
    }

    void recommend(Severity severity, Collection<ComponentNode> components, Collection<ConnectionEdge> connections,
                   Map<String, Object> evidence) {
        report(FindingStatus.RECOMMENDATION, severity, components, connections, evidence);
    }

    /** A decision was not possible. Reported once per rule element, at INFO severity, and never penalised. */
    void unknown(Collection<ComponentNode> components, Collection<ConnectionEdge> connections, String property) {
        unknown++;
        report(FindingStatus.INSUFFICIENT_INFORMATION, Severity.INFO, components, connections, Map.of("property", property));
    }

    /**
     * Common shape of a protection check: explicit {@code false} is a confirmed problem, absence is unknown.
     */
    void requireFlag(ComponentNode component, String key, Severity severity) {
        check();
        Optional<Boolean> value = component.flag(key);
        if (value.isEmpty()) {
            unknown(List.of(component), List.of(), key);
        } else if (!value.get()) {
            confirmed(severity, List.of(component), List.of(), Map.of("component", component.name()));
        }
    }

    private void report(FindingStatus status, Severity severity, Collection<ComponentNode> components,
                        Collection<ConnectionEdge> connections, Map<String, Object> evidence) {
        Severity effective = status != FindingStatus.INSUFFICIENT_INFORMATION && configuration.severityOverride() != null
                ? configuration.severityOverride() : severity;
        Map<String, Object> details = new java.util.TreeMap<>(evidence);
        details.putIfAbsent("component", names(components));
        findings.add(new Finding(rule.id(), rule.category(), effective, status,
                components.stream().map(ComponentNode::id).toList(), connections.stream().map(ConnectionEdge::id).toList(),
                details));
    }

    static String names(Collection<ComponentNode> components) {
        String joined = components.stream().limit(6).map(ComponentNode::name).collect(Collectors.joining(", "));
        return components.size() > 6 ? joined + " (+" + (components.size() - 6) + ")" : joined;
    }

    List<ComponentNode> nodes(Collection<UUID> ids) {
        return ids.stream().map(graph::node).toList();
    }

    /** Redundant when replicated, autoscaled with more than one replica, or operated by a provider. */
    static boolean isRedundant(ComponentNode c) {
        return Traits.isManaged(c) || c.replicas() > 1;
    }

    public List<Finding> findings() {
        return findings;
    }

    public RuleOutcome outcome() {
        int violations = (int) findings.stream()
                .filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION).count();
        RuleOutcome.State state = checked == 0 ? RuleOutcome.State.NOT_APPLICABLE
                : violations > 0 ? RuleOutcome.State.VIOLATED : RuleOutcome.State.PASSED;
        return new RuleOutcome(rule.id(), state, checked, unknown, violations);
    }
}

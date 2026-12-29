package br.com.archstudio.resilience.domain.service;

import br.com.archstudio.resilience.domain.model.DependencyReport;
import br.com.archstudio.resilience.domain.model.DependencyReport.ComponentDependencies;
import br.com.archstudio.resilience.domain.model.DependencyReport.Concern;
import br.com.archstudio.resilience.domain.model.DependencyReport.Recovery;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Formulas of the resilience indicators. Every weight is a constant here and is explained in docs/resilience. */
public final class ResilienceScorer {

    /** Longest synchronous chain that still counts as short. */
    private static final int SHORT_CHAIN = 2;
    private static final int LONG_CHAIN = 7;

    private ResilienceScorer() {
    }

    public static ResilienceIndicators score(ArchitectureModel model, DependencyReport report) {
        ArchitectureGraph graph = DependencyAnalyzer.runtime(model);
        Map<UUID, ComponentNode> nodes = model.componentsById();
        List<ComponentDependencies> owned = report.components().stream()
                .filter(c -> !Traits.isClient(nodes.get(c.componentId())) && !Traits.isExternal(nodes.get(c.componentId())))
                .toList();
        double redundancy = percent(owned.stream().filter(ComponentDependencies::redundant).count(), owned.size(), 100);
        double tolerance = 100 * DependencyAnalyzer.average(graph.edges().stream()
                .filter(e -> !Traits.isClient(graph.node(e.sourceId())) && !Traits.isDeadLetter(graph.node(e.targetId())))
                .map(e -> protection(graph, e)).toList());
        if (graph.edges().stream().allMatch(e -> Traits.isClient(graph.node(e.sourceId())))) {
            tolerance = 100; // No internal call can fail.
        }
        double recovery = owned.isEmpty() ? 100 : 100 * DependencyAnalyzer.average(owned.stream()
                .map(c -> readiness(nodes.get(c.componentId()), c)).toList());

        int others = Math.max(1, report.components().size() - 1);
        List<Double> reach = owned.stream()
                .map(c -> DependencyAnalyzer.share(c.hardDependents().size(), others) * (c.redundant() ? 0.3 : 1)).toList();
        double cascading = 100 * DependencyAnalyzer.average(reach);
        double blast = 100 * report.components().stream().filter(c -> !Traits.isClient(nodes.get(c.componentId())))
                .mapToDouble(c -> DependencyAnalyzer.share(c.hardDependents().size(), others)).max().orElse(0);

        double spof = percent(owned.stream().filter(c -> c.concerns().contains(Concern.SINGLE_POINT_OF_FAILURE)).count(), owned.size(), 0);
        double cycle = percent(report.with(Concern.IN_CYCLE).size(), report.components().size(), 0);
        double coupled = percent(report.with(Concern.EXCESSIVE_COUPLING).size(), report.components().size(), 0);
        int longest = report.chains().isEmpty() ? 0 : report.chains().getFirst().hops();
        double chain = 100 * Math.clamp((longest - SHORT_CHAIN) / (double) (LONG_CHAIN - SHORT_CHAIN), 0, 1);
        double risk = 0.4 * spof + 0.25 * cycle + 0.2 * chain + 0.15 * coupled;

        double resilience = 0.25 * tolerance + 0.2 * redundancy + 0.15 * recovery + 0.15 * (100 - risk)
                + 0.15 * (100 - cascading) + 0.1 * (100 - blast);
        return new ResilienceIndicators(round(resilience), round(risk), round(blast), round(tolerance), round(redundancy),
                round(recovery), round(cascading), round(confidence(model, owned, nodes)));
    }

    /** How well one call is prepared for the failure of its target, from 0 to 1. */
    private static double protection(ArchitectureGraph graph, ConnectionEdge e) {
        ComponentNode source = graph.node(e.sourceId());
        boolean retry = e.number("retryAttempts").orElse(0) > 0;
        if (e.async()) {
            boolean deadLetter = e.flag("deadLetterQueue").orElse(false)
                    || graph.out(e.sourceId()).stream().anyMatch(x -> Traits.isDeadLetter(graph.node(x.targetId())));
            boolean consuming = Traits.isBroker(source);
            return 0.6 + (retry ? 0.2 : 0) + (!consuming || deadLetter ? 0.2 : 0);
        }
        return (e.number("timeoutMs").orElse(0) > 0 ? 0.3 : 0) + (retry ? 0.1 : 0)
                + (e.flag("circuitBreaker").or(() -> source.flag("circuitBreaker")).orElse(false) ? 0.2 : 0)
                + (e.flag("bulkhead").orElse(false) ? 0.1 : 0) + (e.flag("fallback").orElse(false) ? 0.3 : 0);
    }

    private static double readiness(ComponentNode c, ComponentDependencies d) {
        boolean data = Traits.isDataStore(c);
        double score = d.missing().contains(Recovery.HEALTH_CHECK) ? 0 : 0.35;
        score += d.missing().contains(Recovery.RECOVERY_STRATEGY) ? 0 : data ? 0.3 : 0.65;
        return score + (data && !d.missing().contains(Recovery.BACKUP) ? 0.35 : 0);
    }

    private static double confidence(ArchitectureModel model, List<ComponentDependencies> owned, Map<UUID, ComponentNode> nodes) {
        List<Double> informed = new ArrayList<>();
        owned.forEach(c -> {
            ComponentNode n = nodes.get(c.componentId());
            if (!Traits.isManaged(n)) {
                for (String key : List.of("replicas", "healthCheck", "recoveryStrategy")) {
                    informed.add(n.properties().containsKey(key) ? 1d : 0d);
                }
            }
        });
        model.connections().stream().filter(ConnectionEdge::sync)
                .forEach(e -> informed.add(e.properties().containsKey("timeoutMs") ? 1d : 0d));
        return informed.isEmpty() ? 100 : 100 * DependencyAnalyzer.average(informed);
    }

    private static double percent(long part, long total, double whenEmpty) {
        return total == 0 ? whenEmpty : 100.0 * part / total;
    }

    private static double round(double value) {
        return Math.round(Math.clamp(value, 0, 100) * 10) / 10.0;
    }
}

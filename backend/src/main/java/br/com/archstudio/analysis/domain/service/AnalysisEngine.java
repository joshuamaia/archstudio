package br.com.archstudio.analysis.domain.service;

import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.GraphMetrics;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.rule.ArchitectureRule;
import br.com.archstudio.analysis.domain.rule.RuleContext;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Runs every enabled rule over the graph. Pure and deterministic: the same model always yields the same report. */
public final class AnalysisEngine {

    /** Receives progress; may throw {@link java.util.concurrent.CancellationException} to stop the analysis. */
    public interface Progress {
        void ruleCompleted(String ruleId, int completed, int total);
    }

    private final List<ArchitectureRule> rules;

    public AnalysisEngine(List<ArchitectureRule> rules) {
        this.rules = rules.stream().sorted(Comparator.comparing(ArchitectureRule::id)).toList();
    }

    public List<ArchitectureRule> rules() {
        return rules;
    }

    public AnalysisReport analyse(ArchitectureModel model, Map<String, RuleConfiguration> configurations, Progress progress) {
        ArchitectureGraph graph = ArchitectureGraph.of(model);
        ArchitectureGraph sync = synchronousGraph(graph);
        List<Finding> findings = new ArrayList<>();
        List<RuleOutcome> outcomes = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            ArchitectureRule rule = rules.get(i);
            RuleConfiguration configuration = configurations.getOrDefault(rule.id(), RuleConfiguration.defaults(rule.id()));
            if (configuration.enabled()) {
                RuleContext context = new RuleContext(rule, configuration, graph, sync);
                rule.evaluate(context);
                findings.addAll(context.findings());
                outcomes.add(context.outcome());
            } else {
                outcomes.add(new RuleOutcome(rule.id(), RuleOutcome.State.DISABLED, 0, 0, 0));
            }
            progress.ruleCompleted(rule.id(), i + 1, rules.size());
        }
        findings.sort(Comparator.comparing(Finding::severity, Comparator.reverseOrder())
                .thenComparing((Finding f) -> f.status() == FindingStatus.INSUFFICIENT_INFORMATION)
                .thenComparing(Finding::ruleId));
        return new AnalysisReport(findings, outcomes, metrics(graph, sync));
    }

    public static ArchitectureGraph synchronousGraph(ArchitectureGraph graph) {
        return graph.filterEdges(e -> e.sync() && Traits.isRuntime(graph.node(e.sourceId()))
                && Traits.isRuntime(graph.node(e.targetId())));
    }

    private static GraphMetrics metrics(ArchitectureGraph graph, ArchitectureGraph sync) {
        int v = graph.nodes().size();
        int e = graph.edges().size();
        var path = sync.criticalPath(c -> c.number("latencyMs").orElse(0), x -> x.number("latencyMs").orElse(0));
        List<UUID> critical = path.map(ArchitectureGraph.WeightedPath::nodes).orElse(List.of());
        boolean complete = !critical.isEmpty() && critical.stream().map(graph::node)
                .filter(c -> !Traits.isClient(c)).allMatch(c -> c.number("latencyMs").isPresent());
        int longest = sync.criticalPath(c -> 0, x -> 1).map(p -> (int) p.weight()).orElse(0);
        return new GraphMetrics(v, e, sync.edges().size(), graph.entryPoints().size(), graph.cycles().size(),
                graph.topologicalOrder().isPresent(), graph.weaklyConnectedComponents().size(),
                List.copyOf(graph.articulationPoints()), critical,
                path.map(ArchitectureGraph.WeightedPath::weight).orElse(0d), complete, longest,
                v == 0 ? 0 : round(2.0 * e / v), v < 2 ? 0 : round((double) e / (v * (v - 1.0))));
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

}

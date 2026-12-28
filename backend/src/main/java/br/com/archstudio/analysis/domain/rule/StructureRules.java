package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

import static br.com.archstudio.analysis.domain.model.QualityDimension.*;

/** Shape of the dependency graph: cycles, isolation, coupling and depth. */
final class StructureRules {

    private StructureRules() {
    }

    static List<ArchitectureRule> all() {
        return List.of(
                rule("AR001", Severity.HIGH, Set.of(COUPLING, MAINTAINABILITY, RESILIENCE), Map.of(), StructureRules::cycles),
                rule("AR002", Severity.LOW, Set.of(MAINTAINABILITY), Map.of(), StructureRules::disconnected),
                rule("AR003", Severity.MEDIUM, Set.of(MAINTAINABILITY), Map.of(), StructureRules::orphans),
                rule("AR004", Severity.MEDIUM, Set.of(COUPLING, MAINTAINABILITY), Map.of("maxFanOut", 6d), StructureRules::fanOut),
                rule("AR005", Severity.MEDIUM, Set.of(COUPLING, SCALABILITY),
                        Map.of("minCallers", 4d, "maxCallerRatio", 0.5), StructureRules::centralised),
                rule("AR006", Severity.MEDIUM, Set.of(PERFORMANCE, RESILIENCE, COUPLING), Map.of("maxHops", 4d),
                        StructureRules::longChain),
                rule("AR007", Severity.LOW, Set.of(MAINTAINABILITY), Map.of(), StructureRules::isolatedSubsystems),
                rule("AR008", Severity.HIGH, Set.of(SECURITY, COUPLING), Map.of(), StructureRules::clientToDatabase),
                rule("AR009", Severity.MEDIUM, Set.of(MAINTAINABILITY, RESILIENCE), Map.of(), StructureRules::inconsistent));
    }

    private static Rule rule(String id, Severity severity, Set<br.com.archstudio.analysis.domain.model.QualityDimension> d,
                             Map<String, Double> parameters, java.util.function.Consumer<RuleContext> evaluation) {
        return new Rule(id, br.com.archstudio.analysis.domain.model.RuleCategory.STRUCTURE, severity, d, parameters, evaluation);
    }

    /** A synchronous cycle is a confirmed problem; a cycle closed by messaging is often legitimate choreography. */
    private static void cycles(RuleContext ctx) {
        if (ctx.graph().edges().isEmpty()) {
            return;
        }
        ctx.check();
        Set<Set<UUID>> synchronous = new HashSet<>();
        for (List<UUID> cycle : ctx.syncGraph().cycles()) {
            synchronous.add(new HashSet<>(cycle));
            List<ComponentNode> nodes = ctx.nodes(cycle);
            ctx.confirmed(Severity.HIGH, nodes, edgesInside(ctx.syncGraph(), cycle), Map.of("count", nodes.size()));
        }
        for (List<UUID> cycle : ctx.graph().filterNodes(Traits::isRuntime).cycles()) {
            if (synchronous.stream().noneMatch(cycle::containsAll) && synchronous.stream().noneMatch(new HashSet<>(cycle)::containsAll)) {
                List<ComponentNode> nodes = ctx.nodes(cycle);
                ctx.risk(Severity.LOW, nodes, edgesInside(ctx.graph(), cycle), Map.of("count", nodes.size()));
            }
        }
    }

    private static List<ConnectionEdge> edgesInside(ArchitectureGraph graph, List<UUID> nodes) {
        return graph.edges().stream().filter(e -> nodes.contains(e.sourceId()) && nodes.contains(e.targetId())).toList();
    }

    private static void disconnected(RuleContext ctx) {
        if (ctx.graph().nodes().size() < 2) {
            return;
        }
        ctx.components(c -> true).forEach(c -> {
            ctx.check();
            if (ctx.graph().degree(c.id()) == 0) {
                if (Traits.isRuntime(c)) {
                    ctx.confirmed(Severity.LOW, List.of(c), List.of(), Map.of());
                } else {
                    ctx.recommend(Severity.INFO, List.of(c), List.of(), Map.of());
                }
            }
        });
    }

    private static void orphans(RuleContext ctx) {
        List<ComponentNode> entries = ctx.graph().entryPoints();
        if (entries.isEmpty()) {
            return;
        }
        Set<UUID> reachable = ctx.graph().breadthFirst(entries.stream().map(ComponentNode::id).toList()).keySet();
        ctx.components(c -> Traits.isRuntime(c) && ctx.graph().degree(c.id()) > 0).forEach(c -> {
            ctx.check();
            // Scheduled jobs legitimately start their own flows.
            if (!reachable.contains(c.id()) && ctx.graph().in(c.id()).isEmpty() && !c.isType("BATCH_PROCESSOR", "WORKER")) {
                ctx.risk(Severity.MEDIUM, List.of(c), List.of(), Map.of());
            }
        });
    }

    private static void fanOut(RuleContext ctx) {
        int max = (int) ctx.parameter("maxFanOut");
        ctx.components(c -> Traits.isService(c)).forEach(c -> {
            ctx.check();
            long targets = ctx.syncGraph().out(c.id()).stream().map(ConnectionEdge::targetId).distinct().count();
            if (targets > max) {
                ctx.confirmed(targets > max * 2L ? Severity.HIGH : Severity.MEDIUM, List.of(c),
                        ctx.syncGraph().out(c.id()), Map.of("count", targets, "limit", max));
            }
        });
    }

    private static void centralised(RuleContext ctx) {
        List<ComponentNode> services = ctx.components(Traits::isService).toList();
        double ratio = ctx.parameter("maxCallerRatio");
        if (services.size() < 3) {
            return;
        }
        for (ComponentNode c : services) {
            ctx.check();
            long callers = ctx.syncGraph().in(c.id()).stream().map(ctx::source).filter(Traits::isService).distinct().count();
            if (callers >= ctx.parameter("minCallers") && callers > ratio * (services.size() - 1)) {
                ctx.risk(Severity.MEDIUM, List.of(c), ctx.syncGraph().in(c.id()),
                        Map.of("count", callers, "total", services.size() - 1));
            }
        }
    }

    private static void longChain(RuleContext ctx) {
        int max = (int) ctx.parameter("maxHops");
        ctx.syncGraph().criticalPath(c -> 0, e -> 1).filter(p -> p.weight() > 0).ifPresent(path -> {
            ctx.check();
            if (path.weight() > max) {
                ctx.confirmed(path.weight() > max + 2 ? Severity.HIGH : Severity.MEDIUM, ctx.nodes(path.nodes()),
                        pathEdges(ctx.syncGraph(), path.nodes()), Map.of("count", (int) path.weight(), "limit", max));
            }
        });
    }

    static List<ConnectionEdge> pathEdges(ArchitectureGraph graph, List<UUID> path) {
        return java.util.stream.IntStream.range(1, path.size()).boxed().flatMap(i -> graph.out(path.get(i - 1)).stream()
                .filter(e -> e.targetId().equals(path.get(i))).limit(1)).toList();
    }

    private static void isolatedSubsystems(RuleContext ctx) {
        List<Set<UUID>> parts = ctx.graph().weaklyConnectedComponents().stream().filter(p -> p.size() > 1).toList();
        if (parts.isEmpty()) {
            return;
        }
        ctx.check();
        parts.stream().skip(1).forEach(p -> ctx.risk(Severity.LOW, ctx.nodes(p), List.of(), Map.of("count", p.size())));
    }

    private static void clientToDatabase(RuleContext ctx) {
        ctx.connections(e -> Traits.isClient(ctx.source(e))).forEach(e -> {
            ctx.check();
            ComponentNode target = ctx.target(e);
            if (Traits.isDataStore(target) && !target.isType("OBJECT_STORAGE")) {
                ctx.confirmed(Severity.HIGH, List.of(ctx.source(e), target), List.of(e),
                        Map.of("source", ctx.source(e).name(), "target", target.name()));
            }
        });
    }

    private static void inconsistent(RuleContext ctx) {
        ctx.components(c -> !c.properties().isEmpty()).forEach(c -> {
            ctx.check();
            OptionalDouble max = c.number("maxReplicas");
            if (max.isPresent() && max.getAsDouble() < c.replicas()) {
                ctx.confirmed(Severity.MEDIUM, List.of(c), List.of(), Map.of("detail", "maxReplicas < replicas"));
            }
            if (c.flag("cache").orElse(false) && c.number("cacheHitRatio").orElse(0) > 1) {
                ctx.confirmed(Severity.LOW, List.of(c), List.of(), Map.of("detail", "cacheHitRatio > 1"));
            }
            if (c.number("availability").orElse(0) > 100) {
                ctx.confirmed(Severity.LOW, List.of(c), List.of(), Map.of("detail", "availability > 100%"));
            }
        });
        ctx.connections(ConnectionEdge::sync).forEach(e -> {
            OptionalDouble timeout = e.number("timeoutMs");
            OptionalDouble latency = ctx.target(e).number("latencyMs");
            if (timeout.orElse(0) > 0 && latency.isPresent()) {
                ctx.check();
                if (timeout.getAsDouble() <= latency.getAsDouble()) {
                    ctx.confirmed(Severity.HIGH, List.of(ctx.source(e), ctx.target(e)), List.of(e),
                            Map.of("detail", "timeoutMs (%.0f) <= latencyMs (%.0f)".formatted(timeout.getAsDouble(),
                                    latency.getAsDouble())));
                }
            }
        });
    }
}

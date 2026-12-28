package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static br.com.archstudio.analysis.domain.model.QualityDimension.*;

/** Behaviour under failure: redundancy, isolation, retries and recovery. */
final class ResilienceRules {

    private ResilienceRules() {
    }

    static List<ArchitectureRule> all() {
        return List.of(
                rule("AR010", Severity.CRITICAL, Set.of(AVAILABILITY, RESILIENCE), Map.of("criticalImpactRatio", 0.5),
                        ResilienceRules::singlePointOfFailure),
                rule("AR011", Severity.HIGH, Set.of(AVAILABILITY, SCALABILITY), Map.of(), ResilienceRules::noRedundancy),
                rule("AR012", Severity.HIGH, Set.of(RESILIENCE, PERFORMANCE), Map.of(), ResilienceRules::timeout),
                rule("AR013", Severity.LOW, Set.of(RESILIENCE), Map.of(), ResilienceRules::retry),
                rule("AR014", Severity.MEDIUM, Set.of(RESILIENCE, PERFORMANCE), Map.of("maxAmplification", 27d),
                        ResilienceRules::retryStorm),
                rule("AR015", Severity.MEDIUM, Set.of(RESILIENCE), Map.of(), ResilienceRules::circuitBreaker),
                rule("AR016", Severity.LOW, Set.of(RESILIENCE, AVAILABILITY), Map.of(), ResilienceRules::fallback),
                rule("AR017", Severity.HIGH, Set.of(RESILIENCE, AVAILABILITY), Map.of(), ResilienceRules::externalUnprotected),
                rule("AR018", Severity.MEDIUM, Set.of(RESILIENCE, AVAILABILITY), Map.of("minDependents", 3d),
                        ResilienceRules::cascade),
                rule("AR019", Severity.MEDIUM, Set.of(RESILIENCE, AVAILABILITY), Map.of(), ResilienceRules::recovery),
                rule("AR020", Severity.LOW, Set.of(RESILIENCE, OBSERVABILITY), Map.of(), ctx ->
                        ctx.components(c -> Traits.isService(c) || Traits.isEdge(c) && !Traits.isManaged(c))
                                .forEach(c -> ctx.requireFlag(c, "healthCheck", Severity.LOW))));
    }

    private static Rule rule(String id, Severity severity, Set<br.com.archstudio.analysis.domain.model.QualityDimension> d,
                             Map<String, Double> parameters, java.util.function.Consumer<RuleContext> evaluation) {
        return new Rule(id, br.com.archstudio.analysis.domain.model.RuleCategory.RESILIENCE, severity, d, parameters, evaluation);
    }

    /** Uses reachability from the entry points, so direction matters: only components users really lose are counted. */
    private static void singlePointOfFailure(RuleContext ctx) {
        ArchitectureGraph graph = ctx.syncGraph();
        List<UUID> entries = graph.entryPoints().stream().map(ComponentNode::id).toList();
        int reachable = graph.breadthFirst(entries).size();
        if (reachable < 3) {
            return;
        }
        ctx.components(c -> Traits.isRuntime(c) && !Traits.isClient(c) && !Traits.isExternal(c)).forEach(c -> {
            Set<UUID> lost = graph.lostWhenRemoved(entries, c.id());
            if (lost.isEmpty()) {
                return;
            }
            ctx.check();
            if (!Traits.isManaged(c) && c.number("replicas").isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "replicas");
            } else if (!RuleContext.isRedundant(c)) {
                double ratio = (double) lost.size() / Math.max(1, reachable - entries.size());
                Severity severity = ratio >= ctx.parameter("criticalImpactRatio") ? Severity.CRITICAL : Severity.HIGH;
                List<ComponentNode> involved = new java.util.ArrayList<>(List.of(c));
                involved.addAll(ctx.nodes(lost));
                ctx.confirmed(severity, involved, List.of(), Map.of("component", c.name(), "count", lost.size()));
            }
        });
    }

    private static void noRedundancy(RuleContext ctx) {
        List<UUID> entries = ctx.syncGraph().entryPoints().stream().map(ComponentNode::id).toList();
        ctx.components(c -> Traits.isRuntime(c) && !Traits.isClient(c) && !Traits.isManaged(c) && !Traits.isExternal(c)
                && c.criticality().isElevated()).forEach(c -> {
            ctx.check();
            if (c.number("replicas").isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "replicas");
            } else if (c.replicas() == 1 && ctx.syncGraph().lostWhenRemoved(entries, c.id()).isEmpty()) {
                ctx.confirmed(Severity.HIGH, List.of(c), List.of(), Map.of("criticality", c.criticality()));
            }
        });
    }

    /** Synchronous calls made by something that can hold resources while waiting (clients are left out). */
    private static java.util.stream.Stream<ConnectionEdge> serverCalls(RuleContext ctx) {
        return ctx.syncGraph().edges().stream().filter(e -> !Traits.isClient(ctx.source(e)));
    }

    private static Map<String, Object> between(RuleContext ctx, ConnectionEdge e) {
        return Map.of("source", ctx.source(e).name(), "target", ctx.target(e).name());
    }

    private static OptionalDouble timeoutOf(RuleContext ctx, ConnectionEdge e) {
        OptionalDouble own = e.number("timeoutMs");
        return own.isPresent() ? own : ctx.source(e).number("timeoutMs");
    }

    private static void timeout(RuleContext ctx) {
        serverCalls(ctx).forEach(e -> {
            ctx.check();
            OptionalDouble timeout = timeoutOf(ctx, e);
            if (timeout.isEmpty()) {
                ctx.unknown(List.of(ctx.source(e), ctx.target(e)), List.of(e), "timeoutMs");
            } else if (timeout.getAsDouble() == 0) {
                ctx.confirmed(Traits.isExternal(ctx.target(e)) ? Severity.HIGH : Severity.MEDIUM,
                        List.of(ctx.source(e), ctx.target(e)), List.of(e), between(ctx, e));
            }
        });
    }

    private static void retry(RuleContext ctx) {
        serverCalls(ctx).filter(e -> Traits.isExternal(ctx.target(e)) || Traits.isService(ctx.target(e))).forEach(e -> {
            ctx.check();
            boolean informed = e.number("retryAttempts").isPresent() || ctx.source(e).flag("retry").isPresent();
            boolean enabled = e.number("retryAttempts").orElse(0) > 0
                    || e.number("retryAttempts").isEmpty() && ctx.source(e).flag("retry").orElse(false);
            if (!informed) {
                ctx.unknown(List.of(ctx.source(e), ctx.target(e)), List.of(e), "retryAttempts");
            } else if (!enabled) {
                ctx.recommend(Severity.LOW, List.of(ctx.source(e), ctx.target(e)), List.of(e), between(ctx, e));
            }
        });
    }

    /** Worst case: every hop retries, so the last component may receive the product of (1 + attempts). */
    private static void retryStorm(RuleContext ctx) {
        ctx.syncGraph().criticalPath(c -> 0, e -> Math.log(1 + e.number("retryAttempts").orElse(0)))
                .filter(p -> p.nodes().size() > 1).ifPresent(path -> {
                    ctx.check();
                    double amplification = Math.exp(path.weight());
                    if (amplification > ctx.parameter("maxAmplification") + 0.5) {
                        ctx.risk(amplification > 10 * ctx.parameter("maxAmplification") ? Severity.HIGH : Severity.MEDIUM,
                                ctx.nodes(path.nodes()), StructureRules.pathEdges(ctx.syncGraph(), path.nodes()),
                                Map.of("count", Math.round(amplification)));
                    }
                });
    }

    private static java.util.Optional<Boolean> protection(RuleContext ctx, ConnectionEdge e, String key) {
        return e.flag(key).or(() -> ctx.source(e).flag(key));
    }

    private static void circuitBreaker(RuleContext ctx) {
        serverCalls(ctx).filter(e -> Traits.isExternal(ctx.target(e)) || Traits.isService(ctx.target(e))).forEach(e -> {
            ctx.check();
            var value = protection(ctx, e, "circuitBreaker");
            if (value.isEmpty()) {
                ctx.unknown(List.of(ctx.source(e), ctx.target(e)), List.of(e), "circuitBreaker");
            } else if (!value.get()) {
                ctx.confirmed(Severity.MEDIUM, List.of(ctx.source(e), ctx.target(e)), List.of(e), between(ctx, e));
            }
        });
    }

    private static void fallback(RuleContext ctx) {
        serverCalls(ctx).filter(e -> Traits.isExternal(ctx.target(e)) || Traits.isCache(ctx.target(e))).forEach(e -> {
            ctx.check();
            if (!protection(ctx, e, "fallback").orElse(false)) {
                ctx.recommend(Severity.LOW, List.of(ctx.source(e), ctx.target(e)), List.of(e), between(ctx, e));
            }
        });
    }

    private static void externalUnprotected(RuleContext ctx) {
        serverCalls(ctx).filter(e -> Traits.isExternal(ctx.target(e))).forEach(e -> {
            ctx.check();
            boolean isProtected = timeoutOf(ctx, e).orElse(0) > 0 || protection(ctx, e, "circuitBreaker").orElse(false)
                    || protection(ctx, e, "fallback").orElse(false);
            if (!isProtected) {
                ctx.confirmed(Severity.HIGH, List.of(ctx.source(e), ctx.target(e)), List.of(e), between(ctx, e));
            }
        });
    }

    /** Keeps only edges where nothing stops a failure and looks at who would be reached walking backwards. */
    private static void cascade(RuleContext ctx) {
        ArchitectureGraph exposed = ctx.syncGraph().filterEdges(e -> !protection(ctx, e, "circuitBreaker").orElse(false)
                && !protection(ctx, e, "fallback").orElse(false));
        if (ctx.syncGraph().edges().isEmpty()) {
            return;
        }
        ctx.check();
        ctx.components(c -> Traits.isRuntime(c) && exposed.out(c.id()).isEmpty()).forEach(c -> {
            Set<UUID> dependents = exposed.transitiveDependents(c.id()).stream()
                    .filter(id -> !Traits.isClient(ctx.graph().node(id))).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
            if (dependents.size() >= ctx.parameter("minDependents")) {
                List<ComponentNode> involved = new java.util.ArrayList<>(List.of(c));
                involved.addAll(ctx.nodes(dependents));
                ctx.risk(Severity.MEDIUM, involved, List.of(), Map.of("component", c.name(), "count", dependents.size()));
            }
        });
    }

    private static void recovery(RuleContext ctx) {
        ctx.components(c -> !Traits.isManaged(c) && !Traits.isExternal(c)
                && (Traits.isDataStore(c) || Traits.isRuntime(c) && !Traits.isClient(c) && c.criticality().isElevated())).forEach(c -> {
            ctx.check();
            var strategy = c.text("recoveryStrategy");
            if (strategy.isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "recoveryStrategy");
            } else if (strategy.get().equals("NONE")) {
                ctx.confirmed(c.criticality().isElevated() ? Severity.HIGH : Severity.MEDIUM, List.of(c), List.of(), Map.of());
            }
        });
    }
}

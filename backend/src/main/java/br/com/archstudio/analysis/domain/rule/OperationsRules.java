package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import static br.com.archstudio.analysis.domain.model.QualityDimension.*;

/** Telemetry, capacity and latency. */
final class OperationsRules {

    private OperationsRules() {
    }

    static List<ArchitectureRule> all() {
        var observability = br.com.archstudio.analysis.domain.model.RuleCategory.OBSERVABILITY;
        var performance = br.com.archstudio.analysis.domain.model.RuleCategory.PERFORMANCE;
        return List.of(
                new Rule("AR034", observability, Severity.MEDIUM, Set.of(OBSERVABILITY), Map.of(), OperationsRules::noTooling),
                new Rule("AR035", observability, Severity.LOW, Set.of(OBSERVABILITY), Map.of(), OperationsRules::signals),
                new Rule("AR036", observability, Severity.MEDIUM, Set.of(OBSERVABILITY, AVAILABILITY), Map.of(),
                        OperationsRules::unmonitoredCritical),
                new Rule("AR037", performance, Severity.MEDIUM, Set.of(PERFORMANCE, SCALABILITY), Map.of("minRatio", 0.5),
                        OperationsRules::bottleneck),
                new Rule("AR038", performance, Severity.HIGH, Set.of(SCALABILITY, PERFORMANCE, AVAILABILITY),
                        Map.of("maxUtilization", 0.8), OperationsRules::capacity),
                new Rule("AR039", performance, Severity.LOW, Set.of(SCALABILITY), Map.of(), OperationsRules::autoscaling),
                new Rule("AR040", performance, Severity.MEDIUM, Set.of(PERFORMANCE), Map.of("maxLatencyMs", 1000d),
                        OperationsRules::latency));
    }

    private static void noTooling(RuleContext ctx) {
        List<ComponentNode> services = ctx.components(Traits::isService).toList();
        if (services.isEmpty()) {
            return;
        }
        ctx.check();
        if (ctx.components(Traits::isObservability).findAny().isEmpty()) {
            ctx.confirmed(Severity.MEDIUM, services, List.of(), Map.of("count", services.size()));
        }
    }

    private static void signals(RuleContext ctx) {
        ctx.components(Traits::isService).forEach(c -> {
            ctx.check();
            List<String> missing = java.util.stream.Stream.of("logging", "metrics", "tracing")
                    .filter(k -> !c.flag(k).orElse(true)).toList();
            if (!missing.isEmpty()) {
                ctx.confirmed(Severity.LOW, List.of(c), List.of(), Map.of("detail", String.join(", ", missing)));
            } else if (c.flag("logging").isEmpty() && c.flag("metrics").isEmpty() && c.flag("tracing").isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "logging, metrics, tracing");
            }
        });
    }

    private static void unmonitoredCritical(RuleContext ctx) {
        ctx.components(c -> Traits.isRuntime(c) && !Traits.isClient(c) && !Traits.isExternal(c)
                && c.criticality().isElevated()).forEach(c -> {
            ctx.check();
            boolean linked = java.util.stream.Stream.concat(ctx.graph().out(c.id()).stream().map(ctx::target),
                    ctx.graph().in(c.id()).stream().map(ctx::source)).anyMatch(Traits::isObservability);
            if (!linked && !c.flag("metrics").orElse(false)) {
                ctx.risk(Severity.MEDIUM, List.of(c), List.of(), Map.of("criticality", c.criticality()));
            }
        });
    }

    private static OptionalDouble capacityOf(ComponentNode c) {
        OptionalDouble perInstance = c.number("capacityRps");
        return perInstance.isEmpty() || perInstance.getAsDouble() == 0 ? OptionalDouble.empty()
                : OptionalDouble.of(perInstance.getAsDouble() * c.replicas());
    }

    /** A callee that can absorb much less than what its callers can send through the connection. */
    private static void bottleneck(RuleContext ctx) {
        ctx.components(c -> Traits.isRuntime(c) && !Traits.isClient(c) && !ctx.syncGraph().in(c.id()).isEmpty()).forEach(c -> {
            OptionalDouble own = capacityOf(c);
            List<ConnectionEdge> callers = ctx.syncGraph().in(c.id()).stream()
                    .filter(e -> capacityOf(ctx.source(e)).isPresent()).toList();
            if (own.isEmpty() || callers.isEmpty()) {
                return;
            }
            ctx.check();
            double upstream = callers.stream()
                    .mapToDouble(e -> capacityOf(ctx.source(e)).getAsDouble() * e.callsPerRequest()).sum();
            if (own.getAsDouble() < upstream * ctx.parameter("minRatio")) {
                ctx.risk(Severity.MEDIUM, List.of(c), callers, Map.of("count", Math.round(own.getAsDouble()),
                        "limit", Math.round(upstream)));
            }
        });
    }

    private static void capacity(RuleContext ctx) {
        ctx.components(c -> c.number("throughputRps").isPresent()).forEach(c -> {
            ctx.check();
            OptionalDouble capacity = capacityOf(c);
            if (capacity.isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "capacityRps");
                return;
            }
            double utilization = c.number("throughputRps").getAsDouble() / capacity.getAsDouble();
            Map<String, Object> evidence = Map.of("count", Math.round(utilization * 100),
                    "limit", Math.round(ctx.parameter("maxUtilization") * 100));
            if (utilization >= 1) {
                ctx.confirmed(Severity.HIGH, List.of(c), List.of(), evidence);
            } else if (utilization > ctx.parameter("maxUtilization")) {
                ctx.risk(Severity.MEDIUM, List.of(c), List.of(), evidence);
            }
        });
    }

    private static void autoscaling(RuleContext ctx) {
        ctx.components(c -> Traits.isService(c) && !Traits.isManaged(c) && c.criticality().isElevated()).forEach(c -> {
            ctx.check();
            if (!c.flag("autoscaling").orElse(false) && c.replicas() < 3) {
                ctx.recommend(Severity.LOW, List.of(c), List.of(), Map.of("count", c.replicas()));
            }
        });
    }

    private static void latency(RuleContext ctx) {
        ctx.syncGraph().criticalPath(c -> c.number("latencyMs").orElse(0), e -> e.number("latencyMs").orElse(0))
                .filter(p -> p.weight() > 0).ifPresent(path -> {
                    ctx.check();
                    if (path.weight() > ctx.parameter("maxLatencyMs")) {
                        ctx.risk(Severity.MEDIUM, ctx.nodes(path.nodes()),
                                StructureRules.pathEdges(ctx.syncGraph(), path.nodes()),
                                Map.of("count", Math.round(path.weight()), "limit", Math.round(ctx.parameter("maxLatencyMs"))));
                    }
                });
    }
}

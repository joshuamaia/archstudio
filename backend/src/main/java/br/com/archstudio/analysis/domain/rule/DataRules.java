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
import static br.com.archstudio.analysis.domain.model.RuleCategory.DATA;
import static br.com.archstudio.analysis.domain.model.RuleCategory.MESSAGING;

/** Data ownership and message flows. */
final class DataRules {

    private DataRules() {
    }

    static List<ArchitectureRule> all() {
        return List.of(
                new Rule("AR021", DATA, Severity.HIGH, Set.of(COUPLING, MAINTAINABILITY, SCALABILITY), Map.of(), DataRules::shared),
                new Rule("AR022", DATA, Severity.HIGH, Set.of(RESILIENCE, AVAILABILITY), Map.of(), ctx ->
                        ctx.components(Traits::isDataStore).forEach(c -> ctx.requireFlag(c, "backup",
                                c.criticality().isElevated() ? Severity.HIGH : Severity.MEDIUM))),
                new Rule("AR023", DATA, Severity.MEDIUM, Set.of(SECURITY), Map.of(), ctx ->
                        ctx.components(Traits::isDataStore).forEach(c -> ctx.requireFlag(c, "encryptionAtRest", Severity.MEDIUM))),
                new Rule("AR024", DATA, Severity.LOW, Set.of(PERFORMANCE, SCALABILITY), Map.of("minReaders", 3d), DataRules::noCache),
                new Rule("AR025", MESSAGING, Severity.MEDIUM, Set.of(RESILIENCE), Map.of(), DataRules::deadLetter),
                new Rule("AR026", MESSAGING, Severity.MEDIUM, Set.of(MAINTAINABILITY, RESILIENCE), Map.of(), DataRules::noConsumer),
                new Rule("AR027", MESSAGING, Severity.HIGH, Set.of(SCALABILITY, PERFORMANCE), Map.of(), DataRules::slowConsumer),
                new Rule("AR028", MESSAGING, Severity.MEDIUM, Set.of(RESILIENCE), Map.of(), ctx ->
                        ctx.components(c -> isConsumer(ctx, c)).forEach(c -> ctx.requireFlag(c, "idempotent", Severity.MEDIUM))));
    }

    private static boolean isConsumer(RuleContext ctx, ComponentNode c) {
        return Traits.isService(c) && ctx.graph().in(c.id()).stream().anyMatch(e -> e.async() && Traits.isBroker(ctx.source(e)));
    }

    private static void shared(RuleContext ctx) {
        ctx.components(Traits::isDataStore).forEach(store -> {
            List<ConnectionEdge> edges = ctx.syncGraph().in(store.id()).stream()
                    .filter(e -> ctx.source(e).isType("MICROSERVICE")).toList();
            List<ComponentNode> owners = edges.stream().map(ctx::source).distinct().toList();
            if (owners.isEmpty()) {
                return;
            }
            ctx.check();
            if (owners.size() > 1) {
                List<ComponentNode> involved = new java.util.ArrayList<>(List.of(store));
                involved.addAll(owners);
                // Object storage and search indexes are commonly shared through separate buckets or indexes.
                boolean partitionable = store.isType("OBJECT_STORAGE", "ELASTICSEARCH", "DATA_LAKE", "DATA_WAREHOUSE");
                Map<String, Object> evidence = Map.of("component", store.name(), "count", owners.size(),
                        "services", RuleContext.names(owners));
                if (partitionable) {
                    ctx.risk(Severity.LOW, involved, edges, evidence);
                } else {
                    ctx.confirmed(Severity.HIGH, involved, edges, evidence);
                }
            }
        });
    }

    private static void noCache(RuleContext ctx) {
        ctx.components(c -> Traits.isDataStore(c) && !c.isType("OBJECT_STORAGE", "DATA_LAKE", "DATA_WAREHOUSE")).forEach(store -> {
            ctx.check();
            List<ComponentNode> readers = ctx.syncGraph().in(store.id()).stream().map(ctx::source).distinct().toList();
            boolean cached = readers.stream().anyMatch(r -> r.flag("cache").orElse(false)
                    || ctx.syncGraph().out(r.id()).stream().map(ctx::target).anyMatch(Traits::isCache));
            if (readers.size() >= ctx.parameter("minReaders") && !cached) {
                ctx.recommend(Severity.LOW, List.of(store), List.of(), Map.of("count", readers.size()));
            }
        });
    }

    private static void deadLetter(RuleContext ctx) {
        ctx.components(Traits::isQueue).forEach(queue -> {
            boolean consumed = ctx.graph().out(queue.id()).stream().map(ctx::target).anyMatch(t -> !Traits.isDeadLetter(t)
                    && !Traits.isObservability(t));
            if (!consumed) {
                return;
            }
            ctx.check();
            boolean direct = ctx.graph().out(queue.id()).stream().map(ctx::target).anyMatch(Traits::isDeadLetter);
            boolean viaConsumer = ctx.graph().out(queue.id()).stream()
                    .flatMap(e -> ctx.graph().out(e.targetId()).stream()).map(ctx::target).anyMatch(Traits::isDeadLetter);
            if (!direct && !viaConsumer) {
                ctx.confirmed(Severity.MEDIUM, List.of(queue), List.of(), Map.of());
            }
        });
    }

    private static void noConsumer(RuleContext ctx) {
        ctx.components(c -> Traits.isBroker(c) && !ctx.graph().in(c.id()).isEmpty()).forEach(broker -> {
            ctx.check();
            boolean consumed = ctx.graph().out(broker.id()).stream().map(ctx::target).anyMatch(t -> !Traits.isDeadLetter(t))
                    // Pull-based drawings point from the consumer to the broker.
                    || ctx.graph().in(broker.id()).stream().map(ctx::source).anyMatch(s -> s.isType("MESSAGE_CONSUMER"));
            if (!consumed) {
                ctx.risk(Severity.MEDIUM, List.of(broker), List.of(), Map.of());
            }
        });
    }

    /** Each subscriber must keep up with the declared throughput of the broker. */
    private static void slowConsumer(RuleContext ctx) {
        ctx.components(Traits::isBroker).forEach(broker -> ctx.graph().out(broker.id()).stream()
                .filter(e -> Traits.isService(ctx.target(e))).forEach(e -> {
                    ctx.check();
                    ComponentNode consumer = ctx.target(e);
                    OptionalDouble arrival = broker.number("throughputRps");
                    OptionalDouble rate = consumer.number("consumerRate");
                    if (arrival.isEmpty() || rate.isEmpty()) {
                        ctx.unknown(List.of(broker, consumer), List.of(e), arrival.isEmpty() ? "throughputRps" : "consumerRate");
                    } else if (rate.getAsDouble() * consumer.replicas() < arrival.getAsDouble()) {
                        ctx.confirmed(Severity.HIGH, List.of(broker, consumer), List.of(e), Map.of("source", broker.name(),
                                "target", consumer.name(), "count", arrival.getAsDouble(),
                                "limit", rate.getAsDouble() * consumer.replicas()));
                    }
                }));
    }
}

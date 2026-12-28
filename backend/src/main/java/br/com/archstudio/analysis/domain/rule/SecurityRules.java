package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static br.com.archstudio.analysis.domain.model.QualityDimension.*;

/** Access control and transport protection. */
final class SecurityRules {

    private SecurityRules() {
    }

    static List<ArchitectureRule> all() {
        return List.of(
                rule("AR029", Severity.HIGH, SecurityRules::authentication, Map.of()),
                rule("AR030", Severity.HIGH, SecurityRules::encryption, Map.of()),
                rule("AR031", Severity.MEDIUM, SecurityRules::unguardedEntry, Map.of()),
                rule("AR032", Severity.MEDIUM, ctx -> ctx.components(c -> isExposed(ctx, c) && !c.isType("CDN"))
                        .forEach(c -> ctx.requireFlag(c, "rateLimiting", Severity.MEDIUM)), Map.of()),
                rule("AR033", Severity.LOW, SecurityRules::noIdentityProvider, Map.of("minServices", 3d)));
    }

    private static Rule rule(String id, Severity severity, java.util.function.Consumer<RuleContext> evaluation,
                             Map<String, Double> parameters) {
        return new Rule(id, br.com.archstudio.analysis.domain.model.RuleCategory.SECURITY, severity, Set.of(SECURITY),
                parameters, evaluation);
    }

    /** Called directly by a client application. */
    private static boolean isExposed(RuleContext ctx, ComponentNode c) {
        return ctx.syncGraph().in(c.id()).stream().map(ctx::source).anyMatch(Traits::isClient) && !Traits.isExternal(c);
    }

    /** Protected points: gateways, whatever clients call, and data stores. */
    private static void authentication(RuleContext ctx) {
        ctx.components(c -> !c.isType("CDN", "WEB_APPLICATION_FIREWALL", "FIREWALL", "LOAD_BALANCER", "REVERSE_PROXY",
                "INGRESS_CONTROLLER") && (isExposed(ctx, c) || c.isType("API_GATEWAY") || Traits.isDataStore(c))).forEach(c -> {
            ctx.check();
            var value = c.text("authentication");
            if (value.isEmpty()) {
                ctx.unknown(List.of(c), List.of(), "authentication");
            } else if (value.get().equals("NONE")) {
                ctx.confirmed(isExposed(ctx, c) ? Severity.CRITICAL : Severity.HIGH, List.of(c), List.of(), Map.of());
            }
        });
    }

    private static void encryption(RuleContext ctx) {
        ctx.connections(e -> Traits.isRuntime(ctx.source(e)) && Traits.isRuntime(ctx.target(e))).forEach(e -> {
            ctx.check();
            var value = e.flag("encrypted");
            List<ComponentNode> ends = List.of(ctx.source(e), ctx.target(e));
            if (value.isEmpty()) {
                ctx.unknown(ends, List.of(e), "encrypted");
            } else if (!value.get()) {
                boolean external = Traits.isClient(ctx.source(e)) || Traits.isExternal(ctx.target(e));
                ctx.confirmed(external ? Severity.HIGH : Severity.MEDIUM, ends, List.of(e),
                        Map.of("source", ctx.source(e).name(), "target", ctx.target(e).name()));
            }
        });
    }

    private static void unguardedEntry(RuleContext ctx) {
        ctx.components(c -> isExposed(ctx, c) && Traits.isService(c)).forEach(c -> {
            ctx.check();
            boolean guarded = ctx.syncGraph().in(c.id()).stream().map(ctx::source).allMatch(Traits::isInternetGuard);
            if (!guarded) {
                ctx.risk(Severity.MEDIUM, List.of(c), List.of(), Map.of());
            }
        });
    }

    private static void noIdentityProvider(RuleContext ctx) {
        List<ComponentNode> services = ctx.components(c -> c.isType("MICROSERVICE", "BFF")).toList();
        if (services.size() < ctx.parameter("minServices")) {
            return;
        }
        ctx.check();
        if (ctx.components(Traits::isIdentity).findAny().isEmpty()) {
            ctx.recommend(Severity.LOW, services, List.of(), Map.of("count", services.size()));
        }
    }
}

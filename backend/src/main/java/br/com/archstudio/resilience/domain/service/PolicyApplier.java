package br.com.archstudio.resilience.domain.service;

import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Translates mechanisms into model properties and back. It never touches the given model: it returns a new one. */
public final class PolicyApplier {

    private PolicyApplier() {
    }

    /** Mechanisms in use, in the order of the model. */
    public static List<ResiliencePolicy> policies(ArchitectureModel model) {
        List<ResiliencePolicy> result = new ArrayList<>();
        for (ResiliencePattern p : ResiliencePattern.values()) {
            model.components().stream().filter(c -> p.appliesTo(c) && p.isActive(c.properties()))
                    .forEach(c -> result.add(read(p, c.id(), c.properties())));
            model.connections().stream().filter(e -> p.appliesTo(e, model) && isActive(p, e, model))
                    .forEach(e -> result.add(read(p, e.id(), e.properties())));
        }
        return result;
    }

    /** Elements without any applicable pattern are left out. */
    public static Map<UUID, List<ResiliencePattern>> applicable(ArchitectureModel model) {
        Map<UUID, List<ResiliencePattern>> result = new HashMap<>();
        for (ResiliencePattern p : ResiliencePattern.values()) {
            model.components().stream().filter(p::appliesTo)
                    .forEach(c -> result.computeIfAbsent(c.id(), id -> new ArrayList<>()).add(p));
            model.connections().stream().filter(e -> p.appliesTo(e, model))
                    .forEach(e -> result.computeIfAbsent(e.id(), id -> new ArrayList<>()).add(p));
        }
        return result;
    }

    /** A breaker may also be declared once on the caller, for all of its calls. */
    public static boolean isActive(ResiliencePattern p, ConnectionEdge e, ArchitectureModel model) {
        return p.isActive(e.properties()) || p == ResiliencePattern.CIRCUIT_BREAKER && !e.properties().containsKey("circuitBreaker")
                && model.component(e.sourceId()).flatMap(c -> c.flag("circuitBreaker")).orElse(false);
    }

    private static ResiliencePolicy read(ResiliencePattern p, UUID target, Map<String, Object> properties) {
        Map<String, Object> parameters = new HashMap<>();
        p.defaults().keySet().stream().filter(properties::containsKey).forEach(k -> parameters.put(k, properties.get(k)));
        return new ResiliencePolicy(p, target, true, parameters);
    }

    public static ArchitectureModel apply(ArchitectureModel model, List<ResiliencePolicy> policies) {
        Map<UUID, Map<String, Object>> changes = new HashMap<>();
        for (ResiliencePolicy policy : policies) {
            changes.computeIfAbsent(policy.targetId(), id -> new HashMap<>()).putAll(values(model, policy));
        }
        return change(model, changes);
    }

    /** The same architecture with every mechanism switched off: the reference to measure what they contribute. */
    public static ArchitectureModel withoutMechanisms(ArchitectureModel model) {
        return apply(model, policies(model).stream()
                .map(p -> new ResiliencePolicy(p.pattern(), p.targetId(), false, Map.of())).toList());
    }

    private static Map<String, Object> values(ArchitectureModel model, ResiliencePolicy policy) {
        ResiliencePattern pattern = policy.pattern();
        if (pattern == null || policy.targetId() == null) {
            throw DomainException.invalid("invalid-policy", "A mechanism needs a pattern and a target");
        }
        boolean applicable = pattern.scope() == ResiliencePattern.Scope.COMPONENT
                ? model.component(policy.targetId()).filter(pattern::appliesTo).isPresent()
                : model.connections().stream().anyMatch(e -> e.id().equals(policy.targetId()) && pattern.appliesTo(e, model));
        if (!applicable) {
            throw DomainException.invalid("policy-not-applicable", "%s cannot be applied to this element".formatted(pattern));
        }
        if (!policy.enabled()) {
            return pattern.disabled();
        }
        if (!pattern.defaults().keySet().containsAll(policy.parameters().keySet())) {
            throw DomainException.invalid("invalid-policy", "Unknown parameter for " + pattern);
        }
        Map<String, Object> values = new HashMap<>(pattern.defaults());
        values.putAll(policy.parameters());
        if (!pattern.isActive(values)) {
            throw DomainException.invalid("invalid-policy", "The parameters switch %s off".formatted(pattern));
        }
        return values;
    }

    private static ArchitectureModel change(ArchitectureModel model, Map<UUID, Map<String, Object>> changes) {
        return new ArchitectureModel(
                model.components().stream().map(c -> !changes.containsKey(c.id()) ? c : new ComponentNode(c.id(), c.type(),
                        c.category(), c.name(), c.description(), c.x(), c.y(), c.groupId(),
                        merge(c.properties(), changes.get(c.id())))).toList(),
                model.connections().stream().map(e -> !changes.containsKey(e.id()) ? e : new ConnectionEdge(e.id(),
                        e.sourceId(), e.targetId(), e.protocol(), e.async(), e.label(),
                        merge(e.properties(), changes.get(e.id())))).toList(), model.groups());
    }

    private static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> change) {
        Map<String, Object> merged = new HashMap<>(base);
        change.forEach((k, v) -> {
            if (v == null) {
                merged.remove(k);
            } else {
                merged.put(k, v);
            }
        });
        return merged;
    }
}

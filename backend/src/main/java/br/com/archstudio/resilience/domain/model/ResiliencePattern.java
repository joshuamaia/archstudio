package br.com.archstudio.resilience.domain.model;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Properties;
import br.com.archstudio.shared.domain.model.Traits;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resilience mechanisms and the model properties that represent them. The model is the only place where a mechanism is
 * configured, so versions, comparisons and exports include it without extra work.
 */
public enum ResiliencePattern {
    CIRCUIT_BREAKER(Scope.CONNECTION, "circuitBreaker", true),
    RETRY(Scope.CONNECTION, "retryAttempts", 2, "backoffMs", 200, "backoffJitter", true),
    TIMEOUT(Scope.CONNECTION, "timeoutMs", 1000),
    BULKHEAD(Scope.CONNECTION, "bulkhead", true, "bulkheadShare", 0.25),
    FALLBACK(Scope.CONNECTION, "fallback", true),
    DEAD_LETTER_QUEUE(Scope.CONNECTION, "deadLetterQueue", true),
    RATE_LIMITING(Scope.COMPONENT, "rateLimiting", true, "rateLimitRps", 100),
    LOAD_BALANCING(Scope.COMPONENT, "loadBalancing", true),
    REPLICATION(Scope.COMPONENT, "replicas", 2),
    FAILOVER(Scope.COMPONENT, "recoveryStrategy", "FAILOVER"),
    CACHE(Scope.COMPONENT, "cache", true, "cacheHitRatio", 0.5),
    IDEMPOTENCY(Scope.COMPONENT, "idempotent", true),
    HEALTH_CHECK(Scope.COMPONENT, "healthCheck", true),
    AUTOSCALING(Scope.COMPONENT, "autoscaling", true, "maxReplicas", 4),
    BACKPRESSURE(Scope.COMPONENT, "backpressure", true);

    public enum Scope { COMPONENT, CONNECTION }

    private final Scope scope;
    private final Map<String, Object> defaults = new LinkedHashMap<>();

    ResiliencePattern(Scope scope, Object... defaults) {
        this.scope = scope;
        for (int i = 0; i < defaults.length; i += 2) {
            this.defaults.put((String) defaults[i], defaults[i + 1]);
        }
    }

    public Scope scope() {
        return scope;
    }

    /** Properties of the pattern with suggested values. The first one tells whether the pattern is in use. */
    public Map<String, Object> defaults() {
        return java.util.Collections.unmodifiableMap(defaults);
    }

    public boolean isActive(Map<String, Object> properties) {
        return switch (this) {
            case RETRY, TIMEOUT -> Properties.number(properties, main()).orElse(0) > 0;
            case REPLICATION -> Properties.number(properties, main()).orElse(1) > 1;
            case FAILOVER -> Properties.text(properties, main()).filter(List.of("FAILOVER", "MULTI_ZONE")::contains).isPresent();
            default -> Properties.flag(properties, main()).orElse(false);
        };
    }

    private String main() {
        return defaults.keySet().iterator().next();
    }

    /** Values that switch the pattern off. A null value removes the property. */
    public Map<String, Object> disabled() {
        Map<String, Object> off = new LinkedHashMap<>();
        defaults.keySet().forEach(k -> off.put(k, null));
        switch (this) {
            case RETRY, TIMEOUT -> { }
            case REPLICATION -> off.put(main(), 1);
            case FAILOVER -> off.put(main(), "NONE");
            default -> off.put(main(), false);
        }
        return off;
    }

    public boolean appliesTo(ComponentNode c) {
        if (scope != Scope.COMPONENT || Traits.isClient(c) || !Traits.isRuntime(c)) {
            return false;
        }
        return switch (this) {
            case CACHE -> Traits.isService(c) || Traits.isEdge(c);
            case REPLICATION, FAILOVER, AUTOSCALING, LOAD_BALANCING, HEALTH_CHECK -> !Traits.isExternal(c) && !Traits.isDeadLetter(c);
            case BACKPRESSURE -> Traits.isBroker(c) || Traits.isService(c);
            case IDEMPOTENCY -> c.category() != ComponentCategory.INFRASTRUCTURE;
            default -> true;
        };
    }

    public boolean appliesTo(ConnectionEdge e, ArchitectureModel model) {
        if (scope != Scope.CONNECTION) {
            return false;
        }
        return switch (this) {
            case RETRY -> true;
            case DEAD_LETTER_QUEUE -> model.component(e.sourceId()).filter(Traits::isBroker).isPresent()
                    && model.component(e.targetId()).filter(c -> !Traits.isDeadLetter(c) && !Traits.isBroker(c)).isPresent();
            default -> e.sync();
        };
    }
}

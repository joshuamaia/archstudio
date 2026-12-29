package br.com.archstudio.resilience.domain.model;

import java.util.Map;
import java.util.UUID;

/**
 * One mechanism on one component or connection.
 *
 * @param parameters only the properties of the pattern; missing ones take the suggested value
 */
public record ResiliencePolicy(ResiliencePattern pattern, UUID targetId, boolean enabled, Map<String, Object> parameters) {

    public ResiliencePolicy {
        parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
    }

    public static ResiliencePolicy enable(ResiliencePattern pattern, UUID targetId) {
        return new ResiliencePolicy(pattern, targetId, true, pattern.defaults());
    }
}

package br.com.archstudio.shared.domain.model;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.UUID;

/** A directed dependency: {@code source} calls, writes to or publishes to {@code target}. */
public record ConnectionEdge(UUID id, UUID sourceId, UUID targetId, Protocol protocol, boolean async, String label,
                             Map<String, Object> properties) {

    public ConnectionEdge {
        properties = properties == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(properties));
        label = label == null ? "" : label;
    }

    public boolean sync() {
        return !async;
    }

    public Optional<Boolean> flag(String key) {
        return Properties.flag(properties, key);
    }

    public OptionalDouble number(String key) {
        return Properties.number(properties, key);
    }

    /** Average number of calls made through this connection for each request handled by the source. */
    public double callsPerRequest() {
        return Math.max(0, number("callsPerRequest").orElse(1));
    }
}

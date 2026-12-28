package br.com.archstudio.shared.domain.model;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.UUID;

/** A component placed on the canvas. Dynamic properties are kept sorted so that hashing a model is stable. */
public record ComponentNode(UUID id, String type, ComponentCategory category, String name, String description,
                            double x, double y, UUID groupId, Map<String, Object> properties) {

    public ComponentNode {
        properties = properties == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(properties));
        description = description == null ? "" : description;
    }

    public boolean isType(String... types) {
        for (String candidate : types) {
            if (candidate.equals(type)) {
                return true;
            }
        }
        return false;
    }

    public Optional<Boolean> flag(String key) {
        return Properties.flag(properties, key);
    }

    public OptionalDouble number(String key) {
        return Properties.number(properties, key);
    }

    public Optional<String> text(String key) {
        return Properties.text(properties, key);
    }

    public int replicas() {
        return (int) Math.max(1, number("replicas").orElse(1));
    }

    public Criticality criticality() {
        return text("criticality").map(Criticality::parse).orElse(Criticality.MEDIUM);
    }
}

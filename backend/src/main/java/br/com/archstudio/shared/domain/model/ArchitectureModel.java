package br.com.archstudio.shared.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Immutable picture of an architecture. Every engine (analysis, capacity, simulation, cost) consumes this type. */
public record ArchitectureModel(List<ComponentNode> components, List<ConnectionEdge> connections,
                                List<ComponentGroup> groups) {

    public ArchitectureModel {
        components = List.copyOf(components);
        connections = List.copyOf(connections);
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public static ArchitectureModel empty() {
        return new ArchitectureModel(List.of(), List.of(), List.of());
    }

    public Map<UUID, ComponentNode> componentsById() {
        return components.stream().collect(Collectors.toMap(ComponentNode::id, Function.identity()));
    }

    public Optional<ComponentNode> component(UUID id) {
        return components.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    public boolean hasNoComponents() {
        return components.isEmpty();
    }
}

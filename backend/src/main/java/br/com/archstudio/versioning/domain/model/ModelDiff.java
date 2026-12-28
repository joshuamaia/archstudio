package br.com.archstudio.versioning.domain.model;

import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.List;
import java.util.UUID;

/** Structural difference. Moving a component on the canvas is not an architectural change and is not reported. */
public record ModelDiff(List<ComponentNode> addedComponents, List<ComponentNode> removedComponents,
                        List<Modified> modifiedComponents, List<ConnectionEdge> addedConnections,
                        List<ConnectionEdge> removedConnections, List<Modified> modifiedConnections, int unchanged) {

    public record Modified(UUID id, String name, List<PropertyChange> changes) {
    }

    public record PropertyChange(String property, Object before, Object after) {
    }

    public boolean isEmpty() {
        return addedComponents.isEmpty() && removedComponents.isEmpty() && modifiedComponents.isEmpty()
                && addedConnections.isEmpty() && removedConnections.isEmpty() && modifiedConnections.isEmpty();
    }
}

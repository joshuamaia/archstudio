package br.com.archstudio.exchange.domain.model;

import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.Protocol;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Portable representation of an architecture. Its shape is defined by {@code schema/architecture-1.0.schema.json}. */
public record ArchitectureDocument(String schemaVersion, Metadata metadata, List<Component> components,
                                   List<Connection> connections, List<ComponentGroup> groups) {

    public static final String CURRENT_VERSION = "1.0";

    public record Metadata(String name, String description, String category, List<String> tags, String requirements,
                           String exportedAt, String generator) {
    }

    public record Component(UUID id, String type, String name, String description, double x, double y, UUID groupId,
                            Map<String, Object> properties) {
    }

    public record Connection(UUID id, UUID sourceId, UUID targetId, Protocol protocol, Boolean async, String label,
                             Map<String, Object> properties) {
    }
}

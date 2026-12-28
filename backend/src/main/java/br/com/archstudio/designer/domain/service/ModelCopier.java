package br.com.archstudio.designer.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Clones a model with new identifiers, so that a copy never shares identity with its origin. */
public final class ModelCopier {

    private ModelCopier() {
    }

    public static ArchitectureModel withNewIds(ArchitectureModel model) {
        Map<UUID, UUID> ids = new HashMap<>();
        model.components().forEach(c -> ids.put(c.id(), UUID.randomUUID()));
        model.groups().forEach(g -> ids.put(g.id(), UUID.randomUUID()));
        return new ArchitectureModel(
                model.components().stream().map(c -> new ComponentNode(ids.get(c.id()), c.type(), c.category(), c.name(),
                        c.description(), c.x(), c.y(), ids.get(c.groupId()), c.properties())).toList(),
                model.connections().stream().map(e -> new ConnectionEdge(UUID.randomUUID(), ids.get(e.sourceId()),
                        ids.get(e.targetId()), e.protocol(), e.async(), e.label(), e.properties())).toList(),
                model.groups().stream().map(g -> new ComponentGroup(ids.get(g.id()), g.name(), g.color(), g.x(), g.y(),
                        g.width(), g.height())).toList());
    }
}

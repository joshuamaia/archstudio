package br.com.archstudio.designer.application.port.in;

import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;

import java.util.UUID;

public interface DesignArchitecture {

    Workspace load(UUID projectId);

    /** Replaces the whole model if {@code expectedRevision} is current. */
    Workspace save(UUID projectId, ArchitectureModel model, long expectedRevision);

    /** Published inside the transaction that changed the working copy (Observer). */
    record ArchitectureSaved(UUID projectId) {
    }

    /** Replaces the model regardless of its revision (restore and import). */
    Workspace overwrite(UUID projectId, ArchitectureModel model);

    /** Checks a model without storing it and returns it with categories taken from the catalogue. */
    ArchitectureModel validate(ArchitectureModel model);

    ComponentNode putComponent(UUID projectId, ComponentNode component);

    void removeComponent(UUID projectId, UUID componentId);

    ConnectionEdge putConnection(UUID projectId, ConnectionEdge connection);

    void removeConnection(UUID projectId, UUID connectionId);
}

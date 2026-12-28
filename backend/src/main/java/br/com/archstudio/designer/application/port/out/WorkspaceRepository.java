package br.com.archstudio.designer.application.port.out;

import br.com.archstudio.designer.domain.model.Workspace;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceRepository {

    void create(UUID projectId, Instant now);

    Optional<Workspace> find(UUID projectId);

    /** @param expectedRevision revision the caller edited, or {@code null} to skip the check */
    Workspace replace(UUID projectId, ArchitectureModel model, Long expectedRevision, Instant now);
}

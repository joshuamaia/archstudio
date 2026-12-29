package br.com.archstudio.shared.application.port;

import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.util.UUID;

/** Gives the engines access to a consistent architecture without coupling them to the designer or versioning. */
public interface ArchitectureSource {

    /**
     * Freezes the architecture into an immutable snapshot (deduplicated by content hash).
     *
     * @param versionId published version to use, or {@code null} for the working copy
     */
    ArchitectureSnapshot capture(UUID projectId, UUID versionId);

    /** Reads a model without creating a snapshot. */
    ArchitectureModel read(UUID projectId, UUID versionId);

    /** Model frozen by a previous {@link #capture}. */
    ArchitectureModel snapshot(UUID projectId, UUID snapshotId);

    record ArchitectureSnapshot(UUID id, UUID projectId, UUID versionId, Integer versionNumber, String hash,
                                ArchitectureModel model) {
    }
}

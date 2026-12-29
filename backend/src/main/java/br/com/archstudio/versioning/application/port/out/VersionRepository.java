package br.com.archstudio.versioning.application.port.out;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VersionRepository {

    /** Returns the identifier of the snapshot with this content, creating it when needed. */
    UUID storeSnapshot(UUID projectId, String hash, ArchitectureModel model, Instant now);

    Optional<StoredSnapshot> snapshot(UUID snapshotId);

    Optional<StoredSnapshot> snapshot(UUID projectId, UUID snapshotId);

    void insert(ArchitectureVersion version);

    List<ArchitectureVersion> findByProject(UUID projectId);

    Optional<ArchitectureVersion> find(UUID projectId, UUID versionId);

    record StoredSnapshot(UUID id, String hash, ArchitectureModel model) {
    }
}

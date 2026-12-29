package br.com.archstudio.versioning.application.usecase;

import br.com.archstudio.designer.application.port.in.DesignArchitecture;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.application.port.out.VersionRepository;
import br.com.archstudio.versioning.application.port.out.VersionRepository.StoredSnapshot;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import br.com.archstudio.versioning.domain.service.ModelHash;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Kept apart from {@link VersioningService} because analysis and simulation depend on it, and versioning on them. */
@Service
@Transactional
class SnapshotService implements ArchitectureSource {

    private final VersionRepository versions;
    private final DesignArchitecture designer;
    private final Clock clock;

    SnapshotService(VersionRepository versions, DesignArchitecture designer, Clock clock) {
        this.versions = versions;
        this.designer = designer;
        this.clock = clock;
    }

    @Override
    public ArchitectureSnapshot capture(UUID projectId, UUID versionId) {
        if (versionId != null) {
            ArchitectureVersion version = version(projectId, versionId);
            StoredSnapshot stored = snapshot(version);
            return new ArchitectureSnapshot(stored.id(), projectId, versionId, version.number(), stored.hash(), stored.model());
        }
        ArchitectureModel model = designer.load(projectId).model();
        String hash = ModelHash.sha256(model);
        return new ArchitectureSnapshot(versions.storeSnapshot(projectId, hash, model, clock.instant()), projectId, null,
                null, hash, model);
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureModel read(UUID projectId, UUID versionId) {
        return versionId == null ? designer.load(projectId).model() : snapshot(version(projectId, versionId)).model();
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureModel snapshot(UUID projectId, UUID snapshotId) {
        designer.load(projectId);
        return versions.snapshot(projectId, snapshotId).map(StoredSnapshot::model)
                .orElseThrow(() -> DomainException.notFound("Snapshot", snapshotId));
    }

    private ArchitectureVersion version(UUID projectId, UUID versionId) {
        return versions.find(projectId, versionId).orElseThrow(() -> DomainException.notFound("Version", versionId));
    }

    private StoredSnapshot snapshot(ArchitectureVersion version) {
        return versions.snapshot(version.snapshotId()).orElseThrow();
    }
}
